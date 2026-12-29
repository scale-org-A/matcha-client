package matchaclient.client.ui.core;

import lombok.Getter;

/** An axis-aligned rectangle in GUI space. Layout writes these; rendering and hit-testing read them. */
@Getter
public final class Rect {
	public static final Rect EMPTY = new Rect(0f, 0f, 0f, 0f);

	private final float x;
	private final float y;
	private final float width;
	private final float height;

	public Rect(float x, float y, float width, float height) {
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height;
	}

	public float getRight() {
		return this.x + this.width;
	}

	public float getBottom() {
		return this.y + this.height;
	}

	public float getCenterX() {
		return this.x + this.width / 2f;
	}

	public float getCenterY() {
		return this.y + this.height / 2f;
	}

	public boolean contains(float pointX, float pointY) {
		return pointX >= this.x && pointX < getRight() && pointY >= this.y && pointY < getBottom();
	}

	/** Shrinks by the given insets, clamping at zero so over-large padding cannot invert the box. */
	public Rect deflate(Insets insets) {
		return new Rect(
				this.x + insets.getLeft(),
				this.y + insets.getTop(),
				Math.max(0f, this.width - insets.getHorizontal()),
				Math.max(0f, this.height - insets.getVertical()));
	}

	public Rect translate(float deltaX, float deltaY) {
		return new Rect(this.x + deltaX, this.y + deltaY, this.width, this.height);
	}

	public Rect withSize(float newWidth, float newHeight) {
		return new Rect(this.x, this.y, newWidth, newHeight);
	}

	public Rect withPosition(float newX, float newY) {
		return new Rect(newX, newY, this.width, this.height);
	}
}
