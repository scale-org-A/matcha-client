use serde::{Deserialize, Serialize};

/// A single WebSocket text frame's worth of protocol message. Internally tagged on `type`, so
/// the wire form flattens the tag and the variant's fields into one JSON object, e.g.
/// `{"type":"AUTH_START","username":"...","uuid":"..."}` -- no separate envelope/data nesting.
#[derive(Debug, Serialize, Deserialize)]
#[serde(tag = "type", rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Message {
    AuthStart {
        id: u64,
        username: String,
        #[serde(default)]
        uuid: String,
    },
    AuthChallenge {
        id: u64,
        server_id: String,
        expires_unix_ms: i64,
    },
    AuthProof {
        id: u64,
    },
    AuthSuccess {
        id: u64,
        username: String,
        uuid: String,
    },
    PresenceQuery {
        id: u64,
        identities: Vec<String>,
    },
    PresenceResult {
        id: u64,
        entries: Vec<PresenceEntry>,
    },
    DirectMessageRequest {
        id: u64,
        to: String,
        message: String,
    },
    DirectMessageResult {
        id: u64,
        accepted: bool,
    },
    DirectMessageEvent {
        id: u64,
        from_uuid: String,
        from_username: String,
        message: String,
    },
    Error {
        id: u64,
        code: String,
        #[serde(default, skip_serializing_if = "String::is_empty")]
        message: String,
    },
}

impl Message {
    /// The id of the message this responds to (for client-sent requests, its own id).
    pub fn id(&self) -> u64 {
        match self {
            Message::AuthStart { id, .. }
            | Message::AuthChallenge { id, .. }
            | Message::AuthProof { id, .. }
            | Message::AuthSuccess { id, .. }
            | Message::PresenceQuery { id, .. }
            | Message::PresenceResult { id, .. }
            | Message::DirectMessageRequest { id, .. }
            | Message::DirectMessageResult { id, .. }
            | Message::DirectMessageEvent { id, .. }
            | Message::Error { id, .. } => *id,
        }
    }
}

#[derive(Debug, Serialize, Deserialize)]
pub struct PresenceEntry {
    pub identity: String,
    pub online: bool,
}

pub fn encode(message: &Message) -> Result<String, String> {
    let out = serde_json::to_string(message).map_err(|e| e.to_string())?;

    Ok(out)
}

pub fn decode(raw: &str) -> Result<Message, String> {
    serde_json::from_str(raw).map_err(|_| "invalid json message".to_string())
}
