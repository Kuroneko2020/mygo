package dev.reasonix.mygo.accuracy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CounterStopDetectorTest {
	private static final double EPSILON = 1.0e-12;
	private static final AccuracyProfile PROFILE = AccuracyProfile.csStyle(1.0, 1.0);

	@Test
	void armsOnlyForReverseInputFromAboveTheResetRatio() {
		CounterStopDetector detector = new CounterStopDetector();
		assertFalse(detector.update(0.50, 0.0, 1.0, 0.0, true, PROFILE).active());

		CounterStopDetection reverse = detector.update(
				0.30,
				0.0,
				-1.0,
				0.0,
				true,
				PROFILE
		);

		assertTrue(reverse.active());
		assertTrue(reverse.movementInputPresent());
		assertEquals(-1.0, reverse.inputDot(), EPSILON);
	}

	@Test
	void lowSpeedReverseInputCannotEraseANaturalStopTail() {
		CounterStopDetector detector = new CounterStopDetector();
		detector.update(0.35, 0.0, 0.0, 0.0, true, PROFILE);

		CounterStopDetection reverse = detector.update(
				0.20,
				0.0,
				-1.0,
				0.0,
				true,
				PROFILE
		);

		assertFalse(reverse.active());
		assertEquals(-1.0, reverse.inputDot(), EPSILON);
	}

	@Test
	void releasedReverseInputGetsOneSampleOfGraceButCannotLatchIndefinitely() {
		CounterStopDetector detector = new CounterStopDetector();
		detector.update(0.50, 0.0, 1.0, 0.0, true, PROFILE);
		assertTrue(detector.update(0.30, 0.0, -1.0, 0.0, true, PROFILE).active());

		assertTrue(detector.update(0.20, 0.0, 0.0, 0.0, true, PROFILE).active());
		assertFalse(detector.update(0.10, 0.0, 0.0, 0.0, true, PROFILE).active());
	}

	@Test
	void armedReverseInputStaysActiveWhileCrossingTheResetHysteresisBand() {
		CounterStopDetector detector = new CounterStopDetector();
		detector.update(0.50, 0.0, 1.0, 0.0, true, PROFILE);
		assertTrue(detector.update(0.35, 0.0, -1.0, 0.0, true, PROFILE).active());

		assertTrue(detector.update(0.33, 0.0, -1.0, 0.0, true, PROFILE).active());
	}

	@Test
	void ineligibleMovementAndNonReverseInputClearTheCandidate() {
		CounterStopDetector detector = new CounterStopDetector();
		detector.update(0.50, 0.0, 1.0, 0.0, true, PROFILE);
		assertTrue(detector.update(0.30, 0.0, -1.0, 0.0, true, PROFILE).active());
		assertFalse(detector.update(0.20, 0.0, -1.0, 0.0, false, PROFILE).active());

		detector.reset();
		detector.update(0.50, 0.0, 1.0, 0.0, true, PROFILE);
		assertFalse(detector.update(0.40, 0.0, 1.0, 0.0, true, PROFILE).active());
	}

	@Test
	void resetDropsBothTheCandidateAndItsPreviousVelocityContinuity() {
		CounterStopDetector detector = new CounterStopDetector();
		detector.update(0.50, 0.0, 1.0, 0.0, true, PROFILE);
		assertTrue(detector.update(0.30, 0.0, -1.0, 0.0, true, PROFILE).active());

		detector.reset();

		assertFalse(detector.update(0.20, 0.0, -1.0, 0.0, true, PROFILE).active());
	}

	@Test
	void copyPreservesContinuityButAdvancesIndependently() {
		CounterStopDetector canonical = new CounterStopDetector();
		canonical.update(0.50, 0.0, 1.0, 0.0, true, PROFILE);
		CounterStopDetector preview = canonical.copy();

		assertTrue(preview.update(0.30, 0.0, -1.0, 0.0, true, PROFILE).active());
		preview.acknowledgePrecisionSnap();
		preview.reset();

		CounterStopDetection canonicalReverse = canonical.update(
				0.30,
				0.0,
				-1.0,
				0.0,
				true,
				PROFILE
		);
		assertTrue(canonicalReverse.active());
		assertEquals(-1.0, canonicalReverse.inputDot(), EPSILON);
	}
}
