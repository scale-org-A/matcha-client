package matchaclient.client.render;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * A multi-stop linear gradient.
 *
 * <p>The gradient runs along a direction given by {@link #angleDegrees}, measured clockwise
 * from "left to right" so that {@code 0} is horizontal and {@code 90} runs top to bottom --
 * matching the CSS convention closely enough to be unsurprising.
 */
public final class Gradient {
	private final List<Stop> stops;
	private final float angleDegrees;

	public Gradient(List<Stop> stops, float angleDegrees) {
		if (stops.isEmpty()) {
			throw new IllegalArgumentException("a gradient needs at least one stop");
		}

		List<Stop> sorted = new ArrayList<>(stops);
		Collections.sort(sorted);

		this.stops = Collections.unmodifiableList(sorted);
		this.angleDegrees = angleDegrees;
	}

	public static Gradient of(MatchaColor from, MatchaColor to) {
		return of(from, to, 90f);
	}

	public static Gradient of(MatchaColor from, MatchaColor to, float angleDegrees) {
		return new Gradient(Arrays.asList(new Stop(0f, from), new Stop(1f, to)), angleDegrees);
	}

	/**
	 * A flat "gradient" of one colour, so callers holding a {@code Gradient} field can
	 * represent a solid fill without a null check.
	 */
	public static Gradient solid(MatchaColor color) {
		return new Gradient(Collections.singletonList(new Stop(0f, color)), 0f);
	}

	public float getAngleDegrees() {
		return this.angleDegrees;
	}

	public List<Stop> getStops() {
		return this.stops;
	}

	/**
	 * Samples the gradient at {@code position} in {@code [0, 1]}, interpolating between the
	 * two surrounding stops.
	 */
	public MatchaColor sample(float position) {
		float t = position < 0f ? 0f : position > 1f ? 1f : position;

		Stop first = this.stops.get(0);
		if (this.stops.size() == 1 || t <= first.position) return first.color;

		Stop last = this.stops.get(this.stops.size() - 1);
		if (t >= last.position) return last.color;

		for (int i = 0; i < this.stops.size() - 1; i++) {
			Stop low = this.stops.get(i);
			Stop high = this.stops.get(i + 1);

			if (t >= low.position && t <= high.position) {
				float span = high.position - low.position;
				// Coincident stops produce a hard colour break rather than a divide by zero.
				float local = span <= 0f ? 0f : (t - low.position) / span;

				return low.color.lerp(high.color, local);
			}
		}

		return last.color;
	}

	/**
	 * Projects a point in a rectangle's local space onto the gradient axis, returning the
	 * position in {@code [0, 1]} at which that point should be sampled.
	 */
	public float project(float localX, float localY, float width, float height) {
		double radians = Math.toRadians(this.angleDegrees);
		double dirX = Math.cos(radians);
		double dirY = Math.sin(radians);

		// The axis is centred on the rect; its half-length is the projection of the rect's
		// own half-extents, which keeps the full colour range visible at any angle.
		double halfSpan = (Math.abs(dirX) * width + Math.abs(dirY) * height) / 2d;
		if (halfSpan <= 0d) return 0f;

		double centredX = localX - width / 2d;
		double centredY = localY - height / 2d;
		double distance = centredX * dirX + centredY * dirY;

		return (float) ((distance + halfSpan) / (halfSpan * 2d));
	}

	public Gradient scaleAlpha(float factor) {
		List<Stop> scaled = new ArrayList<>(this.stops.size());

		for (Stop stop : this.stops) {
			scaled.add(new Stop(stop.position, stop.color.scaleAlpha(factor)));
		}

		return new Gradient(scaled, this.angleDegrees);
	}

	public Gradient lerp(Gradient other, float progress) {
		// Interpolating between gradients of differing shapes is ambiguous; sampling both at
		// this gradient's stop positions gives a well-defined result for the common case of
		// two gradients with matching stop counts.
		List<Stop> blended = new ArrayList<>(this.stops.size());

		for (Stop stop : this.stops) {
			blended.add(new Stop(stop.position, stop.color.lerp(other.sample(stop.position), progress)));
		}

		float angle = this.angleDegrees + (other.angleDegrees - this.angleDegrees) * progress;

		return new Gradient(blended, angle);
	}

	/** A single colour stop at a normalized position along the gradient axis. */
	public static final class Stop implements Comparable<Stop> {
		public final float position;
		public final MatchaColor color;

		public Stop(float position, MatchaColor color) {
			this.position = position < 0f ? 0f : position > 1f ? 1f : position;
			this.color = color;
		}

		@Override
		public int compareTo(Stop other) {
			return Float.compare(this.position, other.position);
		}
	}
}
