package matchaclient.client.ui.screen;

import matchaclient.client.render.Draw;
import matchaclient.client.render.Gradient;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.render.font.Fonts;
import matchaclient.client.render.font.MatchaFontRenderer;
import matchaclient.client.ui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;

/**
 * A rounded, animated main-menu button.
 *
 * <p>Extends {@link GuiButton} rather than using the client's own widget framework so that
 * vanilla's screen plumbing -- hit testing, click sounds and {@code actionPerformed}
 * dispatch -- continues to work unchanged. Only the drawing is replaced.
 *
 * <p>Hover is eased manually against wall-clock time instead of through {@code AnimatedValue},
 * because a {@code GuiButton} is rebuilt on every {@code initGui} and a per-frame float is
 * simpler than re-targeting animated styles from inside a draw call. It drives colour only --
 * the button does not move or grow, so the menu stays still while the cursor crosses it.
 */
public class MatchaMenuButton extends GuiButton {
	public enum Style {
		/** Filled brand gradient, for the one action the menu wants to suggest. */
		PRIMARY,
		/** Translucent plate, for everything else. */
		SECONDARY
	}



	/** Seconds for hover to reach full strength. */
	private static final float HOVER_SECONDS = 0.14f;

	private final Style style;

	private float hover;
	private long lastFrameNanos;

	public MatchaMenuButton(int id, int x, int y, int width, int height, String text, Style style) {
		super(id, x, y, width, height, text);

		this.style = style;
	}

	@Override
	public void drawButton(Minecraft minecraft, int mouseX, int mouseY) {
		if (!this.visible) return;

		this.hovered = mouseX >= this.xPosition && mouseY >= this.yPosition
				&& mouseX < this.xPosition + this.width
				&& mouseY < this.yPosition + this.height;

		advanceHover();

		float radius = Math.min(this.height / 2f, Theme.RADIUS_LARGE + 2f);

		// Hover is expressed purely as a colour change -- no movement, no added ornament, so
		// the row stays visually still under the cursor.
		float x = this.xPosition;
		float y = this.yPosition;
		float width = this.width;
		float height = this.height;

		drawSurface(x, y, width, height, radius);
		drawLabel(x, y, width, height);
	}

	/** Eases {@link #hover} toward the current hovered state using frame-to-frame delta time. */
	private void advanceHover() {
		long now = System.nanoTime();

		// First frame after construction has no previous timestamp to measure against.
		float delta = this.lastFrameNanos == 0L
				? 0f
				: (now - this.lastFrameNanos) / 1_000_000_000f;

		this.lastFrameNanos = now;

		// A long pause (screen switch, lag spike) would otherwise jump the animation.
		if (delta > 0.1f) {
			delta = 0.1f;
		}

		float target = this.hovered && this.enabled ? 1f : 0f;
		float step = delta / HOVER_SECONDS;

		if (this.hover < target) {
			this.hover = Math.min(target, this.hover + step);
		} else if (this.hover > target) {
			this.hover = Math.max(target, this.hover - step);
		}
	}

	private void drawSurface(float x, float y, float width, float height, float radius) {
		float opacity = this.enabled ? 1f : 0.45f;

		if (this.style == Style.PRIMARY) {
			// Brighten the whole gradient on hover rather than overlaying a wash, which would
			// mute the brand colour.
			float boost = this.hover * 0.09f;

			Draw.roundedGradientRect(x, y, width, height, radius,
					Gradient.of(
							Theme.MATCHA_BRIGHT.brighter(boost).scaleAlpha(opacity),
							Theme.MATCHA.brighter(boost).scaleAlpha(opacity),
							100f));

			Draw.outlineRoundedRect(x, y, width, height, radius, 1f,
					MatchaColor.WHITE.scaleAlpha((0.18f + this.hover * 0.22f) * opacity));

			return;
		}

		// A dark plate that lightens under the cursor. Kept fairly opaque: the scrimmed panorama
		// behind it is pale, and a more transparent plate let that brightness through and
		// swallowed the label.
		MatchaColor base = MatchaColor.rgba(28, 32, 28, 225)
				.lerp(MatchaColor.rgba(58, 68, 58, 240), this.hover);

		Draw.roundedRect(x, y, width, height, radius, base.scaleAlpha(opacity));

		Draw.outlineRoundedRect(x, y, width, height, radius, 1f,
				Theme.BORDER.lerp(Theme.MATCHA_BRIGHT.scaleAlpha(0.5f), this.hover)
						.scaleAlpha(opacity));
	}

	private void drawLabel(float x, float y, float width, float height) {
		MatchaFontRenderer font = Fonts.medium;

		if (font == null) return;

		String text = this.displayString;

		if (text == null || text.isEmpty()) return;

		MatchaColor color = this.style == Style.PRIMARY
				? Theme.TEXT_ON_ACCENT
				: Theme.TEXT_MUTED.lerp(Theme.TEXT, this.hover);

		if (!this.enabled) {
			color = color.scaleAlpha(0.5f);
		}

		font.drawCenteredBoth(text, x + width / 2f, y + height / 2f, color);
	}
}
