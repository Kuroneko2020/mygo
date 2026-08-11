package dev.reasonix.mygo.protocol;

import dev.reasonix.mygo.accuracy.AccuracyComputation;

import java.util.Objects;

/**
 * Server-owned movement and derived accuracy state captured after one applied
 * movement update. Minecraft-specific population is deferred to stage 5.
 */
public record AccuracySnapshot(
		long moveSeq,
		long serverTick,
		long configRevision,
		long authorityEpoch,
		int carrierEntityId,
		double velocityX,
		double velocityY,
		double velocityZ,
		double processedInputX,
		double processedInputZ,
		boolean airborne,
		boolean sneaking,
		SupportKind supportKind,
		RecoveryMode recoveryMode,
		double speedCurveScale,
		double instantFloorScale,
		double recoveryScale,
		double rawAccuracyRatio,
		double accuracyRatio,
		AccuracyComputation computation
) {
	public AccuracySnapshot {
		requireNonNegative(moveSeq, "moveSeq");
		requireNonNegative(serverTick, "serverTick");
		requirePositive(configRevision, "configRevision");
		requirePositive(authorityEpoch, "authorityEpoch");
		requireNonNegative(carrierEntityId, "carrierEntityId");
		requireFinite(velocityX, "velocityX");
		requireFinite(velocityY, "velocityY");
		requireFinite(velocityZ, "velocityZ");
		requireFinite(processedInputX, "processedInputX");
		requireFinite(processedInputZ, "processedInputZ");
		Objects.requireNonNull(supportKind, "supportKind");
		Objects.requireNonNull(recoveryMode, "recoveryMode");
		requireUnitInterval(speedCurveScale, "speedCurveScale");
		requireUnitInterval(instantFloorScale, "instantFloorScale");
		requireUnitInterval(recoveryScale, "recoveryScale");
		requireUnitInterval(rawAccuracyRatio, "rawAccuracyRatio");
		requireUnitInterval(accuracyRatio, "accuracyRatio");
		validateComputation(Objects.requireNonNull(computation, "computation"));

		double measuredHorizontalSpeed = Math.hypot(velocityX, velocityZ);
		if (Math.abs(measuredHorizontalSpeed - computation.horizontalSpeed())
				> ProtocolLimits.WIRE_FLOAT_EPSILON) {
			throw new IllegalArgumentException(
					"computation.horizontalSpeed does not match velocity"
			);
		}
	}

	private static void validateComputation(AccuracyComputation computation) {
		requireNonNegativeFinite(computation.horizontalSpeed(), "horizontalSpeed");
		requireUnitInterval(computation.movementScale(), "movementScale");
		requireNonNegativeFinite(computation.movementSlope(), "movementSlope");
		requireNonNegativeFinite(computation.verticalAirScale(), "verticalAirScale");
		requireNonNegativeFinite(computation.liveAirSlope(), "liveAirSlope");
		requireNonNegativeFinite(computation.airStateSlope(), "airStateSlope");
		requireNonNegativeFinite(computation.totalSlope(), "totalSlope");
		requireNonNegativeFinite(
				computation.totalHalfAngleRadians(),
				"totalHalfAngleRadians"
		);
		if (computation.totalHalfAngleRadians() >= Math.PI / 2.0
				|| Math.abs(
						Math.atan(computation.totalSlope())
								- computation.totalHalfAngleRadians()
				) > ProtocolLimits.WIRE_FLOAT_EPSILON) {
			throw new IllegalArgumentException(
					"totalHalfAngleRadians must equal atan(totalSlope)"
			);
		}
	}

	private static void requireNonNegative(long value, String name) {
		if (value < 0L) {
			throw new IllegalArgumentException(name + " must not be negative");
		}
	}

	private static void requireNonNegative(int value, String name) {
		if (value < 0) {
			throw new IllegalArgumentException(name + " must not be negative");
		}
	}

	private static void requirePositive(long value, String name) {
		if (value <= 0L) {
			throw new IllegalArgumentException(name + " must be positive");
		}
	}

	private static void requireUnitInterval(double value, String name) {
		requireFinite(value, name);
		if (value < 0.0 || value > 1.0) {
			throw new IllegalArgumentException(name + " must be within [0, 1]");
		}
	}

	private static void requireNonNegativeFinite(double value, String name) {
		requireFinite(value, name);
		if (value < 0.0) {
			throw new IllegalArgumentException(name + " must not be negative");
		}
	}

	private static void requireFinite(double value, String name) {
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException(name + " must be finite");
		}
	}
}
