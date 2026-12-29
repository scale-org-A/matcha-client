package matchaclient.client.realtime;

import matchaclient.client.realtime.RealtimeProtocol.AuthSuccess;
import matchaclient.client.realtime.RealtimeProtocol.DirectMessageEvent;

public interface RealtimeServerListener {
	void onAuthenticated(AuthSuccess authenticated);

	/** Called when joining the Mojang session service fails during the handshake. Not fatal --
	 * the realtime server may be running in offline mode and never check the join anyway. */
	void onAuthWarning(Exception cause);

	void onDirectMessage(DirectMessageEvent message);
	void onServerError(RealtimeServerException error);
	void onDisconnected(Throwable cause);
}
