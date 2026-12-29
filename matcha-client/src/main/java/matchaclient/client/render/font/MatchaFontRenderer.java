package matchaclient.client.render.font;

import java.awt.Font;

import matchaclient.client.render.Gradient;
import matchaclient.client.render.MatchaColor;
import org.lwjgl.opengl.GL11;

import net.minecraft.client.renderer.GlStateManager;

/**
 * Draws text from TrueType glyph atlases.
 *
 * <p>Four atlases back the four styles Minecraft's formatting codes can select. All metrics
 * are kept in atlas pixels internally and divided by {@link GlyphAtlas#SUPERSAMPLE} when
 * handed back to callers, so the public API speaks GUI units.
 *
 * <p>Glyph positions are snapped to whole atlas texels before drawing. The atlas is rasterized
 * at {@code SUPERSAMPLE} times the display size and sampled with {@code GL_LINEAR}, so a
 * fractional texel offset would blend every output pixel from two texels and blur the run;
 * snapping keeps the texel-to-pixel mapping 1:1. The cost is up to
 * {@code 0.5 / SUPERSAMPLE} of a GUI unit of positional error, which is invisible next to the
 * sharpness it buys.
 */
public final class MatchaFontRenderer {
	/** Index into this string is the colour code's palette index, matching vanilla. */
	private static final String FORMAT_CODES = "0123456789abcdefklmnor";

	private static final char FORMAT_PREFIX = '§';

	private final GlyphAtlas regular;
	private final GlyphAtlas bold;
	private final GlyphAtlas italic;
	private final GlyphAtlas boldItalic;

	private final int[] palette = new int[32];

	public MatchaFontRenderer(Font font, float size) {
		this.regular = new GlyphAtlas(font.deriveFont(Font.PLAIN), size);
		this.bold = new GlyphAtlas(font.deriveFont(Font.BOLD), size);
		this.italic = new GlyphAtlas(font.deriveFont(Font.ITALIC), size);
		this.boldItalic = new GlyphAtlas(font.deriveFont(Font.BOLD | Font.ITALIC), size);

		buildPalette();
	}

	/** Reproduces vanilla's 16 chat colours plus their darker shadow variants. */
	private void buildPalette() {
		for (int i = 0; i < 32; i++) {
			int base = (i >> 3 & 1) * 85;
			int red = (i >> 2 & 1) * 170 + base;
			int green = (i >> 1 & 1) * 170 + base;
			int blue = (i & 1) * 170 + base;

			if (i == 6) {
				// Gold is special-cased brighter in vanilla.
				red += 85;
			}

			if (i >= 16) {
				red /= 4;
				green /= 4;
				blue /= 4;
			}

			this.palette[i] = (red & 255) << 16 | (green & 255) << 8 | (blue & 255);
		}
	}

	public float getFontHeight() {
		return this.regular.getLineHeight() / GlyphAtlas.SUPERSAMPLE;
	}

	public float getAscent() {
		return this.regular.getAscent() / GlyphAtlas.SUPERSAMPLE;
	}

	/** Width of {@code text} in GUI units, ignoring formatting codes. */
	public float getStringWidth(String text) {
		if (text == null || text.isEmpty()) return 0f;

		float width = 0f;
		boolean styleBold = false;
		boolean styleItalic = false;

		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);

			if (c == FORMAT_PREFIX && i + 1 < text.length()) {
				int code = FORMAT_CODES.indexOf(Character.toLowerCase(text.charAt(i + 1)));

				if (code >= 0) {
					if (code == 17) {
						styleBold = true;
					} else if (code == 20) {
						styleItalic = true;
					} else if (code < 16 || code == 21) {
						styleBold = false;
						styleItalic = false;
					}

					i++;
					continue;
				}
			}

			width += atlasFor(styleBold, styleItalic).getAdvance(c);
		}

		return width / GlyphAtlas.SUPERSAMPLE;
	}

	public float drawString(String text, float x, float y, MatchaColor color) {
		return drawString(text, x, y, color, false);
	}

	public float drawString(String text, float x, float y, MatchaColor color, boolean shadow) {
		if (text == null || text.isEmpty()) return x;

		if (shadow) {
			// Vanilla's shadow is the text darkened to a quarter, offset by one GUI pixel.
			MatchaColor shadowColor = new MatchaColor(color.red * 0.25f, color.green * 0.25f, color.blue * 0.25f, color.alpha);
			render(text, x + 1f, y + 1f, shadowColor, null);
		}

		return render(text, x, y, color, null);
	}

	/**
	 * Draws text whose colour sweeps across the run. The gradient is sampled per glyph using
	 * the glyph's horizontal midpoint, so the sweep is even regardless of glyph widths.
	 */
	public float drawGradientString(String text, float x, float y, Gradient gradient) {
		if (text == null || text.isEmpty()) return x;

		return render(text, x, y, MatchaColor.WHITE, gradient);
	}

	public float drawCentered(String text, float centerX, float y, MatchaColor color) {
		return drawString(text, centerX - getStringWidth(text) / 2f, y, color);
	}

	public float drawCentered(String text, float centerX, float y, MatchaColor color, boolean shadow) {
		return drawString(text, centerX - getStringWidth(text) / 2f, y, color, shadow);
	}

	/**
	 * Draws text centred on both axes about a point, which is what HUD elements and buttons
	 * almost always want.
	 */
	public float drawCenteredBoth(String text, float centerX, float centerY, MatchaColor color) {
		return drawString(text, centerX - getStringWidth(text) / 2f, centerY - getFontHeight() / 2f, color);
	}

	private float render(String text, float x, float y, MatchaColor baseColor, Gradient gradient) {
		float totalWidth = gradient == null ? 0f : getStringWidth(text) * GlyphAtlas.SUPERSAMPLE;

		GlStateManager.pushMatrix();

		// Translate in *atlas* space rather than GUI space, so the glyph quads land on whole
		// texels. Translating by a GUI-space x and scaling afterwards leaves the run at a
		// fractional texel offset whenever x is fractional -- which centred text produces
		// constantly -- and under GL_LINEAR a half-texel offset blends every output pixel from
		// two texels, blurring the whole string. Rounding the pre-scaled offset keeps the
		// mapping 1:1 and the glyphs crisp.
		float offsetX = Math.round(x * GlyphAtlas.SUPERSAMPLE);
		float offsetY = Math.round(y * GlyphAtlas.SUPERSAMPLE);

		GlStateManager.scale(1f / GlyphAtlas.SUPERSAMPLE, 1f / GlyphAtlas.SUPERSAMPLE, 1f);
		GlStateManager.translate(offsetX, offsetY, 0f);

		// Go through GlStateManager, the same way the rest of the game's 2D rendering does.
		// Bypassing it with raw GL and glPushAttrib desynced its cached view of the bound
		// texture, which is what made glyphs sample Minecraft's item atlas.
		GlStateManager.enableBlend();
		GlStateManager.enableTexture2D();
		GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);

		boolean styleBold = false;
		boolean styleItalic = false;
		boolean styleUnderline = false;
		boolean styleStrike = false;
		MatchaColor current = baseColor;

		float penX = 0f;

		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);

			if (c == FORMAT_PREFIX && i + 1 < text.length()) {
				int code = FORMAT_CODES.indexOf(Character.toLowerCase(text.charAt(i + 1)));

				if (code >= 0) {
					if (code < 16) {
						current = MatchaColor.argb(0xFF000000 | this.palette[code]).withAlpha(baseColor.alpha);
						styleBold = false;
						styleItalic = false;
						styleUnderline = false;
						styleStrike = false;
					} else if (code == 17) {
						styleBold = true;
					} else if (code == 18) {
						styleStrike = true;
					} else if (code == 19) {
						styleUnderline = true;
					} else if (code == 20) {
						styleItalic = true;
					} else if (code == 21) {
						current = baseColor;
						styleBold = false;
						styleItalic = false;
						styleUnderline = false;
						styleStrike = false;
					}

					i++;
					continue;
				}
			}

			GlyphAtlas atlas = atlasFor(styleBold, styleItalic);
			Glyph glyph = atlas.getGlyph(c);

			if (glyph == null) {
				continue;
			}

			MatchaColor drawColor = current;

			if (gradient != null && totalWidth > 0f) {
				float midpoint = (penX + glyph.getAdvance() / 2f) / totalWidth;
				drawColor = gradient.sample(midpoint).withAlpha(baseColor.alpha);
			}

			atlas.bind();

			// Snap each glyph's origin to a texel for the same reason the run's origin is
			// snapped; a fractional advance would otherwise re-introduce the blur part-way
			// through the string even though the run started aligned.
			drawGlyph(atlas, glyph, Math.round(penX), drawColor);

			float advance = glyph.getAdvance();

			// Snapped to match the glyphs, so a bar under a run of text stays flush with it.
			if (styleStrike) {
				decoration(Math.round(penX), Math.round(atlas.getAscent() * 0.55f), advance,
						drawColor);
			}

			if (styleUnderline) {
				decoration(Math.round(penX),
						Math.round(atlas.getAscent() + atlas.getDescent() * 0.4f), advance,
						drawColor);
			}

			penX += advance;
		}

		GlStateManager.popMatrix();
		GlStateManager.disableBlend();
		GlStateManager.color(1f, 1f, 1f, 1f);

		return x + penX / GlyphAtlas.SUPERSAMPLE;
	}

	private void drawGlyph(GlyphAtlas atlas, Glyph glyph, float penX, MatchaColor color) {
		float size = atlas.getAtlasSize();

		// Sample from where the ink actually starts, not from the cell corner. The rasterizer
		// insets each glyph by its bearing inside the cell, so sampling the corner would drag
		// that transparent margin into the quad and shift the visible glyph down and right.
		float inkX = glyph.getAtlasX() + glyph.getBearingX();
		float inkY = glyph.getAtlasY() + glyph.getBearingY();

		// The ink region is the cell minus the padding on both sides.
		float inkWidth = glyph.getWidth() - glyph.getBearingX() * 2f;
		float inkHeight = glyph.getHeight() - glyph.getBearingY() * 2f;

		float u0 = inkX / size;
		float v0 = inkY / size;
		float u1 = (inkX + inkWidth) / size;
		float v1 = (inkY + inkHeight) / size;

		float left = penX;
		float top = 0f;
		float right = left + inkWidth;
		float bottom = top + inkHeight;

		GL11.glColor4f(color.red, color.green, color.blue, color.alpha);
		GL11.glBegin(GL11.GL_QUADS);
		GL11.glTexCoord2f(u0, v0);
		GL11.glVertex2f(left, top);
		GL11.glTexCoord2f(u0, v1);
		GL11.glVertex2f(left, bottom);
		GL11.glTexCoord2f(u1, v1);
		GL11.glVertex2f(right, bottom);
		GL11.glTexCoord2f(u1, v0);
		GL11.glVertex2f(right, top);
		GL11.glEnd();
	}

	/** Draws a strikethrough or underline bar in atlas-pixel space. */
	private void decoration(float penX, float offsetY, float width, MatchaColor color) {
		GlStateManager.disableTexture2D();
		GL11.glColor4f(color.red, color.green, color.blue, color.alpha);
		GL11.glBegin(GL11.GL_QUADS);
		GL11.glVertex2f(penX, offsetY);
		GL11.glVertex2f(penX, offsetY + GlyphAtlas.SUPERSAMPLE);
		GL11.glVertex2f(penX + width, offsetY + GlyphAtlas.SUPERSAMPLE);
		GL11.glVertex2f(penX + width, offsetY);
		GL11.glEnd();
		GlStateManager.enableTexture2D();
	}

	/**
	 * Truncates {@code text} so it fits within {@code maxWidth} GUI units, appending an
	 * ellipsis when anything was removed.
	 */
	public String trimToWidth(String text, float maxWidth) {
		if (text == null || getStringWidth(text) <= maxWidth) return text;

		String ellipsis = "...";
		float ellipsisWidth = getStringWidth(ellipsis);
		StringBuilder result = new StringBuilder();
		float width = 0f;

		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			float charWidth = this.regular.getAdvance(c) / GlyphAtlas.SUPERSAMPLE;

			if (width + charWidth + ellipsisWidth > maxWidth) break;

			result.append(c);
			width += charWidth;
		}

		return result.append(ellipsis).toString();
	}

	private GlyphAtlas atlasFor(boolean isBold, boolean isItalic) {
		if (isBold && isItalic) return this.boldItalic;
		if (isBold) return this.bold;
		if (isItalic) return this.italic;

		return this.regular;
	}
}
