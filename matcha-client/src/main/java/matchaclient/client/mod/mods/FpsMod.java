package matchaclient.client.mod.mods;

import matchaclient.client.mod.config.Setting;
import matchaclient.client.mod.hud.TextHudMod;

import net.minecraft.client.Minecraft;

/** Shows the current framerate. */
public final class FpsMod extends TextHudMod {
	@Setting(id = "suffix", name = "Suffix", description = "Text shown after the number", order = 1)
	public String suffix = " FPS";

	public FpsMod() {
		super("fps", "FPS Display", "Shows your current framerate", 0.01d, 0.01d);
	}

	@Override
	protected String getText() {
		return Minecraft.getDebugFPS() + this.suffix;
	}

	@Override
	public boolean shouldRender() {
		// Framerate is meaningful even without a world loaded.
		return true;
	}
}
