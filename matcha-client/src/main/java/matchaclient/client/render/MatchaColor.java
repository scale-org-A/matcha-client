package matchaclient.client.render;

import java.awt.Color;

import net.minecraft.client.renderer.GlStateManager;

/**
 * An immutable RGBA colour with float components in {@code [0, 1]}.
 *
 * <p>Mods declare their colour settings as {@link java.awt.Color} so the config layer can
 * read and write them without a wrapper type; this class is the render-side representation
 * and is created from an AWT colour with {@link #of(Color)}.
 */
public final class MatchaColor {
	public static final MatchaColor TRANSPARENT = new MatchaColor(0f, 0f, 0f, 0f);
	public static final MatchaColor WHITE = new MatchaColor(1f, 1f, 1f, 1f);
	public static final MatchaColor BLACK = new MatchaColor(0f, 0f, 0f, 1f);

	public final float red;
	public final float green;
	public final float blue;
	public final float alpha;

	public MatchaColor(float red, float green, float blue, float alpha) {
		this.red = clamp(red);
		this.green = clamp(green);
		this.blue = clamp(blue);
		this.alpha = clamp(alpha);
	}

	public MatchaColor(float red, float green, float blue) {
		this(red, green, blue, 1f);
	}

	public static MatchaColor of(Color color) {
		return new MatchaColor(color.getRed() / 255f, color.getGreen() / 255f, color.getBlue() / 255f, color.getAlpha() / 255f);
	}

	public static MatchaColor rgba(int red, int green, int blue, int alpha) {
		return new MatchaColor(red / 255f, green / 255f, blue / 255f, alpha / 255f);
	}

	public static MatchaColor rgb(int red, int green, int blue) {
		return rgba(red, green, blue, 255);
	}

	/**
	 * Parses {@code #RRGGBB} or {@code #RRGGBBAA}. The leading {@code #} is optional.
	 */
	public static MatchaColor hex(String hex) {
		String normalized = hex.startsWith("#") ? hex.substring(1) : hex;

		if (normalized.length() != 6 && normalized.length() != 8) {
			throw new IllegalArgumentException("expected #RRGGBB or #RRGGBBAA, got '" + hex + "'");
		}

		int red = Integer.parseInt(normalized.substring(0, 2), 16);
		int green = Integer.parseInt(normalized.substring(2, 4), 16);
		int blue = Integer.parseInt(normalized.substring(4, 6), 16);
		int alpha = normalized.length() == 8 ? Integer.parseInt(normalized.substring(6, 8), 16) : 255;

		return rgba(red, green, blue, alpha);
	}

	/**
	 * Unpacks a packed {@code 0xAARRGGBB} integer, the form Minecraft's own font renderer uses.
	 */
	public static MatchaColor argb(int argb) {
		return rgba(argb >> 16 & 0xFF, argb >> 8 & 0xFF, argb & 0xFF, argb >>> 24 & 0xFF);
	}

	public MatchaColor withAlpha(float newAlpha) {
		return new MatchaColor(this.red, this.green, this.blue, newAlpha);
	}

	/**
	 * Multiplies alpha, used to fade a whole subtree without disturbing its own transparency.
	 */
	public MatchaColor scaleAlpha(float factor) {
		return new MatchaColor(this.red, this.green, this.blue, this.alpha * factor);
	}

	public MatchaColor brighter(float amount) {
		return new MatchaColor(this.red + amount, this.green + amount, this.blue + amount, this.alpha);
	}

	public MatchaColor darker(float amount) {
		return brighter(-amount);
	}

	/**
	 * Linearly interpolates towards {@code other}; {@code progress} is clamped to {@code [0, 1]}.
	 *
	 * <p>RGB and alpha are blended in premultiplied space rather than independently. A plain
	 * per-channel lerp between, say, transparent black and an opaque white plate sweeps the RGB
	 * from black to white at the same time alpha ramps from 0 -- which is invisible at the very
	 * ends but reads as a visible dark-then-light flash through the middle of the transition,
	 * exactly where a hover fade or a background swap to/from {@link #TRANSPARENT} spends most of
	 * its time. Premultiplying weights each endpoint's colour contribution by its own alpha, so a
	 * fully transparent endpoint contributes no colour at all and only the opacity itself ramps.
	 */
	public MatchaColor lerp(MatchaColor other, float progress) {
		float t = clamp(progress);

		float alpha = this.alpha + (other.alpha - this.alpha) * t;

		if (alpha <= 0f) {
			return new MatchaColor(this.red, this.green, this.blue, 0f);
		}

		float fromWeight = this.alpha * (1f - t);
		float toWeight = other.alpha * t;

		float red = (this.red * fromWeight + other.red * toWeight) / alpha;
		float green = (this.green * fromWeight + other.green * toWeight) / alpha;
		float blue = (this.blue * fromWeight + other.blue * toWeight) / alpha;

		return new MatchaColor(red, green, blue, alpha);
	}

	public int toArgb() {
		return (Math.round(this.alpha * 255f) & 0xFF) << 24
				| (Math.round(this.red * 255f) & 0xFF) << 16
				| (Math.round(this.green * 255f) & 0xFF) << 8
				| (Math.round(this.blue * 255f) & 0xFF);
	}

	public Color toAwt() {
		return new Color(this.red, this.green, this.blue, this.alpha);
	}

	public void bind() {
		GlStateManager.color(this.red, this.green, this.blue, this.alpha);
	}

	private static float clamp(float value) {
		if (value < 0f) return 0f;
		if (value > 1f) return 1f;
		return value;
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) return true;
		if (!(o instanceof MatchaColor)) return false;

		MatchaColor other = (MatchaColor) o;

		return Float.compare(this.red, other.red) == 0
				&& Float.compare(this.green, other.green) == 0
				&& Float.compare(this.blue, other.blue) == 0
				&& Float.compare(this.alpha, other.alpha) == 0;
	}

	@Override
	public int hashCode() {
		return toArgb();
	}

	@Override
	public String toString() {
		return String.format("MatchaColor(%.3f, %.3f, %.3f, %.3f)", this.red, this.green, this.blue, this.alpha);
	}
}
