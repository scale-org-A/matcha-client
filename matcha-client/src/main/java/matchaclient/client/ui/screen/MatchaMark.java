package matchaclient.client.ui.screen;

import matchaclient.client.render.Draw;
import matchaclient.client.render.Gradient;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.ui.Theme;
import net.minecraft.util.MathHelper;

/**
 * The client's mark: a matcha leaf in a rounded badge.
 *
 * <p>Drawn from primitives rather than shipped as a PNG. The shapes are simple enough to
 * describe in code, and doing so means the mark is resolution-independent -- it stays crisp at
 * any GUI scale, where a raster logo would soften or alias.
 *
 * <p>All geometry is expressed as fractions of the requested size, so a caller only picks how
 * large the mark should be.
 */
public final class MatchaMark {
	private MatchaMark() {
	}

	/**
	 * Draws the mark with its top-left corner at {@code x, y}.
	 *
	 * @param time free-running seconds, used for a slow idle shimmer; pass a constant to freeze
	 */
	public static void draw(float x, float y, float size, float time, float opacity) {
		drawBadge(x, y, size, opacity);

		float centerX = x + size / 2f;

		// The leaf sits slightly above centre; the stem below balances it visually.
		drawLeaf(centerX, y + size * 0.46f, size, time, opacity);
		drawStem(centerX, y + size * 0.62f, size, opacity);
		drawSheen(x, y, size, time, opacity);
	}

	/** The rounded container: a deep green plate with a soft brand-tinted rim. */
	private static void drawBadge(float x, float y, float size, float opacity) {
		float radius = size * 0.28f;

		Draw.roundedGradientRect(x, y, size, size, radius,
				Gradient.of(
						Theme.MATCHA_DEEP.brighter(0.06f).scaleAlpha(opacity),
						MatchaColor.hex("#0F1A0B").scaleAlpha(opacity),
						115f));

		Draw.outlineRoundedRect(x, y, size, size, radius, Math.max(1f, size * 0.012f),
				Theme.MATCHA_BRIGHT.scaleAlpha(0.35f * opacity));
	}

	/**
	 * The leaf, built as a stack of horizontal bands whose width follows a lens profile --
	 * two circular arcs meeting at a point top and bottom. Bands are the only way to get a
	 * filled curve out of the rect-and-arc primitives available.
	 */
	private static void drawLeaf(float centerX, float centerY, float size, float time,
								 float opacity) {
		float leafHeight = size * 0.52f;
		float leafWidth = size * 0.30f;

		// Enough bands that the silhouette reads as smooth at typical mark sizes.
		int bands = Math.max(24, (int) (leafHeight * 2f));
		float bandHeight = leafHeight / bands;

		// A gentle sway, so the mark feels alive without being distracting.
		float sway = MathHelper.sin(time * 0.8f) * size * 0.006f;

		Gradient leaf = Gradient.of(
				Theme.MATCHA_BRIGHT.scaleAlpha(opacity),
				Theme.MATCHA.scaleAlpha(opacity),
				110f);

		float top = centerY - leafHeight / 2f;

		for (int i = 0; i < bands; i++) {
			// Sample the middle of the band, so the profile is symmetric top to bottom.
			float t = (i + 0.5f) / bands;

			float halfWidth = lensProfile(t) * leafWidth / 2f;

			if (halfWidth <= 0f) continue;

			// Lean the upper half slightly further than the lower, giving the leaf a tilt.
			float lean = sway * (1f - t) * 4f;
			float bandY = top + i * bandHeight;

			MatchaColor color = leaf.sample(t);

			// Overlap each band by a hair; exact abutment leaves seams once alpha is involved.
			Draw.rect(centerX - halfWidth + lean, bandY,
					halfWidth * 2f, bandHeight + 0.5f, color);
		}

		drawMidrib(centerX, top, leafHeight, sway, size, opacity);
	}

	/**
	 * Half-width of the leaf at normalized height {@code t}, in {@code [0, 1]}.
	 *
	 * <p>{@code sin} gives a rounded body that tapers to nothing at both ends; raising it to a
	 * power below one widens the middle so the shape reads as a leaf rather than an ellipse.
	 */
	private static float lensProfile(float t) {
		float base = MathHelper.sin((float) (t * Math.PI));

		return (float) Math.pow(base, 0.72f);
	}

	/** The centre vein, a tapering line following the leaf's lean. */
	private static void drawMidrib(float centerX, float top, float leafHeight, float sway,
								   float size, float opacity) {
		int segments = 14;
		float thickness = Math.max(0.6f, size * 0.014f);

		MatchaColor vein = Theme.MATCHA_DEEP.scaleAlpha(0.55f * opacity);

		for (int i = 0; i < segments; i++) {
			float t0 = i / (float) segments;
			float t1 = (i + 1) / (float) segments;

			// Stop short of the tips so the vein does not poke past the silhouette.
			if (t1 > 0.92f) break;
			if (t0 < 0.08f) continue;

			float x0 = centerX + sway * (1f - t0) * 4f;
			float x1 = centerX + sway * (1f - t1) * 4f;

			Draw.line(x0, top + leafHeight * t0, x1, top + leafHeight * t1, thickness, vein);
		}
	}

	/** A short stem beneath the leaf. */
	private static void drawStem(float centerX, float topY, float size, float opacity) {
		float stemHeight = size * 0.14f;
		float thickness = Math.max(0.8f, size * 0.022f);

		Draw.line(centerX, topY, centerX, topY + stemHeight, thickness,
				Theme.MATCHA_DEEP.brighter(0.1f).scaleAlpha(0.8f * opacity));
	}

	/**
	 * A faint highlight sweeping across the badge, which keeps the flat fill from looking
	 * inert. Confined to the upper-left, the way a soft light source would fall.
	 */
	private static void drawSheen(float x, float y, float size, float time, float opacity) {
		float pulse = (MathHelper.sin(time * 0.5f) + 1f) / 2f;
		float alpha = (0.05f + pulse * 0.05f) * opacity;

		Draw.roundedGradientRect(x, y, size, size * 0.45f,
				size * 0.28f, size * 0.28f, 0f, 0f,
				Gradient.of(
						MatchaColor.WHITE.scaleAlpha(alpha),
						MatchaColor.TRANSPARENT,
						95f));
	}
}
