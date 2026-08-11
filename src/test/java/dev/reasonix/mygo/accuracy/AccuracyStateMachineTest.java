package dev.reasonix.mygo.accuracy;

import dev.reasonix.mygo.protocol.RecoveryMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccuracyStateMachineTest {
	private static final double EPSILON = 1.0e-12;
	private static final AccuracyProfile PROFILE = AccuracyProfile.csStyle(1.0, 1.0);

	@Test
	void naturalStopKeepsAVisibleTailInsteadOfCrossingThePreciseThreshold() {
		AccuracyStateStep stopped = AccuracyStateMachine.step(
				new AccuracyState(1.0, 0.0),
				0.0,
				0.0,
				0.0,
				false,
				false,
				RecoveryMode.NATURAL,
				0.05,
				PROFILE
		);

		assertEquals(RecoveryMode.NATURAL, stopped.recoveryMode());
		assertEquals(false, stopped.counterStopSnap());
		assertEquals(Math.pow(10.0, -0.25), stopped.state().recoveryScale(), EPSILON);
		assertEquals(stopped.state().recoveryScale(), stopped.computation().movementScale());
		assertTrue(stopped.computation().movementSlope() > 0.0);
	}

	@Test
	void counterStopSnapsAtThePreciseThresholdButCannotBypassTheLiveSpeedFloor() {
		AccuracyState previous = new AccuracyState(1.0, 0.0);
		AccuracyStateStep natural = AccuracyStateMachine.step(
				previous,
				0.0,
				0.0,
				0.0,
				false,
				false,
				RecoveryMode.NATURAL,
				0.05,
				PROFILE
		);
		AccuracyStateStep counter = AccuracyStateMachine.step(
				previous,
				0.0,
				0.0,
				0.0,
				false,
				false,
				RecoveryMode.COUNTER_STOP,
				0.05,
				PROFILE
		);

		assertTrue(counter.counterStopSnap());
		assertEquals(0.0, counter.state().recoveryScale(), EPSILON);
		assertTrue(counter.state().recoveryScale() < natural.state().recoveryScale());

		AccuracyStateStep accelerated = AccuracyStateMachine.step(
				new AccuracyState(0.1, 0.0),
				PROFILE.groundCapRatio(),
				0.0,
				0.0,
				false,
				false,
				RecoveryMode.COUNTER_STOP,
				0.05,
				PROFILE
		);
		assertEquals(RecoveryMode.NONE, accelerated.recoveryMode());
		assertEquals(false, accelerated.counterStopSnap());
		assertEquals(1.0, accelerated.instantFloorScale(), EPSILON);
		assertEquals(1.0, accelerated.state().recoveryScale(), EPSILON);
	}

	@Test
	void counterStopDoesNotAccelerateTheIndependentLandingTail() {
		AccuracyState previous = new AccuracyState(1.0, 0.4);
		AccuracyStateStep natural = AccuracyStateMachine.step(
				previous,
				0.0,
				0.0,
				0.0,
				false,
				false,
				RecoveryMode.NATURAL,
				0.05,
				PROFILE
		);
		AccuracyStateStep counter = AccuracyStateMachine.step(
				previous,
				0.0,
				0.0,
				0.0,
				false,
				false,
				RecoveryMode.COUNTER_STOP,
				0.05,
				PROFILE
		);

		assertEquals(
				natural.state().airStateSlope(),
				counter.state().airStateSlope(),
				EPSILON
		);
		assertTrue(counter.counterStopSnap());
		assertTrue(counter.state().recoveryScale() < natural.state().recoveryScale());
	}

	@Test
	void counterStopAboveThePreciseThresholdStillHonorsTheActualSpeedFloor() {
		AccuracyStateStep counter = AccuracyStateMachine.step(
				new AccuracyState(1.0, 0.0),
				0.50,
				0.0,
				0.0,
				false,
				false,
				RecoveryMode.COUNTER_STOP,
				0.05,
				PROFILE
		);

		assertEquals(false, counter.counterStopSnap());
		assertTrue(counter.state().recoveryScale() >= counter.instantFloorScale());
		assertTrue(counter.state().recoveryScale() > 0.0);
	}
}
