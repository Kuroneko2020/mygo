package dev.reasonix.mygo.accuracy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CounterStopSuccessDetectorTest {
	private static final AccuracyProfile PROFILE = AccuracyProfile.csStyle(1.0, 1.0);
	private static final double GRASS_FRICTION = 0.546;
	private static final double ICE_FRICTION = 0.8918;

	@ParameterizedTest(name = "{0}")
	@MethodSource("successfulCounterStops")
	void recognizesWorldSpaceCounterStops(
			String label,
			CounterStopSoundSample propelledLow,
			CounterStopSoundSample armed,
			CounterStopSoundSample stopped
	) {
		CounterStopSuccessDetector detector = new CounterStopSuccessDetector();

		assertEquals(CounterStopSuccess.NONE, detector.update(propelledLow, PROFILE));
		assertEquals(CounterStopSuccess.NONE, detector.update(armed, PROFILE));
		assertEquals(CounterStopSuccess.SUCCESS, detector.update(stopped, PROFILE));
	}

	private static Stream<Arguments> successfulCounterStops() {
		return Stream.of(
				Arguments.of(
						"W to S",
						sample(99, 0.20, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
						sample(100, 0.80, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
						sample(101, 0.30, 0.0, -1.0, 0.0, true, true, false, false, GRASS_FRICTION)
				),
				Arguments.of(
						"A to D",
						sample(199, 0.0, 0.20, 0.0, 1.0, true, true, false, false, GRASS_FRICTION),
						sample(200, 0.0, 0.80, 0.0, 1.0, true, true, false, false, GRASS_FRICTION),
						sample(201, 0.0, 0.30, 0.0, -1.0, true, true, false, false, GRASS_FRICTION)
				),
				Arguments.of(
						"diagonal reversal",
						sample(299, 0.14, 0.14, 1.0, 1.0, true, true, false, false, GRASS_FRICTION),
						sample(300, 0.60, 0.60, 1.0, 1.0, true, true, false, false, GRASS_FRICTION),
						sample(301, 0.20, 0.20, -1.0, -1.0, true, true, false, false, GRASS_FRICTION)
				),
				Arguments.of(
						"one-axis reversal reduces total speed",
						sample(399, 0.20, 0.10, 1.0, 0.5, true, true, false, false, GRASS_FRICTION),
						sample(400, 0.60, 0.30, 1.0, 0.5, true, true, false, false, GRASS_FRICTION),
						sample(401, 0.20, 0.20, -1.0, 0.0, true, true, false, false, GRASS_FRICTION)
				),
				Arguments.of(
						"turned player world input opposes inertia",
						sample(499, 0.20, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
						sample(500, 0.80, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
						sample(501, 0.30, 0.0, -0.75, 0.0, true, true, false, false, GRASS_FRICTION)
				)
		);
	}

	@Test
	void naturalReleaseNeverCreatesASuccessCandidate() {
		CounterStopSuccessDetector detector = new CounterStopSuccessDetector();

		assertEquals(CounterStopSuccess.NONE, detector.update(
				sample(9, 0.20, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		));
		assertEquals(CounterStopSuccess.NONE, detector.update(
				sample(10, 0.80, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		));
		assertEquals(CounterStopSuccess.NONE, detector.update(
				sample(11, 0.44, 0.0, 0.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		));
		assertEquals(CounterStopSuccess.NONE, detector.update(
				sample(12, 0.24, 0.0, 0.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		));
	}

	@Test
	void sameTickGhostThresholdEntryIsSilent() {
		CounterStopSuccessDetector detector = new CounterStopSuccessDetector();

		detector.update(
				sample(19, 0.20, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		);
		detector.update(
				sample(20, 0.60, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		);

		assertEquals(CounterStopSuccess.NONE, detector.update(
				sample(21, 0.30, 0.0, -1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		));
	}

	@Test
	void suppliedPreviousSurfaceFrictionChangesTheOutcome() {
		CounterStopSuccessDetector grass = new CounterStopSuccessDetector();
		grass.update(
				sample(29, 0.20, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		);
		grass.update(
				sample(30, 0.60, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		);
		assertEquals(CounterStopSuccess.NONE, grass.update(
				sample(31, 0.30, 0.0, -1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		));

		CounterStopSuccessDetector ice = new CounterStopSuccessDetector();
		ice.update(
				sample(29, 0.20, 0.0, 1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		);
		ice.update(
				sample(30, 0.60, 0.0, 1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		);
		assertEquals(CounterStopSuccess.SUCCESS, ice.update(
				sample(31, 0.30, 0.0, -1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		));
	}

	@Test
	void grassToIceUsesThePreviousGrassFrictionForTheCompletedTransition() {
		CounterStopSuccessDetector detector = new CounterStopSuccessDetector();
		detector.update(
				sample(31, 0.20, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		);
		detector.update(
				sample(32, 0.60, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		);

		assertEquals(CounterStopSuccess.NONE, detector.update(
				sample(33, 0.30, 0.0, -1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		));
	}

	@Test
	void iceToGrassUsesThePreviousIceFrictionForTheCompletedTransition() {
		CounterStopSuccessDetector detector = new CounterStopSuccessDetector();
		detector.update(
				sample(33, 0.20, 0.0, 1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		);
		detector.update(
				sample(34, 0.60, 0.0, 1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		);

		assertEquals(CounterStopSuccess.SUCCESS, detector.update(
				sample(35, 0.30, 0.0, -1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("nonReverseInputs")
	void nonReverseInputCannotStartBraking(String label, double inputX, double inputZ) {
		CounterStopSuccessDetector detector = new CounterStopSuccessDetector();
		detector.update(
				sample(39, 0.20, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		);
		detector.update(
				sample(40, 0.80, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		);

		assertEquals(CounterStopSuccess.NONE, detector.update(
				sample(41, 0.30, 0.0, inputX, inputZ, true, true, false, false, GRASS_FRICTION),
				PROFILE
		));
	}

	private static Stream<Arguments> nonReverseInputs() {
		return Stream.of(
				Arguments.of("perpendicular input", 0.0, 1.0),
				Arguments.of("W plus S resolved to zero", 0.0, 0.0),
				Arguments.of("vertical-only input has zero horizontal intent", 0.0, 0.0)
		);
	}

	@Test
	void lowSpeedTapAndPassiveVelocityCannotArm() {
		CounterStopSuccessDetector lowSpeed = new CounterStopSuccessDetector();
		lowSpeed.update(
				sample(50, 0.35, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		);
		assertEquals(CounterStopSuccess.NONE, lowSpeed.update(
				sample(51, 0.20, 0.0, -1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		));

		CounterStopSuccessDetector passive = new CounterStopSuccessDetector();
		passive.update(
				sample(60, 0.80, 0.0, 1.0, 0.0, true, false, false, false, GRASS_FRICTION),
				PROFILE
		);
		assertEquals(CounterStopSuccess.NONE, passive.update(
				sample(61, 0.30, 0.0, -1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		));
	}

	@Test
	void passiveHighSpeedWithOneAlignedInputTickCannotArm() {
		CounterStopSuccessDetector detector = new CounterStopSuccessDetector();

		assertEquals(CounterStopSuccess.NONE, detector.update(
				sample(62, 0.80, 0.0, 1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		));
		assertEquals(CounterStopSuccess.NONE, detector.update(
				sample(63, 0.30, 0.0, -1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		));
	}

	@Test
	void passiveLowSpeedFollowedByOneAlignedCrossingCannotArm() {
		CounterStopSuccessDetector detector = new CounterStopSuccessDetector();
		detector.update(
				sample(64, 0.20, 0.0, 0.0, 0.0, true, false, false, false, ICE_FRICTION),
				PROFILE
		);
		detector.update(
				sample(65, 0.50, 0.0, 1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		);

		assertEquals(CounterStopSuccess.NONE, detector.update(
				sample(66, 0.30, 0.0, -1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("invalidCandidateSamples")
	void invalidPhysicsSilentlyCancelsTheCandidate(
			String label,
			CounterStopSoundSample invalidSample
	) {
		CounterStopSuccessDetector detector = new CounterStopSuccessDetector();
		detector.update(
				sample(69, 0.20, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		);
		detector.update(
				sample(70, 0.80, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		);

		assertEquals(CounterStopSuccess.NONE, detector.update(invalidSample, PROFILE));
		assertEquals(CounterStopSuccess.NONE, detector.update(
				sample(72, 0.30, 0.0, -1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		));
	}

	private static Stream<Arguments> invalidCandidateSamples() {
		return Stream.of(
				Arguments.of("horizontal collision", sample(71, 0.30, 0.0, -1.0, 0.0, true, true, true, false, ICE_FRICTION)),
				Arguments.of("external impulse", sample(71, 0.30, 0.0, -1.0, 0.0, true, true, false, true, ICE_FRICTION)),
				Arguments.of("airborne or unsupported", sample(71, 0.30, 0.0, -1.0, 0.0, false, true, false, false, ICE_FRICTION)),
				Arguments.of("mounted", sample(71, 0.30, 0.0, -1.0, 0.0, false, true, false, false, ICE_FRICTION)),
				Arguments.of("slow movement", sample(71, 0.30, 0.0, -1.0, 0.0, false, true, false, false, ICE_FRICTION)),
				Arguments.of("unknown zero friction", sample(71, 0.30, 0.0, -1.0, 0.0, true, true, false, false, 0.0)),
				Arguments.of("unknown excessive friction", sample(71, 0.30, 0.0, -1.0, 0.0, true, true, false, false, 1.01)),
				Arguments.of("unknown non-finite friction", sample(71, 0.30, 0.0, -1.0, 0.0, true, true, false, false, Double.NaN))
		);
	}

	@Test
	void tickBoundaryAndExplicitResetDropVelocityContinuity() {
		CounterStopSuccessDetector boundary = new CounterStopSuccessDetector();
		boundary.update(
				sample(79, 0.20, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		);
		boundary.update(
				sample(80, 0.80, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		);
		assertEquals(CounterStopSuccess.NONE, boundary.update(
				sample(82, 0.30, 0.0, -1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		));

		CounterStopSuccessDetector reset = new CounterStopSuccessDetector();
		reset.update(
				sample(89, 0.20, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		);
		reset.update(
				sample(90, 0.80, 0.0, 1.0, 0.0, true, true, false, false, GRASS_FRICTION),
				PROFILE
		);
		reset.reset();
		assertEquals(CounterStopSuccess.NONE, reset.update(
				sample(91, 0.30, 0.0, -1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		));
	}

	@Test
	void unexplainedSpeedIncreaseCancelsBraking() {
		CounterStopSuccessDetector detector = new CounterStopSuccessDetector();
		detector.update(
				sample(999, 0.20, 0.0, 1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		);
		detector.update(
				sample(1000, 0.80, 0.0, 1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		);
		assertEquals(CounterStopSuccess.NONE, detector.update(
				sample(1001, 0.70, 0.0, -1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		));
		assertEquals(CounterStopSuccess.NONE, detector.update(
				sample(1002, 0.75, 0.0, -1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		));
		assertEquals(CounterStopSuccess.NONE, detector.update(
				sample(1003, 0.30, 0.0, -1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		));
	}

	@Test
	void externalImpulseRequiresAFreshBelowResetThenSelfPropelledCrossing() {
		CounterStopSuccessDetector detector = new CounterStopSuccessDetector();
		detector.update(
				sample(1099, 0.20, 0.0, 1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		);
		detector.update(
				sample(1100, 0.80, 0.0, 1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		);
		assertEquals(CounterStopSuccess.NONE, detector.update(
				sample(1101, 0.70, 0.0, 1.0, 0.0, true, true, false, true, ICE_FRICTION),
				PROFILE
		));
		assertEquals(CounterStopSuccess.NONE, detector.update(
				sample(1102, 0.65, 0.0, 1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		));
		assertEquals(CounterStopSuccess.NONE, detector.update(
				sample(1103, 0.30, 0.0, -1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		));

		detector.update(
				sample(1104, 0.20, 0.0, 1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		);
		detector.update(
				sample(1105, 0.50, 0.0, 1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		);
		assertEquals(CounterStopSuccess.SUCCESS, detector.update(
				sample(1106, 0.30, 0.0, -1.0, 0.0, true, true, false, false, ICE_FRICTION),
				PROFILE
		));
	}

	private static CounterStopSoundSample sample(
			long serverTick,
			double velocityX,
			double velocityZ,
			double inputX,
			double inputZ,
			boolean eligible,
			boolean selfPropelled,
			boolean horizontalCollision,
			boolean externalImpulse,
			double friction
	) {
		return new CounterStopSoundSample(
				serverTick,
				velocityX,
				velocityZ,
				inputX,
				inputZ,
				eligible,
				selfPropelled,
				horizontalCollision,
				externalImpulse,
				friction
		);
	}
}
