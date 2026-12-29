use md5::{Digest, Md5};
use serde::Deserialize;
use std::time::Duration;
use tracing::{debug, warn};

#[derive(Debug, Clone, Deserialize)]
pub struct Profile {
    pub id: String,
    pub name: String,
}

pub struct Verifier {
    client: reqwest::Client,
    offline_mode: bool,
}

impl Verifier {
    pub fn new(offline_mode: bool) -> Self {
        let client = reqwest::Client::builder()
            .timeout(Duration::from_secs(5))
            .connect_timeout(Duration::from_secs(5))
            .build()
            .expect("failed to build reqwest client");

        Verifier {
            client,
            offline_mode,
        }
    }

    pub fn is_offline(&self) -> bool {
        self.offline_mode
    }

    pub async fn verify(&self, username: &str, server_id: &str) -> Result<Profile, String> {
        if self.offline_mode {
            let profile = Profile {
                id: offline_uuid(username),
                name: username.to_string(),
            };

            debug!(username, uuid = %profile.id, "auth: offline mode, synthesized profile");

            return Ok(profile);
        }

        debug!(username, server_id, "auth: calling Mojang session server");

        let resp = self
            .client
            .get("https://sessionserver.mojang.com/session/minecraft/hasJoined")
            .query(&[("username", username), ("serverId", server_id)])
            .send()
            .await
            .map_err(|e| {
                warn!(username, error = %e, "auth: session server request failed");
                e.to_string()
            })?;

        let status = resp.status();

        debug!(username, status = status.as_u16(), "auth: session server responded");

        if status.as_u16() == 204 || status.as_u16() == 404 {
            warn!(username, status = status.as_u16(), "auth: session server reports not joined");
            return Err("not joined".to_string());
        }

        if !status.is_success() {
            warn!(username, status = status.as_u16(), "auth: session server returned non-success status");
            return Err(format!("session server status: {}", status.as_u16()));
        }

        let bytes = resp.bytes().await.map_err(|e| e.to_string())?;

        if bytes.len() > 16 << 10 {
            warn!(username, bytes = bytes.len(), "auth: session server response too large");
            return Err("profile response too large".to_string());
        }

        let profile: Profile = serde_json::from_slice(&bytes).map_err(|e| e.to_string())?;

        if profile.id.is_empty() || profile.name.is_empty() {
            warn!(username, "auth: session server returned incomplete profile");
            return Err("incomplete profile".to_string());
        }

        debug!(username, profile_name = %profile.name, profile_id = %profile.id, "auth: profile verified");

        Ok(profile)
    }
}

/// Derives a deterministic UUID from a username, matching vanilla Minecraft's own
/// offline-mode scheme (UUID.nameUUIDFromBytes on "OfflinePlayer:"+username -- an
/// RFC 4122 version-3, name-based UUID).
fn offline_uuid(username: &str) -> String {
    let mut hasher = Md5::new();
    hasher.update(format!("OfflinePlayer:{username}").as_bytes());
    let mut sum: [u8; 16] = hasher.finalize().into();

    sum[6] = (sum[6] & 0x0f) | 0x30;
    sum[8] = (sum[8] & 0x3f) | 0x80;

    hex::encode(sum)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn offline_uuid_is_deterministic_and_versioned() {
        let a = offline_uuid("Notch");
        let b = offline_uuid("Notch");
        assert_eq!(a, b);
        assert_eq!(a.len(), 32);

        // version nibble (byte 6 high nibble) must be 3, variant (byte 8 high bits) must be 10xx
        let bytes = hex::decode(&a).unwrap();
        assert_eq!(bytes[6] & 0xf0, 0x30);
        assert_eq!(bytes[8] & 0xc0, 0x80);
    }

    #[test]
    fn offline_uuid_differs_per_username() {
        assert_ne!(offline_uuid("Notch"), offline_uuid("Jeb_"));
    }
}
