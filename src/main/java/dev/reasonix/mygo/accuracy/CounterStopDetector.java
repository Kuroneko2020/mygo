package dev.reasonix.mygo.accuracy;

import java.util.Objects;

/**
 * Tracks a short-lived reverse-input candidate from consecutive movement
 * samples. The candidate is armed only from above the reset ratio so low-speed
 * key taps cannot erase a natural-stop tail.
 */
public final class CounterStopDetector {
	private static final double INPUT_EPSILON = 1.0e-4;
	private static final int RELEASE_GRACE_SAMPLES = 1;

	private double previousVelocityX;
	private double previousVelocityZ;
	private boolean previousEligible;
	private boolean sampleAvailable;
	private boolean active;
	private int releaseGraceSamples;

	public CounterStopDetection update(
			double velocityX,
			double velocityZ,
			double inputX,
			double inputZ,
			boolean eligible,
			AccuracyProfile profile
	) {
		Objects.requireNonNull(profile, "profile");
		requireFinite(velocityX, "velocityX");
		requireFinite(velocityZ, "velocityZ");
		requireFinite(inputX, "inputX");
		requireFinite(inputZ, "inputZ");

		double inputLength = Math.hypot(inputX, inputZ);
		boolean movementInputPresent = inputLength > INPUT_EPSILON;
		double inputDot = 0.0;

		if (!sampleAvailable || !previousEligible || !eligible) {
			clearCandidate();
		} else if (movementInputPresent) {
			double previousSpeed = Math.hypot(previousVelocityX, previousVelocityZ);
			if (previousSpeed > INPUT_EPSILON) {
				inputDot = (inputX * previousVelocityX + inputZ * previousVelocityZ)
						/ (inputLength * previousSpeed);
			}
			boolean reverseInput = inputDot < -INPUT_EPSILON;
			active = reverseInput
					&& (active || previousSpeed / profile.referenceSpeed()
					>= profile.counterStopResetRatio());
			releaseGraceSamples = active ? RELEASE_GRACE_SAMPLES : 0;
		} else if (active && releaseGraceSamples > 0) {
			releaseGraceSamples--;
		} else {
			clearCandidate();
		}

		previousVelocityX = velocityX;
		previousVelocityZ = velocityZ;
		previousEligible = eligible;
		sampleAvailable = true;
		return new CounterStopDetection(active, movementInputPresent, inputDot);
	}

	/** Clears the candidate after its precision-threshold snap without losing continuity. */
	public void acknowledgePrecisionSnap() {
		clearCandidate();
	}

	/**
	 * Returns an independent checkpoint of the detector's complete continuity
	 * state. Preview calculations may advance the copy without consuming the
	 * canonical detector's candidate or release grace.
	 */
	public CounterStopDetector copy() {
		CounterStopDetector copy = new CounterStopDetector();
		copy.previousVelocityX = previousVelocityX;
		copy.previousVelocityZ = previousVelocityZ;
		copy.previousEligible = previousEligible;
		copy.sampleAvailable = sampleAvailable;
		copy.active = active;
		copy.releaseGraceSamples = releaseGraceSamples;
		return copy;
	}

	public void reset() {
		previousVelocityX = 0.0;
		previousVelocityZ = 0.0;
		previousEligible = false;
		sampleAvailable = false;
		clearCandidate();
	}

	private void clearCandidate() {
		active = false;
		releaseGraceSamples = 0;
	}

	private static void requireFinite(double value, String name) {
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException(name + " must be finite");
		}
	}
}
