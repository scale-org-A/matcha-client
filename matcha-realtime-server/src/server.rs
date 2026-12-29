use crate::auth::Verifier;
use crate::config::Config;
use crate::presence::Store;
use crate::protocol::{self, Message as ProtoMessage, PresenceEntry};
use crate::util;
use axum::extract::ws::{Message as WsMessage, WebSocket};
use axum::extract::{ConnectInfo, State, WebSocketUpgrade};
use axum::http::HeaderMap;
use axum::response::IntoResponse;
use axum::Json;
use dashmap::DashMap;
use serde::Serialize;
use std::net::SocketAddr;
use std::sync::atomic::{AtomicU64, AtomicUsize, Ordering};
use std::sync::Arc;
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};
use tokio::sync::mpsc;
use tokio::time::timeout;
use tracing::{debug, info, warn};

const OUTBOUND_QUEUE_SIZE: usize = 128;
const AUTH_TIMEOUT: Duration = Duration::from_secs(12);
const IDLE_TIMEOUT: Duration = Duration::from_secs(75);
const CHALLENGE_TTL: Duration = Duration::from_secs(20);
const MAX_PRESENCE_USERS: usize = 256;

pub struct AppState {
    pub cfg: Config,
    pub store: Arc<Store>,
    pub verifier: Verifier,
    /// Locally-connected clients' direct-message event senders, keyed by UUID. Used to route
    /// DirectMessageEvent deliveries to whichever connection currently owns that UUID.
    pub local_events: DashMap<String, mpsc::Sender<ProtoMessage>>,
    pub global_connections: AtomicUsize,
    pub next_event_id: AtomicU64,
}

impl AppState {
    /// Allocates an id for a server-initiated message that isn't a response to any request,
    /// e.g. a DirectMessageEvent pushed to its recipient.
    fn next_event_id(&self) -> u64 {
        self.next_event_id.fetch_add(1, Ordering::Relaxed)
    }
}

#[derive(Serialize)]
pub struct Stats {
    /// Authenticated, presence-registered clients. May trail `connections` briefly for
    /// sockets still mid-handshake.
    authenticated_connections: usize,
    /// Open websocket connections, including ones still authenticating.
    all_connections: usize,
}

pub async fn stats_handler(State(state): State<Arc<AppState>>) -> Json<Stats> {
    Json(Stats {
        authenticated_connections: state.local_events.len(),
        all_connections: state.global_connections.load(Ordering::SeqCst),
    })
}

pub async fn ws_handler(
    ws: WebSocketUpgrade,
    ConnectInfo(addr): ConnectInfo<SocketAddr>,
    headers: HeaderMap,
    State(state): State<Arc<AppState>>,
) -> impl IntoResponse {
    let ip = util::remote_ip(addr, &headers);
    let global = state.global_connections.fetch_add(1, Ordering::SeqCst) + 1;

    debug!(remote_ip = %ip, global_connections = global, "websocket upgrade requested");

    ws.on_upgrade(move |socket| async move {
        handle_connection(socket, ip.clone(), state.clone()).await;
        let remaining = state.global_connections.fetch_sub(1, Ordering::SeqCst) - 1;

        debug!(remote_ip = %ip, global_connections = remaining, "connection slot released");
    })
}

struct AuthResult {
    username: String,
    uuid: String,
    session: String,
    proof_id: u64,
}

async fn handle_connection(socket: WebSocket, ip: String, state: Arc<AppState>) {
    use futures_util::StreamExt;

    info!(remote_ip = %ip, "connection accepted");

    let (ws_tx, mut ws_rx) = socket.split();
    let (out_tx, out_rx) = mpsc::channel::<String>(OUTBOUND_QUEUE_SIZE);

    // Spawned before authentication so queued outbound messages (e.g. AUTH_CHALLENGE) are
    // actually flushed to the socket instead of sitting unread in the mpsc channel.
    let writer_task = tokio::spawn(run_writer(ws_tx, out_rx));

    let auth = match timeout(AUTH_TIMEOUT, authenticate(&mut ws_rx, &out_tx, &state, &ip)).await {
        Ok(Ok(a)) => a,
        Ok(Err(e)) => {
            warn!(remote_ip = %ip, error = %e, "authentication failed");
            let _ = send_error(&out_tx, 0, "AUTH_FAILED", "authentication failed").await;
            drop(out_tx);
            let _ = writer_task.await;
            return;
        }
        Err(_) => {
            warn!(remote_ip = %ip, "authentication timed out");
            drop(out_tx);
            let _ = writer_task.await;
            return;
        }
    };

    info!(remote_ip = %ip, username = %auth.username, uuid = %auth.uuid, session = %auth.session, "authenticated");

    if !state.store.register(&auth.uuid, &auth.username, &auth.session) {
        warn!(username = %auth.username, uuid = %auth.uuid, "presence registration rejected: already online");
        let _ = send_error(&out_tx, auth.proof_id, "ALREADY_ONLINE", "account is already online").await;
        drop(out_tx);
        let _ = writer_task.await;
        return;
    }

    info!(username = %auth.username, uuid = %auth.uuid, "presence registered");

    send_message(
        &out_tx,
        &ProtoMessage::AuthSuccess {
            id: auth.proof_id,
            username: auth.username.clone(),
            uuid: auth.uuid.clone(),
        },
    )
    .await;

    let (local_tx, mut local_rx) = mpsc::channel::<ProtoMessage>(32);
    state.local_events.insert(auth.uuid.clone(), local_tx);

    let mut last_activity = Instant::now();
    let refresh_interval = state.cfg.presence_refresh;
    let mut refresh_tick = tokio::time::interval(refresh_interval);
    refresh_tick.tick().await; // first tick fires immediately; skip it

    let close_reason;

    loop {
        tokio::select! {
            frame = timeout(IDLE_TIMEOUT.saturating_sub(last_activity.elapsed()).max(Duration::from_millis(1)), ws_rx.next()) => {
                match frame {
                    Ok(Some(Ok(WsMessage::Text(text)))) => {
                        last_activity = Instant::now();

                        debug!(username = %auth.username, uuid = %auth.uuid, bytes = text.len(), "frame received");

                        if handle_message(&text, &auth, &state, &out_tx).await.is_err() {
                            close_reason = "message handling failed";
                            break;
                        }
                    }
                    Ok(Some(Ok(WsMessage::Close(frame)))) => {
                        info!(username = %auth.username, uuid = %auth.uuid, frame = ?frame, "client sent close frame");
                        close_reason = "client closed";
                        break;
                    }
                    Ok(None) => {
                        close_reason = "stream ended";
                        break;
                    }
                    Ok(Some(Ok(_))) => {}
                    Ok(Some(Err(e))) => {
                        warn!(username = %auth.username, uuid = %auth.uuid, error = %e, "websocket read error");
                        close_reason = "read error";
                        break;
                    }
                    Err(_) => {
                        warn!(username = %auth.username, uuid = %auth.uuid, idle_for_secs = last_activity.elapsed().as_secs(), "idle timeout");
                        close_reason = "idle timeout";
                        break;
                    }
                }
            }

            event = local_rx.recv() => {
                match event {
                    Some(m) => {
                        debug!(username = %auth.username, uuid = %auth.uuid, message_id = m.id(), message_type = ?m, "delivering local event");
                        send_message(&out_tx, &m).await;
                    }
                    None => {
                        close_reason = "local event channel closed";
                        break;
                    }
                }
            }

            _ = refresh_tick.tick() => {
                if state.store.refresh(&auth.uuid, &auth.username, &auth.session).is_err() {
                    warn!(username = %auth.username, uuid = %auth.uuid, session = %auth.session, "presence refresh lost ownership");
                    close_reason = "presence ownership lost";
                    break;
                }

                debug!(username = %auth.username, uuid = %auth.uuid, "presence refreshed");
            }
        }
    }

    drop(out_tx);
    let _ = writer_task.await;

    state.local_events.remove(&auth.uuid);
    state.store.remove(&auth.uuid, &auth.username, &auth.session);

    info!(remote_ip = %ip, username = %auth.username, uuid = %auth.uuid, reason = close_reason, "connection closed");
}

async fn authenticate(
    ws_rx: &mut futures_util::stream::SplitStream<WebSocket>,
    out_tx: &mpsc::Sender<String>,
    state: &Arc<AppState>,
    ip: &str,
) -> Result<AuthResult, String> {
    let msg = read_message(ws_rx).await?;

    let (start_id, username, uuid) = match msg {
        ProtoMessage::AuthStart { id, username, uuid } => (id, username, uuid),
        _ => return Err("expected auth start".to_string()),
    };

    let claimed_username = username.trim().to_string();

    if !util::valid_username(&claimed_username) {
        return Err("bad auth start".to_string());
    }

    info!(remote_ip = %ip, message_id = start_id, claimed_username = %claimed_username, claimed_uuid = %uuid, "auth: AUTH_START received");

    let server_id = util::random_id();
    let session = util::random_id();

    debug!(remote_ip = %ip, claimed_username = %claimed_username, session = %session, "auth: generated server_id and session");
    let expires = SystemTime::now() + CHALLENGE_TTL;
    let expires_ms = expires
        .duration_since(UNIX_EPOCH)
        .map_err(|e| e.to_string())?
        .as_millis() as i64;

    let challenge_msg = protocol::encode(&ProtoMessage::AuthChallenge {
        id: start_id,
        server_id: server_id.clone(),
        expires_unix_ms: expires_ms,
    })?;

    out_tx.send(challenge_msg).await.map_err(|e| e.to_string())?;

    info!(remote_ip = %ip, message_id = start_id, claimed_username = %claimed_username, server_id = %server_id, expires_unix_ms = expires_ms, "auth: AUTH_CHALLENGE sent");

    let msg = read_message(ws_rx).await?;

    let proof_id = match msg {
        ProtoMessage::AuthProof { id } => id,
        other => {
            warn!(remote_ip = %ip, claimed_username = %claimed_username, message_type = ?other, "auth: expected AUTH_PROOF, got something else");
            return Err("bad auth proof".to_string());
        }
    };

    debug!(remote_ip = %ip, message_id = proof_id, claimed_username = %claimed_username, "auth: AUTH_PROOF received");

    if SystemTime::now() > expires {
        warn!(remote_ip = %ip, claimed_username = %claimed_username, "auth: proof arrived after challenge expiry");
        return Err("auth proof expired".to_string());
    }

    info!(remote_ip = %ip, claimed_username = %claimed_username, offline_mode = state.verifier.is_offline(), "auth: verifying with session service");

    let profile = state
        .verifier
        .verify(&claimed_username, &server_id)
        .await
        .map_err(|e| {
            warn!(remote_ip = %ip, claimed_username = %claimed_username, error = %e, "auth: verify failed");
            e
        })?;

    info!(remote_ip = %ip, profile_name = %profile.name, profile_id = %profile.id, "auth: verify succeeded");

    if profile.name != claimed_username {
        warn!(remote_ip = %ip, claimed_username = %claimed_username, profile_name = %profile.name, "auth: claimed username does not match verified profile");
        return Err("username mismatch".to_string());
    }

    let normalized_uuid = util::normalize_uuid(&profile.id).map_err(|e| e.to_string())?;

    // The claimed UUID is only meaningful to cross-check against a real Mojang profile. In
    // offline mode there is no such profile -- the synthesized UUID is derived from the
    // username locally, which a real client could never have predicted, so requiring it to
    // match would reject every offline-mode client outright.
    if !state.verifier.is_offline() && !uuid.is_empty() {
        let claimed = util::normalize_uuid(&uuid).map_err(|e| e.to_string())?;

        if claimed != normalized_uuid {
            warn!(remote_ip = %ip, claimed_username = %claimed_username, claimed_uuid = %claimed, verified_uuid = %normalized_uuid, "auth: claimed uuid does not match verified profile");
            return Err("uuid mismatch".to_string());
        }
    }

    info!(remote_ip = %ip, username = %profile.name, uuid = %normalized_uuid, session = %session, "auth: succeeded");

    Ok(AuthResult {
        username: profile.name,
        uuid: normalized_uuid,
        session,
        proof_id,
    })
}

async fn read_message(
    ws_rx: &mut futures_util::stream::SplitStream<WebSocket>,
) -> Result<ProtoMessage, String> {
    use futures_util::StreamExt;

    loop {
        match ws_rx.next().await {
            Some(Ok(WsMessage::Text(text))) => return protocol::decode(&text),
            Some(Ok(WsMessage::Ping(_))) | Some(Ok(WsMessage::Pong(_))) => continue,
            Some(Ok(WsMessage::Close(_))) | None => return Err("connection closed".to_string()),
            Some(Ok(_)) => continue,
            Some(Err(e)) => return Err(e.to_string()),
        }
    }
}

/// Drains queued outbound messages onto the socket until the sender side is dropped.
async fn run_writer(mut ws_tx: futures_util::stream::SplitSink<WebSocket, WsMessage>, mut out_rx: mpsc::Receiver<String>) {
    use futures_util::SinkExt;

    while let Some(msg) = out_rx.recv().await {
        if ws_tx.send(WsMessage::Text(msg.into())).await.is_err() {
            break;
        }
    }

    let _ = ws_tx.close().await;
}

async fn handle_message(
    text: &str,
    auth: &AuthResult,
    state: &Arc<AppState>,
    out_tx: &mpsc::Sender<String>,
) -> Result<(), ()> {
    let msg = match protocol::decode(text) {
        Ok(m) => m,
        Err(e) => {
            warn!(username = %auth.username, uuid = %auth.uuid, error = %e, raw = %text, "failed to decode message");
            let _ = send_error(out_tx, 0, "BAD_REQUEST", "").await;
            return Ok(());
        }
    };

    debug!(username = %auth.username, uuid = %auth.uuid, message_id = msg.id(), message_type = ?msg, "message decoded");

    match msg {
        ProtoMessage::PresenceQuery { id, identities } => {
            handle_presence(id, identities, auth, state, out_tx).await;
        }

        ProtoMessage::DirectMessageRequest { id, to, message } => {
            handle_direct_message(id, to, message, auth, state, out_tx).await;
        }

        other => {
            warn!(username = %auth.username, uuid = %auth.uuid, message_id = other.id(), message_type = ?other, "unhandled message type from client");
            let _ = send_error(out_tx, other.id(), "UNKNOWN_TYPE", "").await;
        }
    }

    Ok(())
}

async fn handle_presence(
    id: u64,
    identities: Vec<String>,
    auth: &AuthResult,
    state: &Arc<AppState>,
    out_tx: &mpsc::Sender<String>,
) {
    if identities.is_empty() || identities.len() > MAX_PRESENCE_USERS {
        warn!(from_username = %auth.username, from_uuid = %auth.uuid, message_id = id, count = identities.len(), "presence: rejected, bad identity count");
        let _ = send_error(out_tx, id, "BAD_REQUEST", "").await;
        return;
    }

    info!(from_username = %auth.username, from_uuid = %auth.uuid, message_id = id, identities = ?identities, "presence: query received");

    let mut normalized = Vec::with_capacity(identities.len());

    for v in &identities {
        match util::normalize_identity(v) {
            Ok(n) => normalized.push(n),
            Err(e) => {
                warn!(from_username = %auth.username, from_uuid = %auth.uuid, message_id = id, identity = %v, error = %e, "presence: rejected, bad identity");
                let _ = send_error(out_tx, id, "BAD_IDENTITY", "").await;
                return;
            }
        }
    }

    let online = state.store.presence(&normalized);
    let online_count = online.iter().filter(|&&o| o).count();

    let entries = identities
        .iter()
        .zip(online.iter())
        .map(|(identity, &online)| PresenceEntry {
            identity: identity.clone(),
            online,
        })
        .collect();

    debug!(from_username = %auth.username, from_uuid = %auth.uuid, message_id = id, queried = identities.len(), online = online_count, "presence: query resolved");

    send_message(out_tx, &ProtoMessage::PresenceResult { id, entries }).await;
}

async fn handle_direct_message(
    id: u64,
    to: String,
    message: String,
    auth: &AuthResult,
    state: &Arc<AppState>,
    out_tx: &mpsc::Sender<String>,
) {
    let message = message.trim().to_string();
    let to = match util::normalize_identity(&to) {
        Ok(t) if util::valid_message(&message) => t,
        _ => {
            warn!(from_username = %auth.username, from_uuid = %auth.uuid, message_id = id, to = %to, "direct message: rejected, bad request");
            let _ = send_error(out_tx, id, "BAD_REQUEST", "").await;
            return;
        }
    };

    info!(from_username = %auth.username, from_uuid = %auth.uuid, message_id = id, to = %to, "direct message: request received");

    let owner = state.store.owner(&to);

    let Some((_, destination_uuid)) = owner else {
        info!(from_username = %auth.username, from_uuid = %auth.uuid, message_id = id, to = %to, "direct message: recipient not online");
        send_message(out_tx, &ProtoMessage::DirectMessageResult { id, accepted: false }).await;
        return;
    };

    let event_id = state.next_event_id();

    let event = ProtoMessage::DirectMessageEvent {
        id: event_id,
        from_uuid: auth.uuid.clone(),
        from_username: auth.username.clone(),
        message,
    };

    let accepted = state
        .local_events
        .get(&destination_uuid)
        .is_some_and(|sender| sender.try_send(event).is_ok());

    if accepted {
        info!(from_username = %auth.username, from_uuid = %auth.uuid, message_id = id, event_id, destination_uuid = %destination_uuid, "direct message: delivered");
    } else {
        warn!(from_username = %auth.username, from_uuid = %auth.uuid, message_id = id, event_id, destination_uuid = %destination_uuid, "direct message: delivery failed, recipient channel unavailable");
    }

    send_message(out_tx, &ProtoMessage::DirectMessageResult { id, accepted }).await;
}

async fn send_message(out_tx: &mpsc::Sender<String>, msg: &ProtoMessage) {
    match protocol::encode(msg) {
        Ok(encoded) => {
            if out_tx.send(encoded).await.is_err() {
                warn!(message_id = msg.id(), message_type = ?msg, "failed to queue outbound message, channel closed");
            }
        }
        Err(e) => {
            warn!(message_id = msg.id(), message_type = ?msg, error = %e, "failed to encode outbound message");
        }
    }
}

async fn send_error(out_tx: &mpsc::Sender<String>, id: u64, code: &str, message: &str) -> Result<(), ()> {
    debug!(message_id = id, code, message, "sending error to client");

    send_message(
        out_tx,
        &ProtoMessage::Error {
            id,
            code: code.to_string(),
            message: message.to_string(),
        },
    )
    .await;

    Ok(())
}
