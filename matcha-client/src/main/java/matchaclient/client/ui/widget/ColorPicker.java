package matchaclient.client.ui.widget;

import java.awt.Color;
import java.util.function.Consumer;

import matchaclient.client.render.Draw;
import matchaclient.client.render.Gradient;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.ui.Theme;
import matchaclient.client.ui.core.Element;
import lombok.Getter;
import lombok.Setter;
import org.lwjgl.input.Keyboard;

/**
 * A colour swatch that expands into a picker.
 *
 * <p>Collapsed it is a small preview; clicking opens a saturation/value square with hue and
 * alpha strips beneath. Kept in HSV internally so dragging the square does not lose hue when
 * the colour passes through black or white.
 */
public class ColorPicker extends Element {
	private static final float SWATCH_HEIGHT = 13f;
	private static final float SQUARE_HEIGHT = 42f;
	private static final float STRIP_HEIGHT = 7f;
	private static final float SPACING = 3.5f;

	private enum Target {
		NONE,
		SQUARE,
		HUE,
		ALPHA
	}

	@Getter private Color value;

	private float hue;
	private float saturation;
	private float brightness;
	private float alpha;

	@Getter private boolean expanded;

	private Target dragging = Target.NONE;

	private final Consumer<Color> changeListener;

	/** Notified when the picker opens or closes, so the screen can re-run layout. */
	@Setter private Runnable expansionListener;

	public ColorPicker(Color initial, Consumer<Color> changeListener) {
		this.value = initial == null ? Color.WHITE : initial;
		this.changeListener = changeListener;

		float[] hsb = Color.RGBtoHSB(this.value.getRed(), this.value.getGreen(), this.value.getBlue(), null);
		this.hue = hsb[0];
		this.saturation = hsb[1];
		this.brightness = hsb[2];
		this.alpha = this.value.getAlpha() / 255f;

		setFocusable(true);

		// Height is deliberately left as AUTO so it comes from measureContent(); a fixed pixel
		// height would win over the measured one, freezing the element at swatch height even
		// when expanded -- and since bounds gate hit testing, the picker would also be unable
		// to receive clicks below the swatch.
		getStyle().cornerRadius(Theme.RADIUS_SMALL);
	}

	/** Enter or Space opens and closes the picker; Escape closes it. */
	@Override
	protected boolean handleKey(char typedChar, int keyCode) {
		if (!isEnabled()) return false;

		boolean toggleKey = keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_SPACE;
		boolean closeKey = keyCode == Keyboard.KEY_ESCAPE && this.expanded;

		if (!toggleKey && !closeKey) return false;

		this.expanded = closeKey ? false : !this.expanded;

		if (this.expansionListener != null) {
			this.expansionListener.run();
		}

		return true;
	}

	@Override
	protected void onFocusChanged(boolean gained) {
		if (gained || !this.expanded) return;

		this.expanded = false;

		if (this.expansionListener != null) {
			this.expansionListener.run();
		}
	}

	private float expandedHeight() {
		return SWATCH_HEIGHT + SPACING + SQUARE_HEIGHT + SPACING + STRIP_HEIGHT + SPACING + STRIP_HEIGHT;
	}

	@Override
	protected float[] measureContent(float availableWidth, float availableHeight) {
		float width = availableWidth < 0f ? 82f : availableWidth;

		return new float[] {width, this.expanded ? expandedHeight() : SWATCH_HEIGHT};
	}

	private void commit() {
		Color updated = new Color(Color.HSBtoRGB(this.hue, this.saturation, this.brightness) & 0xFFFFFF
				| (Math.round(this.alpha * 255f) << 24), true);

		this.value = updated;

		if (this.changeListener != null) {
			this.changeListener.accept(updated);
		}
	}

	private MatchaColor currentColor() {
		return MatchaColor.of(this.value);
	}

	// --- Sub-rectangles ---------------------------------------------------------------

	private float squareTop() {
		return getBounds().getY() + SWATCH_HEIGHT + SPACING;
	}

	private float hueTop() {
		return squareTop() + SQUARE_HEIGHT + SPACING;
	}

	private float alphaTop() {
		return hueTop() + STRIP_HEIGHT + SPACING;
	}

	@Override
	protected void renderContent(float mouseX, float mouseY, float partialTicks, float opacity) {
		float x = getBounds().getX();
		float width = getBounds().getWidth();

		drawCheckerboard(x, getBounds().getY(), width, SWATCH_HEIGHT, opacity);
		Draw.roundedRect(x, getBounds().getY(), width, SWATCH_HEIGHT, Theme.RADIUS_SMALL,
				currentColor().scaleAlpha(opacity));
		Draw.outlineRoundedRect(x, getBounds().getY(), width, SWATCH_HEIGHT, Theme.RADIUS_SMALL, 1f,
				(isHovered() ? Theme.BORDER_STRONG : Theme.BORDER).scaleAlpha(opacity));

		if (!this.expanded) return;

		drawSaturationSquare(x, width, opacity);
		drawHueStrip(x, width, opacity);
		drawAlphaStrip(x, width, opacity);
	}

	/**
	 * The saturation/value square: a hue-to-white horizontal gradient with black faded in
	 * vertically on top.
	 */
	private void drawSaturationSquare(float x, float width, float opacity) {
		float top = squareTop();
		MatchaColor pure = MatchaColor.argb(0xFF000000 | Color.HSBtoRGB(this.hue, 1f, 1f));

		Draw.gradientRect(x, top, width, SQUARE_HEIGHT,
				Gradient.of(MatchaColor.WHITE, pure, 0f).scaleAlpha(opacity));

		Draw.gradientRect(x, top, width, SQUARE_HEIGHT,
				Gradient.of(MatchaColor.BLACK.withAlpha(0f), MatchaColor.BLACK, 90f).scaleAlpha(opacity));

		float markerX = x + width * this.saturation;
		float markerY = top + SQUARE_HEIGHT * (1f - this.brightness);

		Draw.circle(markerX, markerY, 2f, MatchaColor.WHITE.scaleAlpha(opacity));
		Draw.circle(markerX, markerY, 1.2f, currentColor().withAlpha(1f).scaleAlpha(opacity));
	}

	/** Hue strip, drawn as six segments so the full spectrum is covered by linear blends. */
	private void drawHueStrip(float x, float width, float opacity) {
		float top = hueTop();
		float segment = width / 6f;

		for (int i = 0; i < 6; i++) {
			MatchaColor from = MatchaColor.argb(0xFF000000 | Color.HSBtoRGB(i / 6f, 1f, 1f));
			MatchaColor to = MatchaColor.argb(0xFF000000 | Color.HSBtoRGB((i + 1) / 6f, 1f, 1f));

			Draw.gradientRect(x + segment * i, top, segment, STRIP_HEIGHT,
					Gradient.of(from, to, 0f).scaleAlpha(opacity));
		}

		float markerX = x + width * this.hue;

		Draw.rect(markerX - 1f, top - 1f, 2f, STRIP_HEIGHT + 2f, MatchaColor.WHITE.scaleAlpha(opacity));
	}

	private void drawAlphaStrip(float x, float width, float opacity) {
		float top = alphaTop();

		drawCheckerboard(x, top, width, STRIP_HEIGHT, opacity);

		MatchaColor opaque = currentColor().withAlpha(1f);

		Draw.gradientRect(x, top, width, STRIP_HEIGHT,
				Gradient.of(opaque.withAlpha(0f), opaque, 0f).scaleAlpha(opacity));

		float markerX = x + width * this.alpha;

		Draw.rect(markerX - 1f, top - 1f, 2f, STRIP_HEIGHT + 2f, MatchaColor.WHITE.scaleAlpha(opacity));
	}

	/** Grey checks behind translucent colours, so alpha is legible. */
	private void drawCheckerboard(float x, float y, float width, float height, float opacity) {
		float cell = 2.5f;
		MatchaColor light = MatchaColor.rgb(120, 120, 120).scaleAlpha(opacity);
		MatchaColor dark = MatchaColor.rgb(80, 80, 80).scaleAlpha(opacity);

		int columns = (int) Math.ceil(width / cell);
		int rows = (int) Math.ceil(height / cell);

		for (int row = 0; row < rows; row++) {
			for (int column = 0; column < columns; column++) {
				float cellWidth = Math.min(cell, width - column * cell);
				float cellHeight = Math.min(cell, height - row * cell);

				Draw.rect(x + column * cell, y + row * cell, cellWidth, cellHeight,
						(row + column) % 2 == 0 ? light : dark);
			}
		}
	}

	// --- Input ------------------------------------------------------------------------

	@Override
	protected boolean handleClick(float mouseX, float mouseY, int button) {
		if (button != 0 || !isEnabled()) return false;

		float x = getBounds().getX();
		float width = getBounds().getWidth();

		if (mouseY < getBounds().getY() + SWATCH_HEIGHT) {
			this.expanded = !this.expanded;

			// The measured height just changed, so everything below has to be laid out again.
			if (this.expansionListener != null) {
				this.expansionListener.run();
			}

			return true;
		}

		if (!this.expanded) return false;

		if (within(mouseY, squareTop(), SQUARE_HEIGHT)) {
			this.dragging = Target.SQUARE;
			updateSquare(mouseX, mouseY, x, width);

			return true;
		}

		if (within(mouseY, hueTop(), STRIP_HEIGHT)) {
			this.dragging = Target.HUE;
			updateHue(mouseX, x, width);

			return true;
		}

		if (within(mouseY, alphaTop(), STRIP_HEIGHT)) {
			this.dragging = Target.ALPHA;
			updateAlpha(mouseX, x, width);

			return true;
		}

		return false;
	}

	private boolean within(float value, float top, float height) {
		return value >= top && value < top + height;
	}

	@Override
	public void mouseDragged(float mouseX, float mouseY, int button) {
		float x = getBounds().getX();
		float width = getBounds().getWidth();

		switch (this.dragging) {
			case SQUARE:
				updateSquare(mouseX, mouseY, x, width);
				break;
			case HUE:
				updateHue(mouseX, x, width);
				break;
			case ALPHA:
				updateAlpha(mouseX, x, width);
				break;
			default:
				break;
		}

		super.mouseDragged(mouseX, mouseY, button);
	}

	@Override
	public void mouseReleased(float mouseX, float mouseY, int button) {
		this.dragging = Target.NONE;

		super.mouseReleased(mouseX, mouseY, button);
	}

	private void updateSquare(float mouseX, float mouseY, float x, float width) {
		this.saturation = clamp01((mouseX - x) / width);
		this.brightness = 1f - clamp01((mouseY - squareTop()) / SQUARE_HEIGHT);

		commit();
	}

	private void updateHue(float mouseX, float x, float width) {
		this.hue = clamp01((mouseX - x) / width);

		commit();
	}

	private void updateAlpha(float mouseX, float x, float width) {
		this.alpha = clamp01((mouseX - x) / width);

		commit();
	}

	private static float clamp01(float value) {
		if (value < 0f) return 0f;
		if (value > 1f) return 1f;

		return value;
	}
}
