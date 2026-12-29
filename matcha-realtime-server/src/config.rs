use std::time::Duration;

#[derive(Clone)]
pub struct Config {
    pub address: String,
    pub cert_file: String,
    pub key_file: String,
    pub node_id: String,
    pub max_connections: usize,
    pub max_connections_per_ip: usize,
    pub presence_ttl: Duration,
    pub presence_refresh: Duration,
    pub offline_mode: bool,
}

impl Config {
    pub fn load() -> Result<Config, String> {
        let node_id = env_string("NODE_ID", "");
        let node_id = if node_id.is_empty() {
            hostname()
        } else {
            node_id
        };

        let cfg = Config {
            address: env_string("LISTEN_ADDR", ":8443"),
            cert_file: env_string("TLS_CERT_FILE", "server.crt"),
            key_file: env_string("TLS_KEY_FILE", "server.key"),
            node_id,
            max_connections: env_int("MAX_CONNECTIONS", 20_000) as usize,
            max_connections_per_ip: env_int("MAX_CONNECTIONS_PER_IP", 64) as usize,
            presence_ttl: Duration::from_secs(90),
            presence_refresh: Duration::from_secs(30),
            offline_mode: env_bool("OFFLINE_MODE", false),
        };

        if cfg.node_id.is_empty() || cfg.max_connections < 1 || cfg.max_connections_per_ip < 1 {
            return Err("invalid configuration".to_string());
        }

        Ok(cfg)
    }
}

fn hostname() -> String {
    std::env::var("HOSTNAME").unwrap_or_else(|_| "unknown-host".to_string())
}

fn env_string(key: &str, default: &str) -> String {
    match std::env::var(key) {
        Ok(v) if !v.is_empty() => v,
        _ => default.to_string(),
    }
}

fn env_int(key: &str, default: i64) -> i64 {
    match std::env::var(key) {
        Ok(v) if !v.is_empty() => v.parse().unwrap_or(default),
        _ => default,
    }
}

fn env_bool(key: &str, default: bool) -> bool {
    match std::env::var(key) {
        Ok(v) if !v.is_empty() => v.parse().unwrap_or(default),
        _ => default,
    }
}
