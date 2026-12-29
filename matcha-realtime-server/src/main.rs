mod auth;
mod config;
mod presence;
mod protocol;
mod server;
mod util;

use axum::routing::get;
use axum::Router;
use axum_server::tls_rustls::RustlsConfig;
use dashmap::DashMap;
use std::net::SocketAddr;
use std::sync::atomic::{AtomicU64, AtomicUsize};
use std::sync::Arc;
use tracing::{debug, error, info};

use crate::auth::Verifier;
use crate::config::Config;
use crate::presence::Store;
use crate::server::AppState;

#[tokio::main]
async fn main() {
    rustls::crypto::ring::default_provider()
        .install_default()
        .expect("failed to install rustls crypto provider");

    tracing_subscriber::fmt()
        .json()
        .with_env_filter(tracing_subscriber::EnvFilter::from_default_env())
        .init();

    let cfg = match Config::load() {
        Ok(c) => c,
        Err(e) => {
            error!(error = %e, "configuration");
            std::process::exit(1);
        }
    };

    info!(
        node = %cfg.node_id,
        address = %cfg.address,
        max_connections = cfg.max_connections,
        max_connections_per_ip = cfg.max_connections_per_ip,
        presence_ttl_secs = cfg.presence_ttl.as_secs(),
        presence_refresh_secs = cfg.presence_refresh.as_secs(),
        offline_mode = cfg.offline_mode,
        "configuration loaded"
    );

    let store = Arc::new(Store::new(cfg.presence_ttl));

    debug!(cert_file = %cfg.cert_file, key_file = %cfg.key_file, "loading TLS configuration");

    let tls_config = match RustlsConfig::from_pem_file(&cfg.cert_file, &cfg.key_file).await {
        Ok(c) => c,
        Err(e) => {
            error!(error = %e, cert_file = %cfg.cert_file, key_file = %cfg.key_file, "listen");
            std::process::exit(1);
        }
    };

    let addr = parse_listen_addr(&cfg.address);

    let state = Arc::new(AppState {
        verifier: Verifier::new(cfg.offline_mode),
        local_events: DashMap::new(),
        global_connections: AtomicUsize::new(0),
        next_event_id: AtomicU64::new(0),
        store: store.clone(),
        cfg: cfg.clone(),
    });

    let app = Router::new()
        .route("/", get(server::ws_handler))
        .route("/stats", get(server::stats_handler))
        .with_state(state);

    info!(node = %cfg.node_id, addr = %addr, "server started");

    if let Err(e) = axum_server::bind_rustls(addr, tls_config)
        .serve(app.into_make_service_with_connect_info::<SocketAddr>())
        .await
    {
        error!(error = %e, "server stopped");
        std::process::exit(1);
    }
}

/// Parses a Go-style listen address (":8443" or "host:8443") into a SocketAddr.
fn parse_listen_addr(address: &str) -> SocketAddr {
    let normalized = if let Some(port) = address.strip_prefix(':') {
        format!("0.0.0.0:{port}")
    } else {
        address.to_string()
    };

    normalized
        .parse()
        .unwrap_or_else(|_| panic!("invalid LISTEN_ADDR: {address}"))
}
