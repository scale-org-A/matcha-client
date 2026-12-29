package matchaclient.client.ui.core;

import lombok.Getter;

/** Four-sided spacing, used for both margin and padding. Immutable. */
@Getter
public final class Insets {
	public static final Insets ZERO = new Insets(0f, 0f, 0f, 0f);

	private final float top;
	private final float right;
	private final float bottom;
	private final float left;

	public Insets(float top, float right, float bottom, float left) {
		this.top = top;
		this.right = right;
		this.bottom = bottom;
		this.left = left;
	}

	public static Insets all(float value) {
		return new Insets(value, value, value, value);
	}

	/** CSS-style two-value shorthand: vertical then horizontal. */
	public static Insets symmetric(float vertical, float horizontal) {
		return new Insets(vertical, horizontal, vertical, horizontal);
	}

	public static Insets of(float top, float right, float bottom, float left) {
		return new Insets(top, right, bottom, left);
	}

	public float getHorizontal() {
		return this.left + this.right;
	}

	public float getVertical() {
		return this.top + this.bottom;
	}

	public Insets lerp(Insets other, float progress) {
		return new Insets(
				this.top + (other.top - this.top) * progress,
				this.right + (other.right - this.right) * progress,
				this.bottom + (other.bottom - this.bottom) * progress,
				this.left + (other.left - this.left) * progress);
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) return true;
		if (!(o instanceof Insets)) return false;

		Insets other = (Insets) o;

		return Float.compare(this.top, other.top) == 0
				&& Float.compare(this.right, other.right) == 0
				&& Float.compare(this.bottom, other.bottom) == 0
				&& Float.compare(this.left, other.left) == 0;
	}

	@Override
	public int hashCode() {
		return Float.floatToIntBits(this.top) * 31 + Float.floatToIntBits(this.right) * 17
				+ Float.floatToIntBits(this.bottom) * 7 + Float.floatToIntBits(this.left);
	}
}
