package matchaclient.client.ui;

import matchaclient.client.render.Gradient;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.ui.anim.Easing;
import matchaclient.client.ui.anim.Transition;

/**
 * Shared colours, spacing and motion for the client's interfaces.
 *
 * <p>Kept in one place so screens stay consistent and a palette change is a single edit.
 */
public final class Theme {
	private Theme() {
	}

	// --- Brand ------------------------------------------------------------------------

	/** The matcha greens the client is named for. */
	public static final MatchaColor MATCHA = MatchaColor.hex("#7CB342");
	public static final MatchaColor MATCHA_BRIGHT = MatchaColor.hex("#9CCC65");
	public static final MatchaColor MATCHA_DEEP = MatchaColor.hex("#33691E");

	public static final Gradient BRAND_GRADIENT = Gradient.of(MATCHA_BRIGHT, MATCHA_DEEP, 90f);
	public static final Gradient ACCENT_GRADIENT = Gradient.of(MATCHA_BRIGHT, MATCHA, 0f);

	// --- Surfaces ---------------------------------------------------------------------

	public static final MatchaColor BACKDROP = MatchaColor.rgba(8, 10, 8, 190);

	/**
	 * The wash painted over the world behind an in-game screen. Lighter than {@link #BACKDROP},
	 * which is meant to sit over the panorama -- the world needs only to be pushed back far
	 * enough for the panels to read, not hidden.
	 */
	public static final MatchaColor SCRIM_WORLD = MatchaColor.rgba(0, 0, 0, 100);

	public static final MatchaColor SURFACE = MatchaColor.hex("#1B1E1BF2");
	public static final MatchaColor SURFACE_RAISED = MatchaColor.hex("#252925FA");
	public static final MatchaColor SURFACE_HOVER = MatchaColor.hex("#2F342FFA");
	public static final MatchaColor SURFACE_ACTIVE = MatchaColor.hex("#3A403AFA");

	public static final MatchaColor BORDER = MatchaColor.rgba(255, 255, 255, 22);
	public static final MatchaColor BORDER_STRONG = MatchaColor.rgba(255, 255, 255, 42);

	// --- Text -------------------------------------------------------------------------

	public static final MatchaColor TEXT = MatchaColor.hex("#F2F4F2");
	public static final MatchaColor TEXT_MUTED = MatchaColor.rgba(242, 244, 242, 150);

	/**
	 * The dimmest text still readable on {@link #SURFACE}.
	 *
	 * <p>Alpha is 130 rather than a fainter value because that is where the contrast ratio
	 * reaches 4.90:1, clearing the 4.5:1 WCAG AA threshold for body text; the previous 95
	 * measured 3.25:1 and failed it.
	 */
	public static final MatchaColor TEXT_FAINT = MatchaColor.rgba(242, 244, 242, 130);
	public static final MatchaColor TEXT_ON_ACCENT = MatchaColor.hex("#12210A");

	public static final MatchaColor DANGER = MatchaColor.hex("#E0574A");

	// --- Metrics ----------------------------------------------------------------------

	public static final float RADIUS_SMALL = 2f;
	public static final float RADIUS = 4f;
	public static final float RADIUS_LARGE = 7f;

	public static final float GAP_TIGHT = 2f;
	public static final float GAP = 4f;
	public static final float GAP_LOOSE = 9f;

	public static final float PADDING = 7f;

	// --- Motion -----------------------------------------------------------------------

	/** Hover and press feedback: fast enough to feel instant, slow enough to read. */
	public static final Transition HOVER = Transition.of(110L, Easing.QUAD_OUT);

	/** Panels and rows appearing or resizing. */
	public static final Transition PANEL = Transition.of(260L, Easing.CUBIC_OUT);

	/** Toggles and other controls with a satisfying settle. */
	public static final Transition CONTROL = Transition.of(240L, Easing.BACK_OUT);

	public static final Transition FADE = Transition.of(180L, Easing.QUAD_OUT);
}
