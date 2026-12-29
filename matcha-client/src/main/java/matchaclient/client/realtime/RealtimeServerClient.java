package matchaclient.client.realtime;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import lombok.Getter;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import javax.net.ssl.SSLContext;
import java.io.IOException;
import java.net.URI;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public final class RealtimeServerClient extends WebSocketClient {
	static final Gson GSON = new GsonBuilder()
		.registerTypeAdapterFactory(RealtimeTypeAdapterFactoryImpl.INSTANCE)
		.create();

	private static final long REQUEST_TIMEOUT_SECONDS = 10L;
	private static final long CONNECT_TIMEOUT_SECONDS = 10L;

	private static final long RECONNECT_INITIAL_DELAY_SECONDS = 1L;
	private static final long RECONNECT_MAX_DELAY_SECONDS = 30L;

	private final SessionJoiner sessionJoiner;
	private final RealtimeServerListener listener;

	private final ScheduledExecutorService scheduler;
	private final AtomicLong nextMessageId = new AtomicLong(1);

	/** Requests awaiting a response, keyed by the request's own id (echoed back by the server). */
	private final Map<Long, CompletableFuture<?>> pending = new ConcurrentHashMap<>();

	@Getter
	private volatile boolean authenticated = false;

	/** Set once close() is called explicitly, so onClose/onError know not to auto-reconnect. */
	private volatile boolean intentionallyClosed = false;

	/** The credentials from the most recent connect() call, replayed on every reconnect. */
	private volatile String lastUsername;
	private volatile String lastUuid;

	private volatile long reconnectDelaySeconds = RECONNECT_INITIAL_DELAY_SECONDS;
	private final AtomicBoolean reconnectScheduled = new AtomicBoolean(false);

	public RealtimeServerClient(URI serverUri, SSLContext sslContext, SessionJoiner sessionJoiner, RealtimeServerListener listener) {
		super(serverUri);
		this.setSocketFactory(sslContext.getSocketFactory());

		this.sessionJoiner = Objects.requireNonNull(sessionJoiner, "sessionJoiner");
		this.listener = Objects.requireNonNull(listener, "listener");
		this.scheduler = Executors.newSingleThreadScheduledExecutor();
	}

	/**
	 * Connects, completes the Mojang join challenge, and resolves after AUTH_SUCCESS. On an
	 * unexpected close or error afterwards, the client automatically reconnects and replays
	 * this same handshake with exponential backoff until it succeeds or {@link #close()} is
	 * called explicitly.
	 */
	public CompletableFuture<RealtimeProtocol.AuthSuccess> connect(final String username, final String uuid) {
		this.lastUsername = username;
		this.lastUuid = uuid;

		final CompletableFuture<RealtimeProtocol.AuthSuccess> result = new CompletableFuture<>();

		try {
			boolean isConnected = this.connectBlocking(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS);

			if (!isConnected) {
				throw new IOException("Couldn't connect to realtime server.");
			}

			authenticate(username, uuid, result);
		} catch (Throwable t) {
			result.completeExceptionally(t);
		}

		return result;
	}

	private void authenticate(String username, String uuid, CompletableFuture<RealtimeProtocol.AuthSuccess> result) {
		this.<RealtimeProtocol.AuthChallenge>request(new RealtimeProtocol.AuthStart(nextMessageId.getAndIncrement(), username, uuid))
			.thenCompose(challenge -> {
				if (challenge.getServerId() == null || challenge.getServerId().isEmpty()) {
					throw new CompletionIOException(new IOException("server sent an empty authentication challenge"));
				}

				if (challenge.getExpiresUnixMs() > 0 && System.currentTimeMillis() >= challenge.getExpiresUnixMs()) {
					throw new CompletionIOException(new IOException("authentication challenge already expired"));
				}

				try {
					sessionJoiner.joinServer(challenge.getServerId());
				} catch (Exception e) {
					listener.onAuthWarning(e);
				}

				return this.<RealtimeProtocol.AuthSuccess>request(new RealtimeProtocol.AuthProof(nextMessageId.getAndIncrement()));
			})
			.whenComplete((success, throwable) -> {
				if (throwable != null) {
					result.completeExceptionally(unwrap(throwable));
					return;
				}

				this.authenticated = true;
				this.reconnectDelaySeconds = RECONNECT_INITIAL_DELAY_SECONDS;
				listener.onAuthenticated(success);
				result.complete(success);
			});
	}

	/**
	 * Schedules a reconnect attempt after the current backoff delay, doubling the delay (up to
	 * {@link #RECONNECT_MAX_DELAY_SECONDS}) for next time if this attempt also fails.
	 */
	private void scheduleReconnect() {
		if (intentionallyClosed || !reconnectScheduled.compareAndSet(false, true)) {
			return;
		}

		long delay = reconnectDelaySeconds;
		reconnectDelaySeconds = Math.min(reconnectDelaySeconds * 2, RECONNECT_MAX_DELAY_SECONDS);

		scheduler.schedule(this::attemptReconnect, delay, TimeUnit.SECONDS);
	}

	private void attemptReconnect() {
		reconnectScheduled.set(false);

		if (intentionallyClosed) {
			return;
		}

		try {
			boolean isConnected = this.reconnectBlocking();

			if (!isConnected) {
				scheduleReconnect();
				return;
			}

			CompletableFuture<RealtimeProtocol.AuthSuccess> result = new CompletableFuture<>();
			result.whenComplete((success, throwable) -> {
				if (throwable != null) {
					listener.onAuthWarning(throwable instanceof Exception ? (Exception) throwable : new IOException(throwable));
					scheduleReconnect();
				}
			});

			authenticate(lastUsername, lastUuid, result);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (Throwable t) {
			scheduleReconnect();
		}
	}

	public CompletableFuture<Map<String, Boolean>> queryPresence(Collection<String> identities) {
		requireAuthenticated();
		Objects.requireNonNull(identities, "identities");

		List<String> checked = new ArrayList<>(identities.size());

		for (String identity : identities) {
			checked.add(requireNonBlank(identity, "identity"));
		}

		if (checked.isEmpty()) {
			return CompletableFuture.completedFuture(Collections.emptyMap());
		}

		return this.<RealtimeProtocol.PresenceResult>request(new RealtimeProtocol.PresenceQuery(nextMessageId.getAndIncrement(), checked))
			.thenApply(result -> {
				Map<String, Boolean> values = new LinkedHashMap<>();

				if (result.getEntries() != null) {
					result.getEntries().forEach(entry -> values.put(entry.getIdentity(), entry.isOnline()));
				}

				return Collections.unmodifiableMap(values);
			});
	}

	public CompletableFuture<Boolean> sendDirectMessage(String recipient, String message) {
		requireAuthenticated();

		RealtimeProtocol.DirectMessageRequest req = new RealtimeProtocol.DirectMessageRequest(
			nextMessageId.getAndIncrement(),
			requireNonBlank(recipient, "recipient"),
			requireNonBlank(message, "message")
		);

		return this.<RealtimeProtocol.DirectMessageResult>request(req)
			.thenApply(RealtimeProtocol.DirectMessageResult::isAccepted);
	}

	@SuppressWarnings("unchecked")
	private <T extends RealtimeProtocol.RealtimeMessage> CompletableFuture<T> request(RealtimeProtocol.RealtimeMessage outgoing) {
		final CompletableFuture<T> future = new CompletableFuture<>();
		final long id = outgoing.getId();

		pending.put(id, future);

		try {
			sendMessage(outgoing);
		} catch (Throwable t) {
			pending.remove(id);
			future.completeExceptionally(t);
			return future;
		}

		scheduler.schedule(() -> {
			CompletableFuture<?> removed = pending.remove(id);

			if (removed != null) {
				removed.completeExceptionally(new TimeoutException(outgoing.getType() + " request timed out"));
			}
		}, REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS);

		return future;
	}

	@Override
	public void close() {
		this.intentionallyClosed = true;

		super.close();

		IOException closedException = new IOException("client closed");

		for (CompletableFuture<?> request : pending.values()) {
			request.completeExceptionally(closedException);
		}

		pending.clear();
		scheduler.shutdownNow();
	}

	@Override
	public void onOpen(ServerHandshake handshakedata) {
	}

	@Override
	public void onMessage(String rawMessage) {
		RealtimeProtocol.RealtimeMessage message;

		try {
			message = RealtimeServerClient.GSON.fromJson(rawMessage, RealtimeProtocol.RealtimeMessage.class);
		} catch (JsonParseException e) {
			listener.onServerError(new RealtimeServerException("BAD_MESSAGE", "received invalid message: " + e.getMessage()));
			return;
		}

		if (message == null) {
			listener.onServerError(new RealtimeServerException("BAD_MESSAGE", "received null message"));
			return;
		}

		switch (message.getType()) {
			case DIRECT_MESSAGE_EVENT:
				listener.onDirectMessage((RealtimeProtocol.DirectMessageEvent) message);
				return;

			case ERROR:
				this.handleErrorMessage((RealtimeProtocol.ErrorMessage) message);
				return;

			case AUTH_CHALLENGE:
			case AUTH_SUCCESS:
			case PRESENCE_RESULT:
			case DIRECT_MESSAGE_RESULT:
				this.completePending(message);
				return;

			default:
				listener.onServerError(new RealtimeServerException("UNEXPECTED_MESSAGE", "unexpected server message: " + message.getType()));
		}
	}

	@SuppressWarnings("unchecked")
	private void completePending(RealtimeProtocol.RealtimeMessage message) {
		CompletableFuture<?> removed = pending.remove(message.getId());

		if (removed == null) {
			return;
		}

		((CompletableFuture<RealtimeProtocol.RealtimeMessage>) removed).complete(message);
	}

	private void handleErrorMessage(RealtimeProtocol.ErrorMessage msg) {
		CompletableFuture<?> removed = pending.remove(msg.getId());
		RealtimeServerException exception = new RealtimeServerException(msg.getCode(), msg.getMessage());

		if (removed != null) {
			removed.completeExceptionally(exception);
		} else {
			listener.onServerError(exception);
		}
	}

	@Override
	public void onClose(int code, String reason, boolean remote) {
		this.authenticated = false;

		IOException closedException = new IOException("connection closed" + (remote ? " by server: " + reason : ""));

		for (CompletableFuture<?> request : pending.values()) {
			request.completeExceptionally(closedException);
		}

		pending.clear();

		listener.onDisconnected(remote ? closedException : null);

		scheduleReconnect();
	}

	@Override
	public void onError(Exception ex) {
		listener.onDisconnected(ex);

		// java_websocket also fires onClose for the same failure, which schedules the actual
		// reconnect; scheduleReconnect() is idempotent (reconnectScheduled guards it) so calling
		// it here too is harmless, but onClose already covers this path.
	}

	private void sendMessage(RealtimeProtocol.RealtimeMessage message) throws IOException {
		if (!this.isOpen()) {
			throw new IOException("realtime client is not connected");
		}

		this.send(GSON.toJson(message, RealtimeProtocol.RealtimeMessage.class));
	}

	private void requireAuthenticated() {
		if (!authenticated) {
			throw new IllegalStateException("realtime client is not authenticated");
		}
	}

	private static String requireNonBlank(String value, String name) {
		if (value == null || value.trim().isEmpty()) {
			throw new IllegalArgumentException(name + " must not be blank");
		}

		return value;
	}

	private static Throwable unwrap(Throwable t) {
		if (t instanceof CompletionIOException) {
			return t.getCause();
		}

		return (t instanceof java.util.concurrent.CompletionException) && t.getCause() != null ? t.getCause() : t;
	}

	/** Wraps a checked IOException so it can be thrown from a CompletableFuture pipeline. */
	private static final class CompletionIOException extends RuntimeException {
		CompletionIOException(IOException cause) {
			super(cause);
		}
	}
}
