package matchaclient.client.ui.widget;

import matchaclient.client.render.font.Fonts;
import matchaclient.client.render.font.MatchaFontRenderer;
import matchaclient.client.render.Gradient;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.ui.core.Element;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * A single line of text.
 *
 * <p>The content can be a fixed string or a {@link Supplier}, which is what HUD readouts and
 * live values use so the element does not need rebuilding every frame.
 */
public class Text extends Element {
	public enum Alignment {
		LEFT,
		CENTER,
		RIGHT
	}

	@Getter @Setter private Supplier<String> textSupplier;
	@Getter @Setter private MatchaFontRenderer font;

	/**
	 * Re-evaluated every frame when set, for text whose colour depends on state that changes
	 * after the element was built -- a ping time arriving asynchronously, for instance.
	 */
	@Getter @Setter private Supplier<MatchaColor> colorSupplier;
	@Getter @Setter private Alignment alignment = Alignment.LEFT;
	@Getter @Setter private boolean shadow;

	/** Truncate with an ellipsis instead of overflowing when the box is too narrow. */
	@Getter @Setter private boolean truncate = true;

	/**
	 * Wrap onto further lines instead of truncating. Preferred for prose such as setting
	 * descriptions, where an ellipsis would cut the sentence before its point.
	 */
	@Getter @Setter private boolean wrap;

	/** Cap on wrapped lines; beyond this the last line truncates. */
	@Getter @Setter private int maxLines = 4;

	/** Extra space between wrapped lines. */
	@Getter @Setter private float lineSpacing = 1f;

	public Text(String content) {
		this(() -> content);
	}

	public Text(Supplier<String> supplier) {
		this.textSupplier = supplier;
		this.font = Fonts.regular;
	}

	public static Text of(String content) {
		return new Text(content);
	}

	public static Text of(String content, MatchaFontRenderer font) {
		Text text = new Text(content);
		text.font = font;

		return text;
	}

	public static Text live(Supplier<String> supplier, MatchaFontRenderer font) {
		Text text = new Text(supplier);
		text.font = font;

		return text;
	}

	public Text font(MatchaFontRenderer value) {
		this.font = value;
		return this;
	}

	public Text align(Alignment value) {
		this.alignment = value;
		return this;
	}

	public Text shadow(boolean value) {
		this.shadow = value;
		return this;
	}

	public Text color(MatchaColor value) {
		getStyle().textColor(value);
		return this;
	}

	public Text gradient(Gradient value) {
		getStyle().textGradient(value);
		return this;
	}

	public String getText() {
		if (this.textSupplier == null) return "";

		String value = this.textSupplier.get();

		return value == null ? "" : value;
	}

	private MatchaFontRenderer resolveFont() {
		// Fonts load after this element may have been constructed, so fall back lazily.
		if (this.font != null) return this.font;

		this.font = Fonts.regular;

		return this.font;
	}

	/**
	 * Splits the text to fit a width, breaking at spaces where possible.
	 *
	 * <p>Measuring and rendering both call this so they can never disagree about where the
	 * breaks fall, which would otherwise leave the element the wrong height for what it draws.
	 *
	 * <p>An explicit {@code \n} in the source -- which is exactly what a server MOTD's second
	 * line arrives as -- always starts a new line first, before that line is itself word-wrapped
	 * to the available width. Without this, a two-line MOTD word-wrapped as one continuous run
	 * loses its intended line break and reflows as whatever the width happens to fit.
	 */
	public List<String> wrapLines(MatchaFontRenderer renderer, float maxWidth) {
		List<String> lines = new ArrayList<>();
		String content = getText();

		if (content.isEmpty()) {
			lines.add(content);

			return lines;
		}

		for (String paragraph : content.split("\n", -1)) {
			if (lines.size() >= this.maxLines) break;

			wrapParagraph(renderer, maxWidth, paragraph, lines);
		}

		return lines;
	}

	/** Word-wraps one already-split-on-{@code \n} paragraph, appending its lines to {@code into}. */
	private void wrapParagraph(MatchaFontRenderer renderer, float maxWidth, String paragraph,
			List<String> into) {
		if (paragraph.isEmpty()) {
			if (into.size() < this.maxLines) {
				into.add(paragraph);
			}

			return;
		}

		if (maxWidth <= 0f) {
			if (into.size() < this.maxLines) {
				into.add(paragraph);
			}

			return;
		}

		StringBuilder line = new StringBuilder();
		String[] words = paragraph.split(" ");

		for (int i = 0; i < words.length; i++) {
			String word = words[i];
			String candidate = line.length() == 0 ? word : line + " " + word;

			if (renderer.getStringWidth(candidate) <= maxWidth || line.length() == 0) {
				line.setLength(0);
				line.append(candidate);

				continue;
			}

			into.add(line.toString());
			line.setLength(0);
			line.append(word);

			// Out of room: fold everything remaining -- in this paragraph and any later one --
			// into this final line and let it truncate, matching what happens when a single
			// long paragraph runs out of room.
			if (into.size() == this.maxLines - 1) {
				for (int j = i + 1; j < words.length; j++) {
					line.append(' ').append(words[j]);
				}

				break;
			}
		}

		if (line.length() > 0 && into.size() < this.maxLines) {
			into.add(line.toString());
		}
	}

	private float lineHeight(MatchaFontRenderer renderer) {
		return renderer.getFontHeight() + this.lineSpacing;
	}

	@Override
	protected float[] measureContent(float availableWidth, float availableHeight) {
		MatchaFontRenderer renderer = resolveFont();

		if (renderer == null) return new float[] {0f, 0f};

		if (this.wrap && availableWidth > 0f) {
			List<String> lines = wrapLines(renderer, availableWidth);
			float height = lines.size() * lineHeight(renderer) - this.lineSpacing;

			return new float[] {availableWidth, Math.max(renderer.getFontHeight(), height)};
		}

		return new float[] {renderer.getStringWidth(getText()), renderer.getFontHeight()};
	}

	@Override
	protected void renderContent(float mouseX, float mouseY, float partialTicks, float opacity) {
		MatchaFontRenderer renderer = resolveFont();

		if (renderer == null) return;

		if (this.colorSupplier != null) {
			getStyle().getTextColor().snapTo(this.colorSupplier.get());
		}

		String content = getText();

		if (content.isEmpty()) return;

		float boxWidth = getBounds().getWidth() - getStyle().currentPadding().getHorizontal();

		if (this.wrap && boxWidth > 0f) {
			renderWrapped(renderer, boxWidth, opacity);

			return;
		}

		if (this.truncate && boxWidth > 0f) {
			content = renderer.trimToWidth(content, boxWidth);
		}

		float textWidth = renderer.getStringWidth(content);
		float contentLeft = getBounds().getX() + getStyle().currentPadding().getLeft();
		float contentTop = getBounds().getY() + getStyle().currentPadding().getTop();

		float x;

		switch (this.alignment) {
			case CENTER:
				x = contentLeft + Math.max(0f, (boxWidth - textWidth) / 2f);
				break;
			case RIGHT:
				x = contentLeft + Math.max(0f, boxWidth - textWidth);
				break;
			default:
				x = contentLeft;
				break;
		}

		Gradient gradient = getStyle().getTextGradient();

		if (gradient != null) {
			renderer.drawGradientString(content, x, contentTop, gradient.scaleAlpha(opacity));
		} else {
			renderer.drawString(content, x, contentTop,
					getStyle().getTextColor().get().scaleAlpha(opacity), this.shadow);
		}
	}

	private void renderWrapped(MatchaFontRenderer renderer, float boxWidth, float opacity) {
		List<String> lines = wrapLines(renderer, boxWidth);

		float contentLeft = getBounds().getX() + getStyle().currentPadding().getLeft();
		float top = getBounds().getY() + getStyle().currentPadding().getTop();
		float step = lineHeight(renderer);

		Gradient gradient = getStyle().getTextGradient();
		MatchaColor color = getStyle().getTextColor().get().scaleAlpha(opacity);

		for (int index = 0; index < lines.size(); index++) {
			String line = lines.get(index);

			// The last line carries any overflow, so it is the only one that can need trimming.
			if (index == lines.size() - 1) {
				line = renderer.trimToWidth(line, boxWidth);
			}

			float lineWidth = renderer.getStringWidth(line);
			float x;

			switch (this.alignment) {
				case CENTER:
					x = contentLeft + Math.max(0f, (boxWidth - lineWidth) / 2f);
					break;
				case RIGHT:
					x = contentLeft + Math.max(0f, boxWidth - lineWidth);
					break;
				default:
					x = contentLeft;
					break;
			}

			float y = top + index * step;

			if (gradient != null) {
				renderer.drawGradientString(line, x, y, gradient.scaleAlpha(opacity));
			} else {
				renderer.drawString(line, x, y, color, this.shadow);
			}
		}
	}
}
