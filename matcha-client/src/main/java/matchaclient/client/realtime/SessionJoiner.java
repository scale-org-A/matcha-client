package matchaclient.client.realtime;

public interface SessionJoiner {
	/**
	 * Calls Minecraft's session service joinServer operation for serverId.
	 * Implementations must throw when Mojang rejects or cannot complete the join.
	 */
	void joinServer(String serverId) throws Exception;
}
