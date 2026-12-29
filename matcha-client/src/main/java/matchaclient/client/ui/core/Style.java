package matchaclient.client.ui.core;

import matchaclient.client.render.Gradient;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.ui.anim.AnimatedValue;
import matchaclient.client.ui.anim.Interpolator;
import matchaclient.client.ui.anim.Transition;
import lombok.Getter;
import lombok.Setter;

/**
 * The visual and box-model properties of an {@link Element}.
 *
 * <p>Animatable properties are backed by {@link AnimatedValue}, so assigning a new value
 * eases towards it whenever a transition has been declared for that property. Setters return
 * {@code this} so styles read as a chain at construction sites.
 *
 * <p>Sizing and layout properties are deliberately <em>not</em> animated by the value system:
 * they feed the layout pass, which runs before animation is sampled. Animating a size is done
 * by animating an explicit pixel {@link Size} through {@link #animatedWidth}.
 */
public final class Style {
	public enum Position {
		/** Placed by the parent's layout algorithm. */
		RELATIVE,
		/** Placed at explicit offsets against the parent's content box, outside normal flow. */
		ABSOLUTE
	}

	public enum Overflow {
		VISIBLE,
		/** Clip children to this element's bounds. */
		HIDDEN
	}

	// --- Box model -------------------------------------------------------------------

	@Getter @Setter private Size width = Size.AUTO;
	@Getter @Setter private Size height = Size.AUTO;
	@Getter @Setter private Size minWidth;
	@Getter @Setter private Size minHeight;
	@Getter @Setter private Size maxWidth;
	@Getter @Setter private Size maxHeight;

	@Getter private final AnimatedValue<Insets> margin =
			new AnimatedValue<>(Insets.ZERO, Interpolator.INSETS);
	@Getter private final AnimatedValue<Insets> padding =
			new AnimatedValue<>(Insets.ZERO, Interpolator.INSETS);

	// --- Positioning -----------------------------------------------------------------

	@Getter @Setter private Position position = Position.RELATIVE;

	/** Absolute offsets. A null side is unconstrained on that edge. */
	@Getter @Setter private Float left;
	@Getter @Setter private Float top;
	@Getter @Setter private Float right;
	@Getter @Setter private Float bottom;

	/** Higher values paint later, within the same parent. */
	@Getter @Setter private int zIndex;

	// --- Painting --------------------------------------------------------------------

	@Getter private final AnimatedValue<MatchaColor> backgroundColor =
			new AnimatedValue<>(MatchaColor.TRANSPARENT, Interpolator.COLOR);
	@Getter @Setter private Gradient backgroundGradient;

	/**
	 * Backgrounds for the hovered and pressed states, or null to stay at the resting colour.
	 *
	 * <p>Applied by {@link Element} as the pointer moves, so a widget gets an eased hover
	 * without reimplementing the state tracking. The resting colour is remembered separately
	 * because the animated value itself is mid-transition whenever hover changes.
	 */
	@Getter @Setter private MatchaColor hoverBackground;
	@Getter @Setter private MatchaColor pressedBackground;

	/** Border colour while hovered, or null to keep the resting one. */
	@Getter @Setter private MatchaColor hoverBorderColor;

	/** The colours to return to; captured whenever a resting value is set. */
	@Getter private MatchaColor restingBackground = MatchaColor.TRANSPARENT;
	@Getter private MatchaColor restingBorderColor = MatchaColor.TRANSPARENT;

	@Getter private final AnimatedValue<MatchaColor> textColor =
			new AnimatedValue<>(MatchaColor.WHITE, Interpolator.COLOR);
	@Getter @Setter private Gradient textGradient;

	@Getter private final AnimatedValue<Float> cornerRadius =
			new AnimatedValue<>(0f, Interpolator.FLOAT);

	/**
	 * Per-corner radii when set, otherwise null and {@link #cornerRadius} applies to all four.
	 * Not animated: these exist to match a parent's fixed shape.
	 */
	@Getter private float[] cornerRadii;
	@Getter private final AnimatedValue<Float> opacity =
			new AnimatedValue<>(1f, Interpolator.FLOAT);

	@Getter private final AnimatedValue<MatchaColor> borderColor =
			new AnimatedValue<>(MatchaColor.TRANSPARENT, Interpolator.COLOR);
	@Getter private final AnimatedValue<Float> borderWidth =
			new AnimatedValue<>(0f, Interpolator.FLOAT);

	@Getter @Setter private Overflow overflow = Overflow.VISIBLE;

	/** When false the element is skipped by both layout and rendering. */
	@Getter @Setter private boolean visible = true;

	// --- Animated sizing -------------------------------------------------------------

	/**
	 * Optional animated pixel sizes. When set, these override {@link #width}/{@link #height}
	 * during layout, which is how a settings row animates its height open and closed.
	 */
	@Getter private AnimatedValue<Float> animatedWidth;
	@Getter private AnimatedValue<Float> animatedHeight;

	// --- Fluent setters --------------------------------------------------------------

	public Style width(Size value) {
		this.width = value;
		return this;
	}

	public Style width(float pixels) {
		return width(Size.pixels(pixels));
	}

	public Style height(Size value) {
		this.height = value;
		return this;
	}

	public Style height(float pixels) {
		return height(Size.pixels(pixels));
	}

	public Style size(float widthPixels, float heightPixels) {
		return width(widthPixels).height(heightPixels);
	}

	public Style minWidth(float pixels) {
		this.minWidth = Size.pixels(pixels);
		return this;
	}

	public Style minHeight(float pixels) {
		this.minHeight = Size.pixels(pixels);
		return this;
	}

	public Style maxWidth(float pixels) {
		this.maxWidth = Size.pixels(pixels);
		return this;
	}

	public Style maxHeight(float pixels) {
		this.maxHeight = Size.pixels(pixels);
		return this;
	}

	public Style margin(Insets value) {
		this.margin.set(value);
		return this;
	}

	public Style margin(float allSides) {
		return margin(Insets.all(allSides));
	}

	public Style padding(Insets value) {
		this.padding.set(value);
		return this;
	}

	public Style padding(float allSides) {
		return padding(Insets.all(allSides));
	}

	public Style padding(float vertical, float horizontal) {
		return padding(Insets.symmetric(vertical, horizontal));
	}

	public Style position(Position value) {
		this.position = value;
		return this;
	}

	/** Places the element absolutely at the given offsets from the parent's content box. */
	public Style absolute(Float leftOffset, Float topOffset, Float rightOffset, Float bottomOffset) {
		this.position = Position.ABSOLUTE;
		this.left = leftOffset;
		this.top = topOffset;
		this.right = rightOffset;
		this.bottom = bottomOffset;

		return this;
	}

	public Style at(float leftOffset, float topOffset) {
		return absolute(leftOffset, topOffset, null, null);
	}

	public Style zIndex(int value) {
		this.zIndex = value;
		return this;
	}

	public Style background(MatchaColor color) {
		this.restingBackground = color;
		this.backgroundColor.set(color);

		return this;
	}

	/** Background while the pointer is over the element, eased in and out. */
	public Style hoverBackground(MatchaColor color) {
		this.hoverBackground = color;
		return this;
	}

	/** Background while the element is held down. */
	public Style pressedBackground(MatchaColor color) {
		this.pressedBackground = color;
		return this;
	}

	/** Border colour while the pointer is over the element. */
	public Style hoverBorder(MatchaColor color) {
		this.hoverBorderColor = color;
		return this;
	}

	public Style background(Gradient gradient) {
		this.backgroundGradient = gradient;
		return this;
	}

	public Style textColor(MatchaColor color) {
		this.textColor.set(color);
		return this;
	}

	public Style textGradient(Gradient gradient) {
		this.textGradient = gradient;
		return this;
	}

	public Style cornerRadius(float radius) {
		this.cornerRadius.set(radius);
		this.cornerRadii = null;

		return this;
	}

	/**
	 * Rounds each corner independently, in the order top-left, top-right, bottom-right,
	 * bottom-left.
	 *
	 * <p>Needed whenever a child fills a rounded parent: clipping is rectangular, so the
	 * child has to round the corners it shares and leave its interior ones square.
	 */
	public Style cornerRadii(float topLeft, float topRight, float bottomRight, float bottomLeft) {
		this.cornerRadii = new float[] {topLeft, topRight, bottomRight, bottomLeft};
		this.cornerRadius.snapTo(Math.max(Math.max(topLeft, topRight), Math.max(bottomRight, bottomLeft)));

		return this;
	}

	public Style opacity(float value) {
		this.opacity.set(value);
		return this;
	}

	public Style border(float thickness, MatchaColor color) {
		this.restingBorderColor = color;
		this.borderWidth.set(thickness);
		this.borderColor.set(color);

		return this;
	}

	public Style overflow(Overflow value) {
		this.overflow = value;
		return this;
	}

	public Style visible(boolean value) {
		this.visible = value;
		return this;
	}

	/**
	 * Switches width to an animated pixel value, seeded at the current setting.
	 */
	public Style animateWidth(float initialPixels, Transition transition) {
		this.animatedWidth = new AnimatedValue<>(initialPixels, Interpolator.FLOAT, transition);
		return this;
	}

	public Style animateHeight(float initialPixels, Transition transition) {
		this.animatedHeight = new AnimatedValue<>(initialPixels, Interpolator.FLOAT, transition);
		return this;
	}

	// --- Transition declaration ------------------------------------------------------

	/** Applies one transition to every animatable property at once. */
	public Style transition(Transition transition) {
		this.margin.setTransition(transition);
		this.padding.setTransition(transition);
		this.backgroundColor.setTransition(transition);
		this.textColor.setTransition(transition);
		this.cornerRadius.setTransition(transition);
		this.opacity.setTransition(transition);
		this.borderColor.setTransition(transition);
		this.borderWidth.setTransition(transition);

		return this;
	}

	public Style transitionBackground(Transition transition) {
		this.backgroundColor.setTransition(transition);
		return this;
	}

	public Style transitionTextColor(Transition transition) {
		this.textColor.setTransition(transition);
		return this;
	}

	public Style transitionOpacity(Transition transition) {
		this.opacity.setTransition(transition);
		return this;
	}

	// --- Resolved reads --------------------------------------------------------------

	public Insets currentMargin() {
		return this.margin.get();
	}

	public Insets currentPadding() {
		return this.padding.get();
	}

	public float currentOpacity() {
		return this.opacity.get();
	}

	public float currentCornerRadius() {
		return this.cornerRadius.get();
	}

	/** True while any animated property is still settling, so the screen knows to redraw. */
	public boolean isAnimating() {
		return this.margin.isAnimating()
				|| this.padding.isAnimating()
				|| this.backgroundColor.isAnimating()
				|| this.textColor.isAnimating()
				|| this.cornerRadius.isAnimating()
				|| this.opacity.isAnimating()
				|| this.borderColor.isAnimating()
				|| this.borderWidth.isAnimating()
				|| (this.animatedWidth != null && this.animatedWidth.isAnimating())
				|| (this.animatedHeight != null && this.animatedHeight.isAnimating());
	}
}
