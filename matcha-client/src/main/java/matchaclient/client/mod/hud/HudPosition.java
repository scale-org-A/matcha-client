package matchaclient.client.mod.hud;

import matchaclient.client.mod.config.Setting;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;

/**
 * Where a HUD element sits on screen.
 *
 * <p>Stored as a fraction of the screen rather than absolute pixels, so an element keeps its
 * place when the window is resized or the GUI scale changes. These are ordinary settings, so
 * they persist through the same config file as the rest of the mod.
 *
 * <p>The stored fraction locates the element's {@linkplain Anchor anchored} edge, not
 * unconditionally its top-left corner. A HUD element's size changes as its content does -- an
 * FPS counter reading "9" is far narrower than one reading "120" -- and with the left edge
 * always pinned, all that growth pushed rightward. Anything placed against the right side of
 * the screen therefore crept off it, and anything centred drifted sideways as its text
 * changed. Anchoring to whichever edge the element was actually placed against makes it grow
 * away from that edge instead, so it stays where the user put it.
 */
public final class HudPosition {
	/**
	 * Which part of the element the stored position refers to, per axis.
	 *
	 * <p>Chosen automatically from where the element sits on screen, so a user dragging things
	 * around never has to think about it.
	 */
	public enum Anchor {
		/** Position locates the left or top edge; the element grows right or down. */
		START,

		/** Position locates the centre; the element grows evenly in both directions. */
		CENTER,

		/** Position locates the right or bottom edge; the element grows left or up. */
		END
	}

	/**
	 * Fraction of the screen past which an element is treated as belonging to the far edge, and
	 * within which of the midpoint it is treated as centred.
	 */
	private static final double END_THRESHOLD = 0.66d;
	private static final double CENTER_TOLERANCE = 0.08d;
	@Setting(id = "hud_x", name = "Horizontal Position", description = "Fraction across the screen",
			min = 0d, max = 1d, order = 900)
	private double xFraction;

	@Setting(id = "hud_y", name = "Vertical Position", description = "Fraction down the screen",
			min = 0d, max = 1d, order = 901)
	private double yFraction;

	@Setting(id = "hud_scale", name = "Scale", min = 0.25d, max = 4d, order = 902)
	private double scale = 1d;

	/**
	 * Which edge each axis is measured from. Persisted so a placement survives a restart. Like
	 * the rest of this group it never reaches the settings menu -- {@code HudPosition} is a
	 * {@code @SettingGroup(visible = false)} -- which suits an anchor that is inferred from
	 * dragging rather than set by hand.
	 */
	@Setting(id = "hud_anchor_x", name = "Horizontal Anchor", order = 903)
	private Anchor anchorX = Anchor.START;

	@Setting(id = "hud_anchor_y", name = "Vertical Anchor", order = 904)
	private Anchor anchorY = Anchor.START;

	/**
	 * The element's extent, pushed in by the owning mod once it knows what it drew.
	 *
	 * <p>Needed because resolving an anchored edge back to a top-left corner requires the size,
	 * and {@link #getX()} has no access to the mod that owns it.
	 */
	private float width;
	private float height;

	public HudPosition() {
	}

	public HudPosition(double xFraction, double yFraction) {
		this.xFraction = xFraction;
		this.yFraction = yFraction;

		// A default placed on the far side of the screen is meant to sit against that edge.
		this.anchorX = inferAnchor(xFraction);
		this.anchorY = inferAnchor(yFraction);
	}

	/**
	 * Picks the anchor for a position, treating the far third as edge-anchored and a band around
	 * the midpoint as centred.
	 */
	private static Anchor inferAnchor(double fraction) {
		if (Math.abs(fraction - 0.5d) <= CENTER_TOLERANCE) return Anchor.CENTER;
		if (fraction >= END_THRESHOLD) return Anchor.END;

		return Anchor.START;
	}

	/**
	 * Records the element's measured size, so anchored positions can be resolved. Called by the
	 * owning {@link HudMod} whenever its reported extent changes.
	 */
	void setExtent(float width, float height) {
		this.width = width;
		this.height = height;
	}

	public static int screenWidth() {
		return new ScaledResolution(Minecraft.getMinecraft()).getScaledWidth();
	}

	public static int screenHeight() {
		return new ScaledResolution(Minecraft.getMinecraft()).getScaledHeight();
	}

	/**
	 * The left edge on screen, resolved from whichever edge this axis is anchored to.
	 *
	 * <p>Callers still get a plain top-left corner, so rendering and hit testing need not know
	 * anchoring exists.
	 */
	public float getX() {
		return resolve(this.xFraction, this.anchorX, screenWidth(), scaled(this.width));
	}

	public float getY() {
		return resolve(this.yFraction, this.anchorY, screenHeight(), scaled(this.height));
	}

	/**
	 * Converts a stored anchored fraction into a leading-edge pixel position.
	 *
	 * <p>The anchor point itself stays put as {@code extent} changes; only how much of the
	 * element hangs off it differs, which is what keeps a right-anchored element against the
	 * right edge as its content grows.
	 */
	private static float resolve(double fraction, Anchor anchor, int screenLength, float extent) {
		float anchorPoint = (float) (fraction * screenLength);

		switch (anchor) {
			case END:
				return anchorPoint - extent;
			case CENTER:
				return anchorPoint - extent / 2f;
			case START:
			default:
				return anchorPoint;
		}
	}

	private float scaled(float value) {
		return value * getScale();
	}

	public float getScale() {
		return (float) this.scale;
	}

	public Anchor getAnchorX() {
		return this.anchorX;
	}

	public Anchor getAnchorY() {
		return this.anchorY;
	}

	/**
	 * Places the element's left edge at {@code x} while anchoring to the given edge.
	 *
	 * <p>Used by the editor when a drag snapped a specific one of the element's own lines to a
	 * guide. That is a clearer statement of intent than {@link #setX(float)} can infer from the
	 * final position -- snapping an element's right edge to a gridline means it should stay
	 * attached to that line, wherever on screen it happens to be.
	 */
	public void setX(float x, Anchor anchor) {
		int screen = screenWidth();

		if (screen <= 0) {
			this.xFraction = 0d;
			return;
		}

		this.anchorX = anchor;
		this.xFraction = clamp01(anchorFraction(x, anchor, screen, scaled(this.width)));
	}

	public void setY(float y, Anchor anchor) {
		int screen = screenHeight();

		if (screen <= 0) {
			this.yFraction = 0d;
			return;
		}

		this.anchorY = anchor;
		this.yFraction = clamp01(anchorFraction(y, anchor, screen, scaled(this.height)));
	}

	/**
	 * Places the element's left edge at {@code x}, re-deriving which edge to anchor to from
	 * where it ended up.
	 *
	 * <p>Re-inferring on every write is what makes dragging pick the anchor up implicitly: drop
	 * something against the right edge and it becomes right-anchored, so it stays there.
	 */
	public void setX(float x) {
		int screen = screenWidth();

		if (screen <= 0) {
			this.xFraction = 0d;
			return;
		}

		float extent = scaled(this.width);

		// Inferred from the element's centre rather than its left edge: a wide element sitting
		// against the right edge still has a left edge well short of the threshold.
		this.anchorX = inferAnchor(clamp01((x + extent / 2f) / screen));
		this.xFraction = clamp01(anchorFraction(x, this.anchorX, screen, extent));
	}

	public void setY(float y) {
		int screen = screenHeight();

		if (screen <= 0) {
			this.yFraction = 0d;
			return;
		}

		float extent = scaled(this.height);

		this.anchorY = inferAnchor(clamp01((y + extent / 2f) / screen));
		this.yFraction = clamp01(anchorFraction(y, this.anchorY, screen, extent));
	}

	/** The inverse of {@link #resolve}: the fraction to store for a given leading edge. */
	private static double anchorFraction(float leadingEdge, Anchor anchor, int screenLength,
										 float extent) {
		double anchorPoint;

		switch (anchor) {
			case END:
				anchorPoint = leadingEdge + extent;
				break;
			case CENTER:
				anchorPoint = leadingEdge + extent / 2f;
				break;
			case START:
			default:
				anchorPoint = leadingEdge;
				break;
		}

		return anchorPoint / screenLength;
	}

	public void setScale(float value) {
		this.scale = Math.max(0.25d, Math.min(4d, value));
	}

	public void addScale(float delta) {
		setScale(getScale() + delta);
	}

	private static double clamp01(double value) {
		if (value < 0d) return 0d;
		if (value > 1d) return 1d;

		return value;
	}
}
