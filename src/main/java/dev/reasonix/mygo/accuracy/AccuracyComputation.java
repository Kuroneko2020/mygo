package dev.reasonix.mygo.accuracy;

/**
 * Immutable result produced from one coherent movement snapshot.
 */
public record AccuracyComputation(
		double horizontalSpeed,
		double movementScale,
		double movementSlope,
		double verticalAirScale,
		double liveAirSlope,
		double airStateSlope,
		double totalSlope,
		double totalHalfAngleRadians
) {
	public double totalHalfAngleDegrees() {
		return Math.toDegrees(totalHalfAngleRadians);
	}
}
