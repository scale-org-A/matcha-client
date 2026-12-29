package matchaclient.client.ui.anim;

/**
 * A property that eases towards whatever it was last set to.
 *
 * <p>Progress is driven by wall-clock time rather than ticks, so animations run at the same
 * speed regardless of framerate. Retargeting mid-flight restarts the transition from the
 * value currently on screen, so interrupted animations stay continuous instead of jumping.
 */
public final class AnimatedValue<T> {
	private final Interpolator<T> interpolator;

	private Transition transition;

	/** Where the current animation started from, and where it is heading. */
	private T origin;
	private T target;
	private T current;

	private long startMillis;
	private boolean animating;

	public AnimatedValue(T initial, Interpolator<T> interpolator) {
		this(initial, interpolator, Transition.NONE);
	}

	public AnimatedValue(T initial, Interpolator<T> interpolator, Transition transition) {
		this.interpolator = interpolator;
		this.transition = transition;
		this.origin = initial;
		this.target = initial;
		this.current = initial;
	}

	public void setTransition(Transition newTransition) {
		this.transition = newTransition == null ? Transition.NONE : newTransition;
	}

	public Transition getTransition() {
		return this.transition;
	}

	public T getTarget() {
		return this.target;
	}

	/**
	 * Points the value at a new target. If a transition is configured the change eases in;
	 * otherwise it applies at once.
	 */
	public void set(T newTarget) {
		if (newTarget == null || newTarget.equals(this.target)) return;

		if (this.transition.isInstant()) {
			this.origin = newTarget;
			this.target = newTarget;
			this.current = newTarget;
			this.animating = false;

			return;
		}

		// Start from where the value visually is right now, not from the old target, so
		// interrupting a running animation does not snap.
		this.origin = this.current;
		this.target = newTarget;
		this.startMillis = System.currentTimeMillis();
		this.animating = true;
	}

	/** Jumps straight to a value, cancelling any animation. Used when building or resetting UI. */
	public void snapTo(T value) {
		this.origin = value;
		this.target = value;
		this.current = value;
		this.animating = false;
	}

	/**
	 * Advances the animation and returns the value for this frame. Safe to call many times
	 * per frame -- it is a pure function of the clock.
	 */
	public T get() {
		if (!this.animating) return this.current;

		long elapsed = System.currentTimeMillis() - this.startMillis - this.transition.getDelayMillis();

		if (elapsed <= 0L) {
			// Still inside the delay window.
			return this.current;
		}

		float linear = (float) elapsed / this.transition.getDurationMillis();

		if (linear >= 1f) {
			this.current = this.target;
			this.origin = this.target;
			this.animating = false;

			return this.current;
		}

		float eased = this.transition.getEasing().ease(linear);
		this.current = this.interpolator.interpolate(this.origin, this.target, eased);

		return this.current;
	}

	public boolean isAnimating() {
		return this.animating;
	}
}
