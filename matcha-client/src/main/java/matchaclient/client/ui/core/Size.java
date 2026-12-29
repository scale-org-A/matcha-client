package matchaclient.client.ui.core;

import lombok.Getter;

/**
 * A resolvable length along one axis, mirroring the CSS sizing keywords the layout engine
 * understands.
 */
@Getter
public final class Size {
	public enum Mode {
		/** A fixed length in GUI units. */
		PIXELS,
		/** A fraction of the parent's content box along the same axis. */
		PERCENT,
		/** Large enough to contain the element's own content. */
		AUTO,
		/** Fill the free space left in a flex container after fixed children are placed. */
		GROW
	}

	public static final Size AUTO = new Size(Mode.AUTO, 0f);
	public static final Size GROW = new Size(Mode.GROW, 1f);
	public static final Size FULL = new Size(Mode.PERCENT, 1f);

	private final Mode mode;
	private final float value;

	private Size(Mode mode, float value) {
		this.mode = mode;
		this.value = value;
	}

	public static Size pixels(float pixels) {
		return new Size(Mode.PIXELS, pixels);
	}

	/** {@code fraction} is 0..1, so {@code percent(0.5f)} is half the parent. */
	public static Size percent(float fraction) {
		return new Size(Mode.PERCENT, fraction);
	}

	/** A weighted grow factor, letting siblings split free space unevenly. */
	public static Size grow(float weight) {
		return new Size(Mode.GROW, weight);
	}

	public boolean isDefinite() {
		return this.mode == Mode.PIXELS || this.mode == Mode.PERCENT;
	}

	/**
	 * Resolves against a parent length. {@code AUTO} and {@code GROW} have no answer without
	 * layout context, so they resolve to the supplied fallback.
	 */
	public float resolve(float parentLength, float fallback) {
		switch (this.mode) {
			case PIXELS:
				return this.value;
			case PERCENT:
				return parentLength * this.value;
			default:
				return fallback;
		}
	}
}
