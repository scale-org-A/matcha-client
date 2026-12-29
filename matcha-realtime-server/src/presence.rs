use dashmap::DashMap;
use std::time::{Duration, Instant};
use tracing::{debug, warn};

struct Entry {
    owner_token: String,
    expires_at: Instant,
}

/// In-process presence index, replacing the former Redis-backed store now that the server
/// runs as a single node. UUID and username each map to the same owner token so both must
/// be free to register, mirroring the old dual-key Redis scheme.
pub struct Store {
    by_uuid: DashMap<String, Entry>,
    by_name: DashMap<String, Entry>,
    ttl: Duration,
}

fn name_key(v: &str) -> String {
    v.to_lowercase()
}

impl Store {
    pub fn new(ttl: Duration) -> Self {
        Store {
            by_uuid: DashMap::new(),
            by_name: DashMap::new(),
            ttl,
        }
    }

    fn owner_token(session: &str, uuid: &str) -> String {
        format!("{session}:{uuid}")
    }

    fn is_live(entry: &Entry) -> bool {
        entry.expires_at > Instant::now()
    }

    pub fn register(&self, uuid: &str, username: &str, session: &str) -> bool {
        let name_key = name_key(username);

        if let Some(e) = self.by_uuid.get(uuid) {
            if Self::is_live(&e) {
                debug!(uuid, username, "presence: register rejected, uuid already live");
                return false;
            }
        }

        if let Some(e) = self.by_name.get(&name_key) {
            if Self::is_live(&e) {
                debug!(uuid, username, "presence: register rejected, username already live");
                return false;
            }
        }

        let token = Self::owner_token(session, uuid);
        let expires_at = Instant::now() + self.ttl;

        self.by_uuid.insert(
            uuid.to_string(),
            Entry {
                owner_token: token.clone(),
                expires_at,
            },
        );
        self.by_name.insert(
            name_key,
            Entry {
                owner_token: token,
                expires_at,
            },
        );

        debug!(uuid, username, session, ttl_secs = self.ttl.as_secs(), "presence: registered");

        true
    }

    pub fn refresh(&self, uuid: &str, username: &str, session: &str) -> Result<(), String> {
        let token = Self::owner_token(session, uuid);
        let expires_at = Instant::now() + self.ttl;
        let mut matched = 0;

        if let Some(mut e) = self.by_uuid.get_mut(uuid) {
            if e.owner_token == token {
                e.expires_at = expires_at;
                matched += 1;
            }
        }

        if let Some(mut e) = self.by_name.get_mut(&name_key(username)) {
            if e.owner_token == token {
                e.expires_at = expires_at;
                matched += 1;
            }
        }

        if matched != 2 {
            warn!(uuid, username, session, matched, "presence: refresh lost ownership of one or both keys");
            return Err("presence ownership lost".to_string());
        }

        debug!(uuid, username, "presence: refreshed");

        Ok(())
    }

    pub fn remove(&self, uuid: &str, username: &str, session: &str) {
        let token = Self::owner_token(session, uuid);
        let mut removed_uuid = false;
        let mut removed_name = false;

        if let Some(e) = self.by_uuid.get(uuid) {
            if e.owner_token == token {
                drop(e);
                self.by_uuid.remove(uuid);
                removed_uuid = true;
            }
        }

        let name_key = name_key(username);

        if let Some(e) = self.by_name.get(&name_key) {
            if e.owner_token == token {
                drop(e);
                self.by_name.remove(&name_key);
                removed_name = true;
            }
        }

        debug!(uuid, username, removed_uuid, removed_name, "presence: removed");
    }

    pub fn presence(&self, identities: &[String]) -> Vec<bool> {
        identities
            .iter()
            .map(|v| {
                if v.len() == 32 {
                    self.by_uuid.get(v).is_some_and(|e| Self::is_live(&e))
                } else {
                    self.by_name
                        .get(&name_key(v))
                        .is_some_and(|e| Self::is_live(&e))
                }
            })
            .collect()
    }

    /// Returns the (session, uuid) pair currently owning `identity`, if online.
    pub fn owner(&self, identity: &str) -> Option<(String, String)> {
        let entry = if identity.len() == 32 {
            self.by_uuid.get(identity)
        } else {
            self.by_name.get(&name_key(identity))
        }?;

        if !Self::is_live(&entry) {
            debug!(identity, "presence: owner lookup found stale entry");
            return None;
        }

        let (session, uuid) = entry.owner_token.split_once(':')?;

        if session.is_empty() || uuid.is_empty() {
            warn!(identity, owner_token = %entry.owner_token, "presence: owner token malformed");
            return None;
        }

        Some((session.to_string(), uuid.to_string()))
    }
}
