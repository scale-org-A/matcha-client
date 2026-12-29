package matchaclient.client.ui.widget;

import java.util.function.Consumer;

import matchaclient.client.render.Draw;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.ui.Theme;
import matchaclient.client.ui.anim.AnimatedValue;
import matchaclient.client.ui.anim.Interpolator;
import matchaclient.client.ui.core.Element;
import lombok.Getter;
import org.lwjgl.input.Keyboard;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.util.ResourceLocation;

/** An on/off switch whose knob slides and whose track cross-fades between states. */
public class Toggle extends Element {
	private static final float WIDTH = 20f;
	private static final float HEIGHT = 11f;
	private static final float KNOB_INSET = 1.5f;

	@Getter private boolean value;

	private final AnimatedValue<Float> knobProgress;
	private final AnimatedValue<MatchaColor> trackColor;

	/** Eases 0 to 1 with hover, driving the track brightening and the knob growing. */
	private final AnimatedValue<Float> hoverLift =
			new AnimatedValue<>(0f, Interpolator.FLOAT, Theme.HOVER);

	private Consumer<Boolean> changeListener;

	public Toggle(boolean initialValue, Consumer<Boolean> changeListener) {
		this.value = initialValue;
		this.changeListener = changeListener;

		setFocusable(true);

		this.knobProgress = new AnimatedValue<>(initialValue ? 1f : 0f, Interpolator.FLOAT, Theme.CONTROL);
		this.trackColor = new AnimatedValue<>(trackColorFor(initialValue), Interpolator.COLOR, Theme.HOVER);

		getStyle().size(WIDTH, HEIGHT);
	}

	private MatchaColor trackColorFor(boolean on) {
		return on ? Theme.MATCHA : MatchaColor.rgba(255, 255, 255, 38);
	}

	/** Changes the value and notifies the listener, as though the user had clicked. */
	public void setValue(boolean newValue) {
		if (this.value == newValue) return;

		this.value = newValue;
		this.knobProgress.set(newValue ? 1f : 0f);
		this.trackColor.set(trackColorFor(newValue));

		if (this.changeListener != null) {
			this.changeListener.accept(newValue);
		}
	}

	/** Updates the displayed value without firing the listener, for external state syncs. */
	public void setValueSilently(boolean newValue) {
		this.value = newValue;
		this.knobProgress.set(newValue ? 1f : 0f);
		this.trackColor.set(trackColorFor(newValue));
	}

	public void setChangeListener(Consumer<Boolean> listener) {
		this.changeListener = listener;
	}

	@Override
	protected float[] measureContent(float availableWidth, float availableHeight) {
		return new float[] {WIDTH, HEIGHT};
	}

	@Override
	protected void renderContent(float mouseX, float mouseY, float partialTicks, float opacity) {
		float x = getBounds().getX();
		float y = getBounds().getY();
		float width = getBounds().getWidth();
		float height = getBounds().getHeight();

		float alpha = isEnabled() ? opacity : opacity * 0.45f;

		// Eased rather than applied outright, so the track brightens into hover instead of
		// flicking between two shades as the pointer crosses the edge.
		this.hoverLift.set(isHovered() && isEnabled() ? 1f : 0f);

		MatchaColor track = this.trackColor.get().brighter(0.08f * this.hoverLift.get());

		Draw.roundedRect(x, y, width, height, height / 2f, track.scaleAlpha(alpha));

		float restingDiameter = height - KNOB_INSET * 2f;
		float knobDiameter = restingDiameter * (1f + 0.06f * this.hoverLift.get());

		// Travel is measured at the resting size so the knob's endpoints do not shift as it
		// grows; the extra size is taken up around its centre instead.
		float travel = width - restingDiameter - KNOB_INSET * 2f;
		// Clamped because the back-out easing overshoots past 1 before settling.
		float progress = Math.max(0f, Math.min(1f, this.knobProgress.get()));
		float knobCenterX = x + KNOB_INSET + restingDiameter / 2f + travel * progress;

		Draw.circle(knobCenterX, y + height / 2f, knobDiameter / 2f,
				MatchaColor.WHITE.scaleAlpha(alpha));

		drawStateGlyph(x, y, width, height, alpha);
	}

	/**
	 * A tick when on and a dash when off, drawn on the track away from the knob.
	 *
	 * <p>State is otherwise conveyed only by the green-versus-grey track, which is exactly the
	 * distinction red/green colour blindness makes hardest; the shape carries the same meaning
	 * independently of hue.
	 */
	private void drawStateGlyph(float x, float y, float width, float height, float alpha) {
		MatchaColor glyph = MatchaColor.rgba(255, 255, 255, 200).scaleAlpha(alpha * (isEnabled() ? 1f : 0.6f));

		float centerY = y + height / 2f;
		// Sits in the empty half of the track, so the knob never covers it.
		float centerX = this.value ? x + height / 2f : x + width - height / 2f;

		if (this.value) {
			// A tick: a short down-stroke into a longer up-stroke.
			Draw.rect(centerX - 1.6f, centerY, 1f, 1f, glyph);
			Draw.rect(centerX - 0.8f, centerY + 0.8f, 1f, 1f, glyph);
			Draw.rect(centerX, centerY, 1f, 1f, glyph);
			Draw.rect(centerX + 0.8f, centerY - 1.2f, 1f, 1f, glyph);
			Draw.rect(centerX + 1.6f, centerY - 2f, 1f, 1f, glyph);
		} else {
			Draw.rect(centerX - 1.6f, centerY - 0.5f, 3.2f, 1f, glyph);
		}
	}

	@Override
	protected boolean handleClick(float mouseX, float mouseY, int button) {
		if (button != 0 || !isEnabled()) return false;

		press();

		return true;
	}

	@Override
	protected boolean handleKey(char typedChar, int keyCode) {
		if (!isEnabled()) return false;

		if (keyCode != Keyboard.KEY_SPACE && keyCode != Keyboard.KEY_RETURN) return false;

		press();

		return true;
	}

	private void press() {
		Minecraft.getMinecraft().getSoundHandler().playSound(
				PositionedSoundRecord.create(new ResourceLocation("gui.button.press"), 1.0F));

		setValue(!this.value);
	}

	@Override
	public boolean isAnimating() {
		return this.knobProgress.isAnimating() || this.trackColor.isAnimating()
				|| this.hoverLift.isAnimating() || super.isAnimating();
	}
}
