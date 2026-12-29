package matchaclient.client.ui.widget;

import java.util.function.DoubleConsumer;

import matchaclient.client.render.font.Fonts;
import matchaclient.client.render.font.MatchaFontRenderer;
import matchaclient.client.render.Draw;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.ui.Theme;
import matchaclient.client.ui.anim.AnimatedValue;
import matchaclient.client.ui.anim.Interpolator;
import matchaclient.client.ui.core.Element;
import lombok.Getter;
import lombok.Setter;
import org.lwjgl.input.Keyboard;

/** A draggable numeric slider showing its current value. */
public class Slider extends Element {
	private static final float TRACK_HEIGHT = 2.5f;
	private static final float KNOB_RADIUS = 3.5f;
	private static final float LABEL_WIDTH = 34f;

	/** Tall enough to be a comfortable drag target. */
	private static final float HEIGHT = 14f;

	@Getter private double value;
	@Getter private final double min;
	@Getter private final double max;
	@Getter private final double step;

	@Getter @Setter private boolean integral;

	/** Appended to the displayed value, e.g. {@code "s"}. Empty for a bare number. */
	@Getter @Setter private String unit = "";

	private final DoubleConsumer changeListener;
	private final AnimatedValue<Float> knobScale;

	private boolean dragging;

	/** Set while the value is being typed rather than dragged; null otherwise. */
	private String typedValue;

	public Slider(double value, double min, double max, double step, DoubleConsumer changeListener) {
		this.min = min;
		this.max = Math.max(max, min + 1e-6d);
		this.step = step > 0d ? step : (this.max - min) / 100d;
		this.value = clamp(value);
		this.changeListener = changeListener;

		this.knobScale = new AnimatedValue<>(1f, Interpolator.FLOAT, Theme.HOVER);

		setFocusable(true);

		getStyle().height(HEIGHT);
	}

	private double clamp(double raw) {
		if (raw < this.min) return this.min;
		if (raw > this.max) return this.max;

		return raw;
	}

	/** Rounds to the nearest step, keeping values on clean increments while dragging. */
	private double quantize(double raw) {
		double steps = Math.round((raw - this.min) / this.step);
		double snapped = this.min + steps * this.step;

		// Floating point can push the last step a hair past the maximum.
		return clamp(this.integral ? Math.round(snapped) : snapped);
	}

	public void setValue(double newValue) {
		double quantized = quantize(newValue);

		if (Math.abs(quantized - this.value) < 1e-9d) return;

		this.value = quantized;

		if (this.changeListener != null) {
			this.changeListener.accept(quantized);
		}
	}

	private float progress() {
		return (float) ((this.value - this.min) / (this.max - this.min));
	}

	/** The track excludes the knob radius at each end so the knob stays inside the widget. */
	private float trackLeft() {
		return getBounds().getX() + KNOB_RADIUS;
	}

	private float trackWidth() {
		return Math.max(1f, getBounds().getWidth() - LABEL_WIDTH - KNOB_RADIUS * 2f);
	}

	@Override
	protected float[] measureContent(float availableWidth, float availableHeight) {
		return new float[] {Math.max(70f, availableWidth < 0f ? 70f : availableWidth), HEIGHT};
	}

	@Override
	protected void renderContent(float mouseX, float mouseY, float partialTicks, float opacity) {
		float centerY = getBounds().getCenterY();
		float left = trackLeft();
		float width = trackWidth();
		float filled = width * progress();

		this.knobScale.set(this.dragging ? 1.25f : isHovered() ? 1.12f : 1f);

		Draw.roundedRect(left, centerY - TRACK_HEIGHT / 2f, width, TRACK_HEIGHT,
				TRACK_HEIGHT / 2f, MatchaColor.rgba(255, 255, 255, 30).scaleAlpha(opacity));

		if (filled > 0f) {
			Draw.roundedRect(left, centerY - TRACK_HEIGHT / 2f, filled, TRACK_HEIGHT,
					TRACK_HEIGHT / 2f, Theme.MATCHA.scaleAlpha(opacity));
		}

		float knobX = left + filled;
		float radius = KNOB_RADIUS * this.knobScale.get();

		Draw.circle(knobX, centerY, radius, MatchaColor.WHITE.scaleAlpha(opacity));

		MatchaFontRenderer font = Fonts.small;

		if (font != null) {
			boolean typing = this.typedValue != null;
			String label = typing ? this.typedValue + "_" : format() + this.unit;

			font.drawString(label, left + width + KNOB_RADIUS + Theme.GAP_TIGHT,
					centerY - font.getFontHeight() / 2f,
					(typing ? Theme.MATCHA_BRIGHT : Theme.TEXT_MUTED).scaleAlpha(opacity));
		}
	}

	private String format() {
		if (this.integral) return String.valueOf(Math.round(this.value));

		// Two decimals is enough resolution for every setting that uses a slider.
		String text = String.format("%.2f", this.value);

		// Trim trailing zeros so "1.00" reads as "1".
		if (text.contains(".")) {
			text = text.replaceAll("0+$", "").replaceAll("\\.$", "");
		}

		return text;
	}

	/**
	 * Keyboard control: arrows nudge by one step, Page Up/Down by ten, Home/End jump to the
	 * ends, and typing a digit starts direct numeric entry for precise values.
	 */
	@Override
	protected boolean handleKey(char typedChar, int keyCode) {
		if (!isEnabled()) return false;

		if (this.typedValue != null) return handleTypedKey(typedChar, keyCode);

		switch (keyCode) {
			case Keyboard.KEY_LEFT:
			case Keyboard.KEY_DOWN:
				setValue(this.value - this.step);
				return true;

			case Keyboard.KEY_RIGHT:
			case Keyboard.KEY_UP:
				setValue(this.value + this.step);
				return true;

			case Keyboard.KEY_PRIOR:
				setValue(this.value + this.step * 10d);
				return true;

			case Keyboard.KEY_NEXT:
				setValue(this.value - this.step * 10d);
				return true;

			case Keyboard.KEY_HOME:
				setValue(this.min);
				return true;

			case Keyboard.KEY_END:
				setValue(this.max);
				return true;

			default:
				// Start typing when a digit or minus arrives.
				if (Character.isDigit(typedChar) || typedChar == '-') {
					this.typedValue = String.valueOf(typedChar);

					return true;
				}

				return false;
		}
	}

	/** Direct numeric entry, committed on Enter and abandoned on Escape. */
	private boolean handleTypedKey(char typedChar, int keyCode) {
		if (keyCode == Keyboard.KEY_RETURN) {
			commitTyped();

			return true;
		}

		if (keyCode == Keyboard.KEY_ESCAPE) {
			this.typedValue = null;

			return true;
		}

		if (keyCode == Keyboard.KEY_BACK) {
			this.typedValue = this.typedValue.isEmpty()
					? null
					: this.typedValue.substring(0, this.typedValue.length() - 1);

			return true;
		}

		if (Character.isDigit(typedChar) || typedChar == '.' || typedChar == '-') {
			this.typedValue += typedChar;

			return true;
		}

		return false;
	}

	private void commitTyped() {
		try {
			setValue(Double.parseDouble(this.typedValue));
		} catch (NumberFormatException e) {
			// Leave the value alone when the entry was not a number.
		}

		this.typedValue = null;
	}

	@Override
	protected void onFocusChanged(boolean gained) {
		if (!gained) {
			// Losing focus mid-entry commits what was typed, matching the text field.
			if (this.typedValue != null) {
				commitTyped();
			}

			this.dragging = false;
		}
	}

	@Override
	protected boolean handleClick(float mouseX, float mouseY, int button) {
		if (button != 0 || !isEnabled()) return false;

		// Clicking the value opens direct entry; clicking the track drags as usual.
		if (mouseX > trackLeft() + trackWidth() + KNOB_RADIUS) {
			this.typedValue = "";

			return true;
		}

		this.typedValue = null;
		this.dragging = true;
		updateFromMouse(mouseX);

		return true;
	}

	@Override
	public void mouseDragged(float mouseX, float mouseY, int button) {
		if (this.dragging) {
			updateFromMouse(mouseX);
		}

		super.mouseDragged(mouseX, mouseY, button);
	}

	@Override
	public void mouseReleased(float mouseX, float mouseY, int button) {
		this.dragging = false;

		super.mouseReleased(mouseX, mouseY, button);
	}

	private void updateFromMouse(float mouseX) {
		float fraction = (mouseX - trackLeft()) / trackWidth();

		setValue(this.min + (this.max - this.min) * Math.max(0f, Math.min(1f, fraction)));
	}

	@Override
	public boolean isAnimating() {
		return this.knobScale.isAnimating() || super.isAnimating();
	}
}
