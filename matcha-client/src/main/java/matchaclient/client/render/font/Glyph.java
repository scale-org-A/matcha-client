package matchaclient.client.render.font;

import lombok.Getter;

/**
 * One rasterized character: where it lives in the atlas, and the metrics needed to place it.
 *
 * <p>Coordinates and metrics are in atlas pixels, which are {@link GlyphAtlas#SUPERSAMPLE}
 * times larger than the GUI units the text is finally drawn at.
 */
@Getter
public final class Glyph {
	/** Position of the glyph's bitmap within the atlas texture. */
	private final int atlasX;
	private final int atlasY;
	private final int width;
	private final int height;

	/**
	 * Offset from the pen position to the top-left of the bitmap. {@code bearingY} is measured
	 * down from the baseline's ascent line, so drawing at {@code penY + bearingY} aligns
	 * glyphs of differing heights on a common baseline.
	 */
	private final float bearingX;
	private final float bearingY;

	/** How far the pen advances after drawing, including the font's own side bearings. */
	private final float advance;

	public Glyph(int atlasX, int atlasY, int width, int height, float bearingX, float bearingY, float advance) {
		this.atlasX = atlasX;
		this.atlasY = atlasY;
		this.width = width;
		this.height = height;
		this.bearingX = bearingX;
		this.bearingY = bearingY;
		this.advance = advance;
	}
}
