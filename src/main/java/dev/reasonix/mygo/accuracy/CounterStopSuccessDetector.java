package dev.reasonix.mygo.accuracy;

import java.util.Objects;

public final class CounterStopSuccessDetector {
	private static final double INPUT_EPSILON = 1.0e-4;
	private static final double PHYSICS_EPSILON = 1.0e-9;

	private Phase phase = Phase.UNARMED;
	private long previousServerTick;
	private double previousVelocityX;
	private double previousVelocityZ;
	private double ghostSpeed;
	private boolean sampleAvailable;
	private boolean brakingContribution;
	private boolean cooldownBelowReset;

	public CounterStopSuccess update(
			CounterStopSoundSample sample,
			AccuracyProfile profile
	) {
		Objects.requireNonNull(sample, "sample");
		Objects.requireNonNull(profile, "profile");

		if (!valid(sample)) {
			cancelCandidate();
			remember(sample);
			return CounterStopSuccess.NONE;
		}

		if (sampleAvailable && sample.serverTick() != previousServerTick + 1L) {
			reset();
		}

		double speed = Math.hypot(sample.velocityX(), sample.velocityZ());
		double preciseSpeed = profile.preciseRatio() * profile.referenceSpeed();
		double resetSpeed = profile.counterStopResetRatio() * profile.referenceSpeed();
		CounterStopSuccess result = switch (phase) {
			case UNARMED -> {
				if (canArm(sample, speed, resetSpeed)) {
					phase = Phase.ARMED;
				}
				yield CounterStopSuccess.NONE;
			}
			case COOLDOWN -> {
				if (speed <= resetSpeed) {
					cooldownBelowReset = true;
				} else if (cooldownBelowReset && canArm(sample, speed, resetSpeed)) {
					phase = Phase.ARMED;
					cooldownBelowReset = false;
				}
				yield CounterStopSuccess.NONE;
			}
			case ARMED -> updateArmed(sample, speed, preciseSpeed);
			case BRAKING -> updateBraking(sample, speed, preciseSpeed);
		};
		remember(sample);
		return result;
	}

	public void reset() {
		phase = Phase.UNARMED;
		previousServerTick = 0L;
		previousVelocityX = 0.0;
		previousVelocityZ = 0.0;
		ghostSpeed = 0.0;
		sampleAvailable = false;
		brakingContribution = false;
		cooldownBelowReset = false;
	}

	private CounterStopSuccess updateArmed(
			CounterStopSoundSample sample,
			double speed,
			double preciseSpeed
	) {
		if (!sampleAvailable || !isReverseInput(sample)) {
			if (speed <= preciseSpeed) {
				cancelCandidate();
			}
			return CounterStopSuccess.NONE;
		}

		ghostSpeed = Math.hypot(previousVelocityX, previousVelocityZ)
				* sample.groundFrictionMultiplier();
		brakingContribution = speed + PHYSICS_EPSILON < ghostSpeed;
		if (ghostSpeed <= preciseSpeed) {
			cancelCandidate();
			return CounterStopSuccess.NONE;
		}
		if (speed <= preciseSpeed && brakingContribution) {
			cancelCandidate();
			return CounterStopSuccess.SUCCESS;
		}
		phase = Phase.BRAKING;
		return CounterStopSuccess.NONE;
	}

	private CounterStopSuccess updateBraking(
			CounterStopSoundSample sample,
			double speed,
			double preciseSpeed
	) {
		double previousSpeed = Math.hypot(previousVelocityX, previousVelocityZ);
		if (speed > previousSpeed + PHYSICS_EPSILON) {
			cancelCandidate();
			return CounterStopSuccess.NONE;
		}

		ghostSpeed *= sample.groundFrictionMultiplier();
		brakingContribution |= speed + PHYSICS_EPSILON < ghostSpeed;
		if (ghostSpeed <= preciseSpeed) {
			cancelCandidate();
			return CounterStopSuccess.NONE;
		}
		if (speed <= preciseSpeed && brakingContribution) {
			cancelCandidate();
			return CounterStopSuccess.SUCCESS;
		}
		return CounterStopSuccess.NONE;
	}

	private boolean isReverseInput(CounterStopSoundSample sample) {
		double inputLength = Math.hypot(sample.worldInputX(), sample.worldInputZ());
		double previousSpeed = Math.hypot(previousVelocityX, previousVelocityZ);
		if (inputLength <= INPUT_EPSILON || previousSpeed <= INPUT_EPSILON) {
			return false;
		}
		double inputDot = (sample.worldInputX() * previousVelocityX
				+ sample.worldInputZ() * previousVelocityZ)
				/ (inputLength * previousSpeed);
		return inputDot < -INPUT_EPSILON;
	}

	private static boolean canArm(
			CounterStopSoundSample sample,
			double speed,
			double resetSpeed
	) {
		if (!sample.selfPropelled() || speed <= resetSpeed) {
			return false;
		}
		double inputLength = Math.hypot(sample.worldInputX(), sample.worldInputZ());
		if (inputLength <= INPUT_EPSILON) {
			return false;
		}
		double inputDot = (sample.worldInputX() * sample.velocityX()
				+ sample.worldInputZ() * sample.velocityZ())
				/ (inputLength * speed);
		return inputDot > INPUT_EPSILON;
	}

	private static boolean valid(CounterStopSoundSample sample) {
		return sample.serverTick() >= 0L
				&& Double.isFinite(sample.velocityX())
				&& Double.isFinite(sample.velocityZ())
				&& Double.isFinite(sample.worldInputX())
				&& Double.isFinite(sample.worldInputZ())
				&& sample.eligible()
				&& !sample.horizontalCollision()
				&& !sample.externalImpulse()
				&& Double.isFinite(sample.groundFrictionMultiplier())
				&& sample.groundFrictionMultiplier() > 0.0
				&& sample.groundFrictionMultiplier() <= 1.0;
	}

	private void cancelCandidate() {
		phase = Phase.COOLDOWN;
		ghostSpeed = 0.0;
		brakingContribution = false;
		cooldownBelowReset = false;
	}

	private void remember(CounterStopSoundSample sample) {
		previousServerTick = sample.serverTick();
		previousVelocityX = sample.velocityX();
		previousVelocityZ = sample.velocityZ();
		sampleAvailable = true;
	}

	private enum Phase {
		UNARMED,
		ARMED,
		BRAKING,
		COOLDOWN
	}
}
