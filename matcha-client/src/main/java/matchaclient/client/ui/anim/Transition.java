package matchaclient.client.ui.anim;

import lombok.Getter;

/** How a property should animate when its target changes: duration, delay and curve. */
@Getter
public final class Transition {
	/** Applied to properties with no transition declared, so changes land immediately. */
	public static final Transition NONE = new Transition(0L, 0L, Easing.LINEAR);

	public static final Transition FAST = new Transition(120L, 0L, Easing.STANDARD);
	public static final Transition NORMAL = new Transition(220L, 0L, Easing.STANDARD);
	public static final Transition SLOW = new Transition(400L, 0L, Easing.STANDARD);

	private final long durationMillis;
	private final long delayMillis;
	private final Easing easing;

	public Transition(long durationMillis, long delayMillis, Easing easing) {
		this.durationMillis = Math.max(0L, durationMillis);
		this.delayMillis = Math.max(0L, delayMillis);
		this.easing = easing;
	}

	public static Transition of(long durationMillis) {
		return new Transition(durationMillis, 0L, Easing.STANDARD);
	}

	public static Transition of(long durationMillis, Easing easing) {
		return new Transition(durationMillis, 0L, easing);
	}

	public Transition withDelay(long newDelayMillis) {
		return new Transition(this.durationMillis, newDelayMillis, this.easing);
	}

	public boolean isInstant() {
		return this.durationMillis <= 0L;
	}
}
