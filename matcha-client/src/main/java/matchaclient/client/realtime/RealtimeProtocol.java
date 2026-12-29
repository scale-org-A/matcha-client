package matchaclient.client.realtime;

import com.google.gson.annotations.SerializedName;

import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Every realtime protocol message, mirroring the Rust server's {@code protocol.rs}. The wire
 * form flattens the {@code type} tag and a message's own fields into one JSON object, e.g.
 * {@code {"type":"AUTH_START","username":"...","uuid":"..."}} -- see
 * {@link RealtimeTypeAdapterFactoryImpl}.
 */
public final class RealtimeProtocol {
	private RealtimeProtocol() {
	}

	/** Base class for every realtime protocol message. Every message carries an id: the sender
	 * assigns it, and any response echoes it back so the sender knows which request it answers. */
	@Getter
	public abstract static class RealtimeMessage {
		private final transient MessageType type;
		private final long id;

		protected RealtimeMessage(MessageType type, long id) {
			this.type = type;
			this.id = id;
		}
	}

	@Getter
	public enum MessageType {
		AUTH_START(AuthStart.class),
		AUTH_CHALLENGE(AuthChallenge.class),
		AUTH_PROOF(AuthProof.class),
		AUTH_SUCCESS(AuthSuccess.class),

		PRESENCE_QUERY(PresenceQuery.class),
		PRESENCE_RESULT(PresenceResult.class),

		DIRECT_MESSAGE_REQUEST(DirectMessageRequest.class),
		DIRECT_MESSAGE_RESULT(DirectMessageResult.class),
		DIRECT_MESSAGE_EVENT(DirectMessageEvent.class),

		ERROR(ErrorMessage.class);

		private final Class<? extends RealtimeMessage> messageClass;

		MessageType(Class<? extends RealtimeMessage> messageClass) {
			this.messageClass = messageClass;
		}
	}

	@Getter
	public static final class AuthStart extends RealtimeMessage {
		private final String username;
		private final String uuid;

		public AuthStart(long id, String username, String uuid) {
			super(MessageType.AUTH_START, id);
			this.username = username;
			this.uuid = uuid;
		}
	}

	@Getter
	public static final class AuthChallenge extends RealtimeMessage {
		@SerializedName("server_id")
		private String serverId;

		@SerializedName("expires_unix_ms")
		private long expiresUnixMs;

		public AuthChallenge() {
			super(MessageType.AUTH_CHALLENGE, 0);
		}
	}

	/** The proof is implicit in having completed the Mojang join challenge. */
	public static final class AuthProof extends RealtimeMessage {
		public AuthProof(long id) {
			super(MessageType.AUTH_PROOF, id);
		}
	}

	@Getter
	public static final class AuthSuccess extends RealtimeMessage {
		private String username;
		private String uuid;

		public AuthSuccess() {
			super(MessageType.AUTH_SUCCESS, 0);
		}
	}

	@Getter
	public static final class PresenceQuery extends RealtimeMessage {
		private final List<String> identities;

		public PresenceQuery(long id, List<String> identities) {
			super(MessageType.PRESENCE_QUERY, id);
			this.identities = identities;
		}
	}

	@Getter
	@NoArgsConstructor
	public static final class PresenceEntry {
		private String identity;
		private boolean online;
	}

	@Getter
	public static final class PresenceResult extends RealtimeMessage {
		private List<PresenceEntry> entries;

		public PresenceResult() {
			super(MessageType.PRESENCE_RESULT, 0);
		}
	}

	@Getter
	public static final class DirectMessageRequest extends RealtimeMessage {
		private final String to;
		private final String message;

		public DirectMessageRequest(long id, String to, String message) {
			super(MessageType.DIRECT_MESSAGE_REQUEST, id);
			this.to = to;
			this.message = message;
		}
	}

	@Getter
	public static final class DirectMessageResult extends RealtimeMessage {
		private boolean accepted;

		public DirectMessageResult() {
			super(MessageType.DIRECT_MESSAGE_RESULT, 0);
		}
	}

	@Getter
	public static final class DirectMessageEvent extends RealtimeMessage {
		@SerializedName("from_uuid")
		private String fromUuid;

		@SerializedName("from_username")
		private String fromUsername;

		private String message;

		public DirectMessageEvent() {
			super(MessageType.DIRECT_MESSAGE_EVENT, 0);
		}
	}

	@Getter
	public static final class ErrorMessage extends RealtimeMessage {
		private String code;
		private String message;

		public ErrorMessage() {
			super(MessageType.ERROR, 0);
		}
	}

}
