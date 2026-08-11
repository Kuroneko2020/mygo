package dev.reasonix.mygo.accuracy;

/**
 * A relative two-dimensional slope offset sampled inside the current spread.
 */
public record SpreadSample(double offsetX, double offsetY) {
	public static final SpreadSample ZERO = new SpreadSample(0.0, 0.0);
	private static final double TAU = Math.PI * 2.0;

	public SpreadSample {
		if (!Double.isFinite(offsetX) || !Double.isFinite(offsetY)) {
			throw new IllegalArgumentException("Spread offsets must be finite");
		}
	}

	/**
	 * Uses radius = U * totalSlope, intentionally producing the locked
	 * center-biased radial distribution rather than a uniform disk.
	 */
	public static SpreadSample fromUnitSamples(
			double radius01,
			double angle01,
			double totalSlope
	) {
		requireUnitInterval(radius01, "radius01");
		requireUnitInterval(angle01, "angle01");
		if (!Double.isFinite(totalSlope) || totalSlope < 0.0) {
			throw new IllegalArgumentException("totalSlope must be finite and non-negative");
		}
		if (totalSlope == 0.0 || radius01 == 0.0) {
			return ZERO;
		}

		double radius = radius01 * totalSlope;
		double theta = angle01 * TAU;
		return new SpreadSample(radius * Math.cos(theta), radius * Math.sin(theta));
	}

	public double radius() {
		return Math.hypot(offsetX, offsetY);
	}

	/**
	 * Applies this relative offset to an orthonormal view basis.
	 */
	public Direction3 apply(Direction3 forward, Direction3 right, Direction3 up) {
		if (this.equals(ZERO)) {
			return forward.normalized();
		}
		return forward
				.addScaled(right, offsetX)
				.addScaled(up, offsetY)
				.normalized();
	}

	private static void requireUnitInterval(double value, String name) {
		if (!Double.isFinite(value) || value < 0.0 || value > 1.0) {
			throw new IllegalArgumentException(name + " must be finite and within [0, 1]");
		}
	}
}
