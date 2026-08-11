package dev.reasonix.mygo.protocol;

/** Two deterministic unit samples used by the locked radial distribution. */
public record AimUnitSample(double radius01, double angle01) {
	public AimUnitSample {
		requireUnitSample(radius01, "radius01");
		requireUnitSample(angle01, "angle01");
	}

	private static void requireUnitSample(double value, String name) {
		if (!Double.isFinite(value) || value < 0.0 || value >= 1.0) {
			throw new IllegalArgumentException(name + " must be finite and within [0, 1)");
		}
	}
}
