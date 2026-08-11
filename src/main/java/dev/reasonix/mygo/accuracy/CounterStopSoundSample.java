package dev.reasonix.mygo.accuracy;

/**
 * One END-tick observation. {@code groundFrictionMultiplier} belongs to the
 * transition starting at {@code serverTick}, so it predicts the next sample,
 * never the transition that has already completed at this sample.
 */
public record CounterStopSoundSample(
		long serverTick,
		double velocityX,
		double velocityZ,
		double worldInputX,
		double worldInputZ,
		boolean eligible,
		boolean selfPropelled,
		boolean horizontalCollision,
		boolean externalImpulse,
		double groundFrictionMultiplier
) {
}
