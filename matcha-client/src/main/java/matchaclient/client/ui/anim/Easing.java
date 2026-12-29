package matchaclient.client.ui.anim;

/**
 * Maps linear progress in {@code [0, 1]} to eased progress.
 *
 * <p>Implementations may overshoot outside {@code [0, 1]} (back and elastic curves do), which
 * is intentional -- interpolators must tolerate it.
 */
public interface Easing {
	float ease(float t);

	Easing LINEAR = t -> t;

	Easing QUAD_IN = t -> t * t;
	Easing QUAD_OUT = t -> 1f - (1f - t) * (1f - t);
	Easing QUAD_IN_OUT = t -> t < 0.5f ? 2f * t * t : 1f - (float) Math.pow(-2f * t + 2f, 2) / 2f;

	Easing CUBIC_IN = t -> t * t * t;
	Easing CUBIC_OUT = t -> 1f - (float) Math.pow(1f - t, 3);
	Easing CUBIC_IN_OUT = t -> t < 0.5f ? 4f * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 3) / 2f;

	Easing QUART_IN = t -> t * t * t * t;
	Easing QUART_OUT = t -> 1f - (float) Math.pow(1f - t, 4);
	Easing QUART_IN_OUT = t -> t < 0.5f ? 8f * t * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 4) / 2f;

	Easing EXPO_IN = t -> t <= 0f ? 0f : (float) Math.pow(2, 10 * t - 10);
	Easing EXPO_OUT = t -> t >= 1f ? 1f : 1f - (float) Math.pow(2, -10 * t);
	Easing EXPO_IN_OUT = t -> {
		if (t <= 0f) return 0f;
		if (t >= 1f) return 1f;

		return t < 0.5f
				? (float) Math.pow(2, 20 * t - 10) / 2f
				: (2f - (float) Math.pow(2, -20 * t + 10)) / 2f;
	};

	Easing SINE_IN = t -> 1f - (float) Math.cos((t * Math.PI) / 2d);
	Easing SINE_OUT = t -> (float) Math.sin((t * Math.PI) / 2d);
	Easing SINE_IN_OUT = t -> -(float) (Math.cos(Math.PI * t) - 1d) / 2f;

	Easing BACK_IN = t -> {
		float c1 = 1.70158f;
		return (c1 + 1f) * t * t * t - c1 * t * t;
	};
	Easing BACK_OUT = t -> {
		float c1 = 1.70158f;
		float inverted = t - 1f;
		return 1f + (c1 + 1f) * inverted * inverted * inverted + c1 * inverted * inverted;
	};
	Easing BACK_IN_OUT = t -> {
		float c2 = 1.70158f * 1.525f;

		return t < 0.5f
				? ((float) Math.pow(2 * t, 2) * ((c2 + 1f) * 2f * t - c2)) / 2f
				: ((float) Math.pow(2 * t - 2, 2) * ((c2 + 1f) * (t * 2f - 2f) + c2) + 2f) / 2f;
	};

	Easing ELASTIC_OUT = t -> {
		if (t <= 0f) return 0f;
		if (t >= 1f) return 1f;

		double c4 = (2d * Math.PI) / 3d;

		return (float) (Math.pow(2, -10 * t) * Math.sin((t * 10d - 0.75d) * c4) + 1d);
	};

	/** The default for UI transitions: quick to start, settling gently. */
	Easing STANDARD = CUBIC_OUT;

	/**
	 * Builds a cubic Bezier easing from the two control points, the same parameterization as
	 * CSS {@code cubic-bezier()}. The curve is solved numerically per call.
	 */
	static Easing cubicBezier(float x1, float y1, float x2, float y2) {
		return t -> {
			if (t <= 0f) return 0f;
			if (t >= 1f) return 1f;

			// Newton-Raphson to invert x(u) = t, then evaluate y at that u. Converges in a
			// handful of steps for the well-behaved curves UIs use.
			float u = t;

			for (int i = 0; i < 8; i++) {
				float x = bezierAxis(u, x1, x2) - t;

				if (Math.abs(x) < 1e-5f) break;

				float derivative = bezierSlope(u, x1, x2);

				if (Math.abs(derivative) < 1e-6f) break;

				u -= x / derivative;
			}

			return bezierAxis(u, y1, y2);
		};
	}

	/** Evaluates one axis of a unit cubic Bezier whose endpoints are fixed at 0 and 1. */
	static float bezierAxis(float u, float p1, float p2) {
		float inverse = 1f - u;

		return 3f * inverse * inverse * u * p1 + 3f * inverse * u * u * p2 + u * u * u;
	}

	static float bezierSlope(float u, float p1, float p2) {
		float inverse = 1f - u;

		return 3f * inverse * inverse * p1
				+ 6f * inverse * u * (p2 - p1)
				+ 3f * u * u * (1f - p2);
	}
}
