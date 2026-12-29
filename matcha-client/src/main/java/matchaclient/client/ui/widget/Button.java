package matchaclient.client.ui.widget;

import java.util.function.Consumer;

import matchaclient.client.render.Draw;
import matchaclient.client.render.Gradient;
import matchaclient.client.render.font.Fonts;
import matchaclient.client.render.font.MatchaFontRenderer;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.ui.Theme;
import matchaclient.client.ui.anim.Transition;
import matchaclient.client.ui.core.Element;
import lombok.Getter;
import lombok.Setter;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.util.ResourceLocation;

/**
 * A clickable button with animated hover and press states.
 *
 * <p>Three visual variants cover the client's needs: a filled accent button for primary
 * actions, a subtle surface button, and a borderless ghost button for low-emphasis controls.
 *
 * <p>PRIMARY and SURFACE deliberately mirror {@link matchaclient.client.ui.screen.MatchaMenuButton},
 * the main menu's own button -- a brand gradient fill for primary actions and a dark plate that
 * lightens on hover for everything else -- so a button looks the same wherever it appears in the
 * client rather than the main menu and every other screen each having their own button language.
 */
public class Button extends Element {
	public enum Variant {
		PRIMARY,
		SURFACE,
		GHOST,
		DANGER
	}

	/** Matches {@code MatchaMenuButton}'s resting plate; a dark surface that lightens on hover. */
	private static final MatchaColor SURFACE_RESTING = MatchaColor.rgba(28, 32, 28, 225);
	private static final MatchaColor SURFACE_HOVERED = MatchaColor.rgba(58, 68, 58, 240);

	/** Seconds for hover to reach full strength, matching {@code MatchaMenuButton}. */
	private static final float HOVER_SECONDS = 0.14f;

	@Getter @Setter private String label;
	@Getter @Setter private MatchaFontRenderer font;
	@Getter @Setter private boolean playClickSound = true;
	@Getter private Variant variant = Variant.SURFACE;

	private Consumer<Button> action;
	private boolean pressed;

	/** Eased 0..1 hover strength, advanced against wall-clock time like the main menu's buttons. */
	private float hover;
	private long lastFrameNanos;

	public Button(String label, Consumer<Button> action) {
		this.label = label;
		this.action = action;
		this.font = Fonts.medium;

		getStyle().padding(Theme.GAP, Theme.GAP_LOOSE).cornerRadius(Theme.RADIUS_LARGE + 2f);

		getStyle().getTextColor().setTransition(Theme.HOVER);

		applyVariant();
	}

	public static Button primary(String label, Consumer<Button> action) {
		Button button = new Button(label, action);
		button.setVariant(Variant.PRIMARY);

		return button;
	}

	public static Button surface(String label, Consumer<Button> action) {
		return new Button(label, action);
	}

	public static Button ghost(String label, Consumer<Button> action) {
		Button button = new Button(label, action);
		button.setVariant(Variant.GHOST);

		return button;
	}

	public void setVariant(Variant value) {
		this.variant = value;
		applyVariant();
	}

	/** Snaps the style to the variant's resting appearance, bypassing transitions. */
	private void applyVariant() {
		getStyle().getTextColor().snapTo(restingTextColor());

		// PRIMARY and SURFACE paint their own gradient/plate directly in renderContent, the same
		// way MatchaMenuButton does, so the generic background system stays off for them; GHOST
		// and DANGER still ride the ordinary animated background.
		boolean paintsOwnSurface = this.variant == Variant.PRIMARY || this.variant == Variant.SURFACE;

		getStyle().background(MatchaColor.TRANSPARENT);
		getStyle().transitionBackground(paintsOwnSurface ? Transition.NONE : Theme.HOVER);

		if (this.variant == Variant.DANGER) {
			getStyle().hoverBackground(Theme.DANGER.brighter(0.06f));
		} else if (this.variant == Variant.GHOST) {
			getStyle().hoverBackground(Theme.SURFACE_HOVER);
		} else {
			getStyle().hoverBackground(null);
		}

		if (this.variant == Variant.DANGER) {
			getStyle().background(Theme.DANGER);
		}

		getStyle().getBorderWidth().snapTo(0f);
		getStyle().getBorderColor().snapTo(MatchaColor.TRANSPARENT);
	}

	private MatchaColor restingTextColor() {
		switch (this.variant) {
			case PRIMARY:
				return Theme.TEXT_ON_ACCENT;
			default:
				return Theme.TEXT;
		}
	}

	@Override
	protected float[] measureContent(float availableWidth, float availableHeight) {
		MatchaFontRenderer renderer = this.font == null ? Fonts.medium : this.font;

		if (renderer == null) return new float[] {0f, 0f};

		return new float[] {renderer.getStringWidth(this.label), renderer.getFontHeight()};
	}

	/** Eases {@link #hover} toward the current hovered state using frame-to-frame delta time. */
	private void advanceHover() {
		long now = System.nanoTime();
		float delta = this.lastFrameNanos == 0L ? 0f : (now - this.lastFrameNanos) / 1_000_000_000f;

		this.lastFrameNanos = now;

		// A long pause (screen switch, lag spike) would otherwise jump the animation.
		if (delta > 0.1f) {
			delta = 0.1f;
		}

		float target = isHovered() && isEnabled() ? 1f : 0f;
		float step = delta / HOVER_SECONDS;

		if (this.hover < target) {
			this.hover = Math.min(target, this.hover + step);
		} else if (this.hover > target) {
			this.hover = Math.max(target, this.hover - step);
		}
	}

	@Override
	protected void renderContent(float mouseX, float mouseY, float partialTicks, float opacity) {
		if (this.variant == Variant.PRIMARY || this.variant == Variant.SURFACE) {
			advanceHover();
			drawMenuButtonSurface(opacity);
		}

		MatchaFontRenderer renderer = this.font == null ? Fonts.medium : this.font;

		if (renderer == null || this.label == null) return;

		MatchaColor textColor = getStyle().getTextColor().get();

		if (!isEnabled()) {
			textColor = textColor.scaleAlpha(0.5f);
		}

		renderer.drawCenteredBoth(this.label, getBounds().getCenterX(), getBounds().getCenterY(),
				textColor.scaleAlpha(opacity));
	}

	/**
	 * Paints the exact surface {@code MatchaMenuButton} draws: a brand gradient for PRIMARY, a
	 * dark plate that lightens on hover for SURFACE. Bypassing the generic background/border
	 * system here is what makes a {@code Button} in this tree indistinguishable from the main
	 * menu's own buttons.
	 */
	private void drawMenuButtonSurface(float opacity) {
		float alpha = isEnabled() ? opacity : opacity * 0.45f;
		float x = getBounds().getX();
		float y = getBounds().getY();
		float width = getBounds().getWidth();
		float height = getBounds().getHeight();
		float radius = Math.min(height / 2f, Theme.RADIUS_LARGE + 2f);

		if (this.variant == Variant.PRIMARY) {
			float boost = this.hover * 0.09f;

			Draw.roundedGradientRect(x, y, width, height, radius,
					Gradient.of(
							Theme.MATCHA_BRIGHT.brighter(boost).scaleAlpha(alpha),
							Theme.MATCHA.brighter(boost).scaleAlpha(alpha),
							100f));

			Draw.outlineRoundedRect(x, y, width, height, radius, 1f,
					MatchaColor.WHITE.scaleAlpha((0.18f + this.hover * 0.22f) * alpha));

			return;
		}

		MatchaColor base = SURFACE_RESTING.lerp(SURFACE_HOVERED, this.hover);

		Draw.roundedRect(x, y, width, height, radius, base.scaleAlpha(alpha));

		Draw.outlineRoundedRect(x, y, width, height, radius, 1f,
				Theme.BORDER.lerp(Theme.MATCHA_BRIGHT.scaleAlpha(0.5f), this.hover).scaleAlpha(alpha));
	}

	@Override
	protected boolean handleClick(float mouseX, float mouseY, int button) {
		if (button != 0 || !isEnabled()) return false;

		this.pressed = true;

		if (this.playClickSound) {
			Minecraft.getMinecraft().getSoundHandler().playSound(
					PositionedSoundRecord.create(new ResourceLocation("gui.button.press"), 1.0F));
		}

		if (this.action != null) {
			this.action.accept(this);
		}

		return true;
	}

	@Override
	public void mouseReleased(float mouseX, float mouseY, int button) {
		this.pressed = false;

		super.mouseReleased(mouseX, mouseY, button);
	}

	public Button onAction(Consumer<Button> newAction) {
		this.action = newAction;
		return this;
	}
}
