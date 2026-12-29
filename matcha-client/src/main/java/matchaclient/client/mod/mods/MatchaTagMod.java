package matchaclient.client.mod.mods;

import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import matchaclient.client.MatchaClient;
import matchaclient.client.mod.AbstractMod;
import matchaclient.client.mod.ModCategory;
import matchaclient.client.realtime.RealtimeServerClient;

/**
 * Marks other players in the world who are also online with Matcha Client, so their nametag
 * can show a small badge (see {@code MixinRender}).
 *
 * <p>Presence is looked up once per player, the moment their entity is added to the world
 * (see {@code MixinWorldClient}) -- not polled -- and cached here keyed by UUID until they
 * leave. A player who joins after presence was already checked (unlikely, since the entity add
 * and the check happen together) simply is not re-checked; this mirrors how the nametag itself
 * only reflects the player's state as of when they were last rendered.
 */
public final class MatchaTagMod extends AbstractMod {
	private final Map<UUID, Boolean> presence = new ConcurrentHashMap<>();

	public MatchaTagMod() {
		super("matcha_tag", "Matcha Tags", "Shows a badge on players also using Matcha Client",
				ModCategory.VISUAL);
	}

	/** Whether {@code uuid} is known to be online with Matcha. False while still checking. */
	public boolean isOnline(UUID uuid) {
		return Boolean.TRUE.equals(this.presence.get(uuid));
	}

	/**
	 * Starts a presence check for a newly-added player. Safe to call for every player entity
	 * added to the world, including ones already checked -- the realtime client's own request
	 * plumbing is cheap per call, and re-checking simply refreshes the cached value.
	 */
	public void checkPresence(UUID uuid) {
		if (!isEnabled() || uuid == null) return;

		RealtimeServerClient client = MatchaClient.getInstance() == null
				? null
				: MatchaClient.getInstance().getRealtimeClient();

		if (client == null || !client.isAuthenticated()) return;

		client.queryPresence(Collections.singleton(uuid.toString()))
				.whenComplete((result, throwable) -> {
					if (throwable != null || result == null) return;

					Boolean online = result.get(uuid.toString());

					if (online != null) {
						this.presence.put(uuid, online);
					}
				});
	}

	/** Drops a player's cached presence once they leave the world. */
	public void forget(UUID uuid) {
		if (uuid != null) {
			this.presence.remove(uuid);
		}
	}
}
