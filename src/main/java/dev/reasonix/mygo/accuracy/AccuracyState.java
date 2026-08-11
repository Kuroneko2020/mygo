package dev.reasonix.mygo.accuracy;

/** Persistent movement and air residuals shared by client prediction and server authority. */
public record AccuracyState(double recoveryScale, double airStateSlope) {
	public static final AccuracyState EMPTY = new AccuracyState(0.0, 0.0);

	public AccuracyState {
		requireUnitInterval(recoveryScale, "recoveryScale");
		requireNonNegativeFinite(airStateSlope, "airStateSlope");
	}

	private static void requireUnitInterval(double value, String name) {
		if (!Double.isFinite(value) || value < 0.0 || value > 1.0) {
			throw new IllegalArgumentException(name + " must be finite and within [0, 1]");
		}
	}

	private static void requireNonNegativeFinite(double value, String name) {
		if (!Double.isFinite(value) || value < 0.0) {
			throw new IllegalArgumentException(name + " must be finite and non-negative");
		}
	}
}
