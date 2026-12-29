package matchaclient.client.mod.mods;

import java.util.ArrayDeque;
import java.util.Deque;

import matchaclient.client.mod.config.Setting;
import matchaclient.client.mod.hud.TextHudMod;
import org.lwjgl.input.Mouse;

/**
 * Counts clicks in the last second.
 *
 * <p>Sampling happens in {@link #onTick()} rather than while rendering, so the count does not
 * depend on framerate.
 */
public final class CpsMod extends TextHudMod {
	private static final long WINDOW_MILLIS = 1000L;

	@Setting(id = "show_right", name = "Show Right Clicks", order = 1)
	public boolean showRight = true;

	@Setting(id = "separator", name = "Separator", visibleIf = "show_right", order = 2)
	public String separator = " | ";

	@Setting(id = "suffix", name = "Suffix", order = 3)
	public String suffix = " CPS";

	private final Deque<Long> leftClicks = new ArrayDeque<>();
	private final Deque<Long> rightClicks = new ArrayDeque<>();

	private boolean leftWasDown;
	private boolean rightWasDown;

	public CpsMod() {
		super("cps", "CPS Display", "Counts your clicks per second", 0.01d, 0.06d);
	}

	@Override
	public void onTick() {
		boolean leftDown = Mouse.isButtonDown(0);
		boolean rightDown = Mouse.isButtonDown(1);

		// Only a press transition counts, so holding the button does not inflate the rate.
		if (leftDown && !this.leftWasDown) {
			this.leftClicks.addLast(System.currentTimeMillis());
		}

		if (rightDown && !this.rightWasDown) {
			this.rightClicks.addLast(System.currentTimeMillis());
		}

		this.leftWasDown = leftDown;
		this.rightWasDown = rightDown;

		prune(this.leftClicks);
		prune(this.rightClicks);
	}

	private void prune(Deque<Long> clicks) {
		long cutoff = System.currentTimeMillis() - WINDOW_MILLIS;

		while (!clicks.isEmpty() && clicks.peekFirst() < cutoff) {
			clicks.removeFirst();
		}
	}

	@Override
	protected String getText() {
		// Prune on read too: with the game paused no ticks arrive, and a stale count would
		// otherwise linger on screen.
		prune(this.leftClicks);
		prune(this.rightClicks);

		if (this.showRight) {
			return this.leftClicks.size() + this.separator + this.rightClicks.size() + this.suffix;
		}

		return this.leftClicks.size() + this.suffix;
	}

	@Override
	public boolean shouldRender() {
		return true;
	}
}
