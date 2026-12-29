package matchaclient.client.render.font;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

import lombok.Getter;
import org.lwjgl.opengl.GL11;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;

/**
 * A texture atlas of rasterized glyphs for one font style.
 *
 * <p>Glyphs are rendered at {@link #SUPERSAMPLE} times the requested point size and drawn
 * back down, which keeps text sharp at any GUI scale. Characters outside the initial ASCII
 * range are rasterized on demand and the atlas is re-uploaded, so unusual characters in chat
 * or server names still render.
 */
public final class GlyphAtlas {
	/** Oversampling factor. Text is rasterized this much larger, then drawn at 1/N scale. */
	public static final int SUPERSAMPLE = 2;

	private static final int PADDING = 2;
	private static final char FIRST_ASCII = 32;
	private static final char LAST_ASCII = 126;

	private final Font font;
	private final Map<Character, Glyph> glyphs = new HashMap<>();

	private BufferedImage image;
	private DynamicTexture texture;
	private Graphics2D graphics;

	@Getter private int atlasSize;
	@Getter private float ascent;
	@Getter private float descent;
	@Getter private float lineHeight;

	/** Pen position for the next glyph packed into the atlas, in atlas pixels. */
	private int penX = PADDING;
	private int penY = PADDING;
	private int rowHeight;

	/** Set when a glyph is added after upload, so the texture is refreshed before the next draw. */
	private boolean dirty;

	public GlyphAtlas(Font baseFont, float pointSize) {
		this.font = baseFont.deriveFont(pointSize * SUPERSAMPLE);

		initializeImage(512);
		rasterizeAsciiRange();
		upload();
	}

	private void initializeImage(int size) {
		this.atlasSize = size;
		this.image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		this.graphics = this.image.createGraphics();

		this.graphics.setFont(this.font);
		this.graphics.setColor(new Color(255, 255, 255, 0));
		this.graphics.fillRect(0, 0, size, size);
		// White glyphs let the shader tint them to any colour by modulating vertex colour.
		this.graphics.setColor(Color.WHITE);
		this.graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		this.graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		this.graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

		// Neither STROKE_PURE nor FRACTIONALMETRICS is set here, deliberately. Both defeat
		// grid-fitting: they let stems land on fractional pixels, so a vertical stroke
		// rasterizes as two half-covered columns instead of one solid one, which reads as soft
		// even before any GL sampling. The default hinted rasterization snaps stems to the
		// pixel grid and is markedly crisper at UI sizes.

		FontMetrics metrics = this.graphics.getFontMetrics();
		this.ascent = metrics.getAscent();
		this.descent = metrics.getDescent();
		this.lineHeight = metrics.getAscent() + metrics.getDescent();
	}

	private void rasterizeAsciiRange() {
		for (char c = FIRST_ASCII; c <= LAST_ASCII; c++) {
			rasterize(c);
		}
	}

	/**
	 * Returns the glyph for a character, rasterizing it if this is the first time it is seen.
	 * Returns {@code null} only if the font cannot display the character at all.
	 */
	public Glyph getGlyph(char c) {
		Glyph existing = this.glyphs.get(c);
		if (existing != null) return existing;

		if (!this.font.canDisplay(c)) return null;

		Glyph created = rasterize(c);

		if (created != null) {
			this.dirty = true;
		}

		return created;
	}

	private Glyph rasterize(char c) {
		FontMetrics metrics = this.graphics.getFontMetrics();
		String text = String.valueOf(c);

		// getStringBounds includes the side bearings, which is what the pen advance needs;
		// the visual bitmap can be narrower, so it is measured separately below.
		Rectangle2D bounds = metrics.getStringBounds(text, this.graphics);

		// Whole atlas pixels. Now that glyphs are hinted onto the pixel grid, a fractional
		// advance would accumulate a sub-texel drift along the string and undo that snapping;
		// this also makes getStringWidth agree exactly with where the glyphs land.
		float advance = Math.round(bounds.getWidth());

		int glyphWidth = (int) Math.ceil(bounds.getWidth()) + PADDING * 2;
		int glyphHeight = (int) Math.ceil(this.lineHeight) + PADDING * 2;

		if (this.penX + glyphWidth >= this.atlasSize) {
			this.penX = PADDING;
			this.penY += this.rowHeight + PADDING;
			this.rowHeight = 0;
		}

		if (this.penY + glyphHeight >= this.atlasSize) {
			// Out of room: grow and re-pack everything, since positions all shift.
			if (!grow()) return null;

			return rasterize(c);
		}

		this.graphics.drawString(text, this.penX + PADDING, this.penY + PADDING + this.ascent);

		Glyph glyph = new Glyph(this.penX, this.penY, glyphWidth, glyphHeight, PADDING, PADDING, advance);
		this.glyphs.put(c, glyph);

		this.penX += glyphWidth + PADDING;
		this.rowHeight = Math.max(this.rowHeight, glyphHeight);

		return glyph;
	}

	/**
	 * Doubles the atlas and re-rasterizes every known glyph. Fails (returning false) past a
	 * sane ceiling rather than trying to allocate an unbounded texture.
	 */
	private boolean grow() {
		int newSize = this.atlasSize * 2;
		if (newSize > 4096) return false;

		Character[] known = this.glyphs.keySet().toArray(new Character[0]);

		this.graphics.dispose();
		this.glyphs.clear();
		this.penX = PADDING;
		this.penY = PADDING;
		this.rowHeight = 0;

		initializeImage(newSize);

		for (Character c : known) {
			rasterize(c);
		}

		this.dirty = true;

		return true;
	}

	private void upload() {
		if (this.texture != null) {
			this.texture.deleteGlTexture();
		}

		this.texture = new DynamicTexture(this.image);
		this.dirty = false;
	}

	public void bind() {
		if (this.dirty || this.texture == null) {
			upload();
		}

		// Bind through raw GL and then tell the manager, so its cache cannot skip this as a
		// redundant bind after some other code changed the real binding behind its back.
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.texture.getGlTextureId());
		GlStateManager.bindTexture(this.texture.getGlTextureId());

		// DynamicTexture leaves the sampler at GL_NEAREST. The atlas is rasterized at
		// SUPERSAMPLE times the display size and drawn back down, so point sampling throws
		// away exactly the extra detail that makes the text smooth -- hence the jagged edges.
		// Linear filtering resolves the supersampled coverage into proper antialiasing.
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);

		// Clamp so a glyph at the atlas edge cannot bleed in from the opposite side.
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_CLAMP);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_CLAMP);
	}

	/** Advance width of a character in atlas pixels, or 0 if the font cannot display it. */
	public float getAdvance(char c) {
		Glyph glyph = getGlyph(c);

		return glyph == null ? 0f : glyph.getAdvance();
	}
}
