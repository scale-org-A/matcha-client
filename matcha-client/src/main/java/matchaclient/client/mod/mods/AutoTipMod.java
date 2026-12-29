package matchaclient.client.mod.mods;

import matchaclient.client.mod.AbstractMod;
import matchaclient.client.mod.ModCategory;
import matchaclient.client.mod.config.Setting;
import matchaclient.client.server.ServerDetector;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;

/**
 * Periodically sends the Hypixel tip command.
 *
 * <p>Driven from the client tick against the wall clock, so the interval means the same thing
 * whether or not the game was lagging, and nothing can fire while the player is disconnected.
 */
public final class AutoTipMod extends AbstractMod {
	@Setting(id = "interval", name = "Interval", min = 60d, max = 3600d, unit = "s", order = 1)
	public int intervalSeconds = 900;

	@Setting(id = "target_player", name = "Player To Tip",
			description = "Leave blank to tip everyone", order = 2)
	public String targetPlayer = "";

	@Setting(id = "only_hypixel", name = "Only On Hypixel",
			description = "The tip command exists only there", order = 3)
	public boolean onlyHypixel = true;

	/** When the interval last restarted; 0 while there is nothing to count from. */
	private long lastTipMillis;

	public AutoTipMod() {
		super("autotip", "AutoTip", "Sends /tip on Hypixel now and then", ModCategory.CHAT);
	}

	@Override
	protected void onEnable() {
		// Wait a full interval before the first tip rather than firing immediately.
		this.lastTipMillis = System.currentTimeMillis();
	}

	@Override
	public void onTick() {
		EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;

		if (player == null) {
			// Restart the count on the next join, so reconnecting does not tip instantly.
			this.lastTipMillis = 0L;
			return;
		}

		if (this.onlyHypixel && !ServerDetector.isOnHypixel()) return;

		long now = System.currentTimeMillis();

		if (this.lastTipMillis == 0L) {
			this.lastTipMillis = now;
			return;
		}

		if (now - this.lastTipMillis < this.intervalSeconds * 1000L) return;

		this.lastTipMillis = now;

		player.sendChatMessage(buildCommand());
	}

	private String buildCommand() {
		String target = this.targetPlayer == null ? "" : this.targetPlayer.trim();

		return target.isEmpty() ? "/tipall" : "/tip " + target;
	}
}
