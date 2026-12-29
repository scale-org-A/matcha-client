package matchaclient.client.ui.anim;

import matchaclient.client.render.Gradient;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.ui.core.Insets;

/** Blends two values of the same type. {@code progress} may overshoot for springy easings. */
public interface Interpolator<T> {
	T interpolate(T from, T to, float progress);

	Interpolator<Float> FLOAT = (from, to, progress) -> from + (to - from) * progress;

	Interpolator<MatchaColor> COLOR = MatchaColor::lerp;

	Interpolator<Insets> INSETS = Insets::lerp;

	Interpolator<Gradient> GRADIENT = Gradient::lerp;

	/**
	 * For values that cannot be blended meaningfully. Snaps at the midpoint so a transition
	 * still reads as a change rather than flickering at the start.
	 */
	static <T> Interpolator<T> discrete() {
		return (from, to, progress) -> progress < 0.5f ? from : to;
	}
}
