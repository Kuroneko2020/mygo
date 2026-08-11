package dev.reasonix.mygo.accuracy;

import dev.reasonix.mygo.protocol.RecoveryMode;

import java.util.Objects;

/** One coherent update of the shared accuracy state and all derived movement values. */
public record AccuracyStateStep(
		AccuracyState state,
		RecoveryMode recoveryMode,
		boolean counterStopSnap,
		double rawAccuracyRatio,
		double accuracyRatio,
		double speedCurveScale,
		double sneakScale,
		double instantFloorScale,
		AccuracyComputation computation
) {
	public AccuracyStateStep {
		Objects.requireNonNull(state, "state");
		Objects.requireNonNull(recoveryMode, "recoveryMode");
		Objects.requireNonNull(computation, "computation");
	}
}
