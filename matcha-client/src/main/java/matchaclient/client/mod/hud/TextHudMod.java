package matchaclient.client.mod.hud;

import java.awt.Color;

import matchaclient.client.mod.config.Setting;
import matchaclient.client.render.font.Fonts;
import matchaclient.client.render.font.MatchaFontRenderer;
import matchaclient.client.render.Draw;
import matchaclient.client.render.MatchaColor;

/**
 * A HUD element showing a single line of text on a rounded background.
 *
 * <p>Most readouts (FPS, ping, coordinates) are exactly this, so subclasses only supply
 * {@link #getText()}; the padding, colours and corner radius are shared settings.
 */
public abstract class TextHudMod extends HudMod {
	@Setting(id = "text_color", name = "Text Color", order = 10)
	public Color textColor = Color.WHITE;

	@Setting(id = "background_color", name = "Background Color", order = 11)
	public Color backgroundColor = new Color(0, 0, 0, 128);

	@Setting(id = "padding_x", name = "Horizontal Padding", min = 0d, max = 20d, order = 12)
	public float paddingX = 5f;

	@Setting(id = "padding_y", name = "Vertical Padding", min = 0d, max = 20d, order = 13)
	public float paddingY = 3f;

	@Setting(id = "corner_radius", name = "Corner Radius", min = 0d, max = 16d, order = 14)
	public float cornerRadius = 4f;

	@Setting(id = "text_shadow", name = "Text Shadow", order = 15)
	public boolean textShadow = false;

	protected TextHudMod(String id, String name, String description, double defaultX, double defaultY) {
		super(id, name, description, defaultX, defaultY);
	}

	/** The line to display. Returning null or empty skips rendering for this frame. */
	protected abstract String getText();

	/** Text shown while positioning, when the real value may be unavailable. */
	protected String getEditorText() {
		String text = getText();

		return text == null || text.isEmpty() ? getName() : text;
	}

	protected MatchaFontRenderer getFont() {
		return Fonts.medium;
	}

	@Override
	public void render() {
		draw(getText());
	}

	/**
	 * Sizes the element from the text it is about to show, so a value changing width -- an FPS
	 * counter going from "9" to "120" -- does not shift an anchored element for a frame.
	 */
	@Override
	protected void measure() {
		sizeFor(getText());
	}

	/** Renders sample content so the element can be found and dragged in the editor. */
	public void renderEditorPreview() {
		draw(getEditorText());
	}

	/** The editor previews sample text, so it must be measured against that instead. */
	@Override
	public void measureEditorPreviewNow() {
		sizeFor(getEditorText());
		syncExtent();
	}

	/**
	 * Computes the extent for a given line without drawing it. Shared by {@link #measure()} and
	 * {@link #draw}, so the predicted and drawn sizes cannot drift apart.
	 */
	private void sizeFor(String text) {
		if (text == null || text.isEmpty()) {
			this.width = 0f;
			this.height = 0f;

			return;
		}

		MatchaFontRenderer font = getFont();

		if (font == null) return;

		this.width = font.getStringWidth(text) + this.paddingX * 2f;
		this.height = font.getFontHeight() + this.paddingY * 2f;
	}

	private void draw(String text) {
		sizeFor(text);

		if (text == null || text.isEmpty()) return;

		MatchaFontRenderer font = getFont();

		if (font == null) return;

		MatchaColor background = MatchaColor.of(this.backgroundColor);

		if (background.alpha > 0f) {
			Draw.roundedRect(0f, 0f, this.width, this.height, this.cornerRadius, background);
		}

		font.drawString(text, this.paddingX, this.paddingY, MatchaColor.of(this.textColor), this.textShadow);
	}
}
