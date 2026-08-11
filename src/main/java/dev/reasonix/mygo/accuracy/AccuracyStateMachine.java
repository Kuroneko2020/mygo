package dev.reasonix.mygo.accuracy;

import dev.reasonix.mygo.protocol.RecoveryMode;

import java.util.Objects;

/** Pure fixed-step accuracy update used by client prediction and future server snapshots. */
public final class AccuracyStateMachine {
	private AccuracyStateMachine() {
	}

	public static AccuracyStateStep step(
			AccuracyState previousState,
			double velocityX,
			double velocityZ,
			double verticalSpeed,
			boolean airborne,
			boolean sneaking,
			RecoveryMode requestedRecoveryMode,
			double elapsedSeconds,
			AccuracyProfile profile
	) {
		Objects.requireNonNull(previousState, "previousState");
		Objects.requireNonNull(requestedRecoveryMode, "requestedRecoveryMode");
		Objects.requireNonNull(profile, "profile");
		if (requestedRecoveryMode == RecoveryMode.NONE) {
			requestedRecoveryMode = RecoveryMode.NATURAL;
		}

		double horizontalSpeed = AccuracyMath.horizontalSpeed(velocityX, velocityZ);
		double rawAccuracyRatio = AccuracyMath.actualAccuracyRatio(horizontalSpeed, profile);
		double speedCurveScale = AccuracyMath.movementScaleFromAccuracyRatio(
				rawAccuracyRatio,
				profile
		);
		double sneakScale = sneaking
				? AccuracyMath.sneakingMovementScale(horizontalSpeed, profile)
				: 0.0;
		double instantFloorScale = Math.max(speedCurveScale, sneakScale);
		RecoveryMode effectiveRecoveryMode = instantFloorScale < previousState.recoveryScale()
				? requestedRecoveryMode
				: RecoveryMode.NONE;
		boolean counterStopSnap = effectiveRecoveryMode == RecoveryMode.COUNTER_STOP
				&& rawAccuracyRatio <= profile.preciseRatio();
		double recoveryScale = counterStopSnap
				? instantFloorScale
				: AccuracyMath.updateRecoveryScale(
						previousState.recoveryScale(),
						instantFloorScale,
						effectiveRecoveryMode == RecoveryMode.COUNTER_STOP,
						elapsedSeconds,
						profile
				);
		AccuracyComputation computation = AccuracyMath.computeWithMovementScale(
				velocityX,
				velocityZ,
				verticalSpeed,
				airborne,
				previousState.airStateSlope(),
				elapsedSeconds,
				recoveryScale,
				profile
		);
		AccuracyState nextState = new AccuracyState(
				recoveryScale,
				computation.airStateSlope()
		);
		return new AccuracyStateStep(
				nextState,
				effectiveRecoveryMode,
				counterStopSnap,
				rawAccuracyRatio,
				AccuracyMath.accuracyRatioFromMovementScale(recoveryScale, profile),
				speedCurveScale,
				sneakScale,
				instantFloorScale,
				computation
		);
	}
}
