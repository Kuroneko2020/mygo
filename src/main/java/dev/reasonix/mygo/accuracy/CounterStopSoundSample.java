package dev.reasonix.mygo.accuracy;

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
