package matchaclient.client.mod.mods;

import matchaclient.client.mod.config.Setting;
import matchaclient.client.mod.hud.TextHudMod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.network.NetworkPlayerInfo;

/**
 * Shows the latency the server reports for the local player.
 *
 * <p>1.8.9 exposes ping only through the tab list, which the server refreshes every few
 * seconds. The value is therefore the server's own estimate rather than a measurement taken
 * here, and it reads as unavailable in singleplayer or before the list has synced.
 */
public final class PingMod extends TextHudMod {
	@Setting(id = "suffix", name = "Suffix", order = 1)
	public String suffix = "ms";

	@Setting(id = "prefix", name = "Prefix", order = 2)
	public String prefix = "Ping: ";

	@Setting(id = "color_by_quality", name = "Color By Quality",
			description = "Green, yellow or red depending on latency", order = 3)
	public boolean colorByQuality = true;

	@Setting(id = "good_threshold", name = "Good Below (ms)", min = 20d, max = 300d,
			visibleIf = "color_by_quality", order = 4)
	public int goodThreshold = 80;

	@Setting(id = "poor_threshold", name = "Poor Above (ms)", min = 100d, max = 800d,
			visibleIf = "color_by_quality", order = 5)
	public int poorThreshold = 250;

	public PingMod() {
		super("ping", "Ping Display", "Shows your latency to the server", 0.01d, 0.21d);
	}

	/** Latency in milliseconds, or -1 when the server has not reported one. */
	private long currentPing() {
		Minecraft minecraft = Minecraft.getMinecraft();
		ServerData currentServerData = minecraft.getCurrentServerData();

		if (currentServerData == null) {
			return -1;
		}

		return currentServerData.pingToServer;
	}

	@Override
	protected String getText() {
		long ping = currentPing();

		if (ping < 0) {
			return this.prefix + "-";
		}

		return this.prefix + ping + this.suffix;
	}

	@Override
	protected String getEditorText() {
		return this.prefix + "42" + this.suffix;
	}

	@Override
	public void render() {
		long ping = currentPing();

		if (this.colorByQuality && ping >= 0) {
			// Swap the configured colour for the quality colour just for this frame.
			java.awt.Color configured = this.textColor;
			this.textColor = qualityColor(ping);

			try {
				super.render();
			} finally {
				this.textColor = configured;
			}

			return;
		}

		super.render();
	}

	private java.awt.Color qualityColor(long ping) {
		if (ping <= this.goodThreshold) return new java.awt.Color(126, 217, 87);
		if (ping >= this.poorThreshold) return new java.awt.Color(224, 87, 74);

		return new java.awt.Color(240, 196, 76);
	}
}
