package dev.reasonix.mygo.accuracy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccuracyMathTest {
	private static final double EPSILON = 1.0e-12;
	private static final double ROUND_TRIP_EPSILON = 1.0e-9;
	private static final AccuracyProfile PROFILE = AccuracyProfile.csStyle(1.0, 1.0);

	@Test
	void horizontalSpeedUsesWholeVector() {
		assertEquals(5.0, AccuracyMath.horizontalSpeed(3.0, 4.0), EPSILON);
		assertEquals(
				Math.sqrt(2.0) * 0.25,
				AccuracyMath.horizontalSpeed(0.25, 0.25),
				EPSILON
		);
	}

	@Test
	void movementScaleHasPreciseThresholdAndCap() {
		assertEquals(0.0, AccuracyMath.movementScale(0.0, PROFILE));
		assertEquals(0.0, AccuracyMath.movementScale(0.34, PROFILE));
		assertTrue(AccuracyMath.movementScale(Math.nextUp(0.34), PROFILE) > 0.0);
		assertEquals(1.0, AccuracyMath.movementScale(0.95, PROFILE), EPSILON);
		assertEquals(1.0, AccuracyMath.movementScale(4.0, PROFILE), EPSILON);
	}

	@Test
	void movementScaleUsesFourthRootCurve() {
		double halfNormalizedRatio = 0.34 + (0.95 - 0.34) * 0.5;
		assertEquals(
				Math.pow(0.5, 0.25),
				AccuracyMath.movementScale(halfNormalizedRatio, PROFILE),
				EPSILON
		);
		assertEquals(
				PROFILE.maxMovementSlope(),
				AccuracyMath.movementSlope(PROFILE.groundCapRatio(), PROFILE),
				EPSILON
		);
	}

	@Test
	void actualAccuracyRatioUsesReferenceSpeedAndGroundCap() {
		assertEquals(0.5, AccuracyMath.actualAccuracyRatio(0.5, PROFILE), EPSILON);
		assertEquals(
				PROFILE.groundCapRatio(),
				AccuracyMath.actualAccuracyRatio(4.0, PROFILE),
				EPSILON
		);
	}

	@Test
	void recoveryScaleUsesBaseTenTailAndEventuallyReachesZero() {
		double afterOnePeriod = AccuracyMath.updateRecoveryScale(
				1.0,
				0.0,
				false,
				PROFILE.naturalMovementRecoverySeconds(),
				PROFILE
		);
		assertEquals(
				0.1,
				afterOnePeriod,
				EPSILON
		);
		double afterTwoPeriods = AccuracyMath.updateRecoveryScale(
				afterOnePeriod,
				0.0,
				false,
				PROFILE.naturalMovementRecoverySeconds(),
				PROFILE
		);
		assertEquals(
				0.01,
				afterTwoPeriods,
				EPSILON
		);
		double afterFourPeriods = AccuracyMath.updateRecoveryScale(
				afterTwoPeriods,
				0.0,
				false,
				PROFILE.naturalMovementRecoverySeconds() * 2.0,
				PROFILE
		);
		assertEquals(0.0, afterFourPeriods, EPSILON);
	}

	@Test
	void ratioCompatibilityWrapperPreservesResidualBelowPreciseSpeed() {
		double recoveredRatio = AccuracyMath.updateAccuracyRatio(
				PROFILE.groundCapRatio(),
				0.0,
				false,
				PROFILE.naturalMovementRecoverySeconds(),
				PROFILE
		);

		assertTrue(recoveredRatio > PROFILE.preciseRatio());
		assertEquals(
				0.1,
				AccuracyMath.movementScaleFromAccuracyRatio(recoveredRatio, PROFILE),
				EPSILON
		);
	}

	@Test
	void counterStopUsesFasterTailAndNeverRunsBelowInstantFloor() {
		double natural = AccuracyMath.updateRecoveryScale(1.0, 0.0, false, 0.05, PROFILE);
		double counter = AccuracyMath.updateRecoveryScale(1.0, 0.0, true, 0.05, PROFILE);
		assertEquals(
				Math.pow(10.0, -0.05 / PROFILE.naturalMovementRecoverySeconds()),
				natural,
				EPSILON
		);
		assertEquals(
				Math.pow(10.0, -0.05 / PROFILE.counterStopRecoverySeconds()),
				counter,
				EPSILON
		);
		assertTrue(counter < natural);
		assertEquals(
				0.7,
				AccuracyMath.updateRecoveryScale(1.0, 0.7, true, 10.0, PROFILE),
				EPSILON
		);
		assertEquals(
				0.8,
				AccuracyMath.updateRecoveryScale(0.4, 0.8, true, 10.0, PROFILE),
				EPSILON
		);
	}

	@Test
	void movementScaleAndDiagnosticRatioRoundTrip() {
		for (double movementScale : new double[]{0.01, 0.1, 0.5, 1.0}) {
			double ratio = AccuracyMath.accuracyRatioFromMovementScale(
					movementScale,
					PROFILE
			);
			assertEquals(
					movementScale,
					AccuracyMath.movementScaleFromAccuracyRatio(ratio, PROFILE),
					ROUND_TRIP_EPSILON
			);
		}
		assertEquals(0.0, AccuracyMath.accuracyRatioFromMovementScale(0.0, PROFILE));
	}

	@Test
	void accuracyRatioStateAndTargetAreCapped() {
		assertEquals(
				PROFILE.groundCapRatio(),
				AccuracyMath.updateAccuracyRatio(2.0, 2.0, false, 0.0, PROFILE),
				EPSILON
		);
		assertEquals(
				0.5,
				AccuracyMath.updateAccuracyRatio(2.0, 0.5, false, 10.0, PROFILE),
				EPSILON
		);
	}

	@Test
	void sneakingScaleIsLinearAndCombinesWithResidualScale() {
		double stableSneakSpeed = PROFILE.referenceSpeed()
				* PROFILE.sneakingReferenceSpeedRatio();
		assertEquals(0.0, AccuracyMath.sneakingMovementScale(0.0, PROFILE), EPSILON);
		assertEquals(
				PROFILE.sneakingMaxMovementScale() * 0.5,
				AccuracyMath.sneakingMovementScale(stableSneakSpeed * 0.5, PROFILE),
				EPSILON
		);
		assertEquals(
				PROFILE.sneakingMaxMovementScale(),
				AccuracyMath.sneakingMovementScale(stableSneakSpeed, PROFILE),
				EPSILON
		);
		assertEquals(
				PROFILE.sneakingMaxMovementScale(),
				AccuracyMath.instantFloorScale(stableSneakSpeed, true, PROFILE),
				EPSILON
		);
		assertEquals(
				0.0,
				AccuracyMath.instantFloorScale(stableSneakSpeed, false, PROFILE),
				EPSILON
		);
		assertEquals(
				PROFILE.sneakingMaxMovementScale(),
				AccuracyMath.effectiveMovementScale(
						stableSneakSpeed,
						PROFILE.sneakingReferenceSpeedRatio(),
						true,
						PROFILE
				),
				EPSILON
		);

		double residualScale = AccuracyMath.movementScaleFromAccuracyRatio(0.8, PROFILE);
		assertEquals(
				residualScale,
				AccuracyMath.effectiveMovementScale(stableSneakSpeed, 0.8, true, PROFILE),
				EPSILON
		);
	}

	@Test
	void verticalAirScaleUsesSquareRootShapeAndCap() {
		assertEquals(0.0, AccuracyMath.verticalAirScale(0.0, PROFILE), EPSILON);
		assertEquals(0.0, AccuracyMath.verticalAirScale(0.0625, PROFILE), EPSILON);
		assertEquals(1.0, AccuracyMath.verticalAirScale(1.0, PROFILE), EPSILON);
		assertEquals(1.0, AccuracyMath.verticalAirScale(-1.0, PROFILE), EPSILON);
		assertEquals(2.0, AccuracyMath.verticalAirScale(6.25, PROFILE), EPSILON);
	}

	@Test
	void liveAirSlopeAlwaysIncludesBasePenalty() {
		assertEquals(PROFILE.airBaseSlope(), AccuracyMath.liveAirSlope(0.0, PROFILE), EPSILON);
		assertEquals(
				PROFILE.airBaseSlope() + PROFILE.verticalAirBaseSlope(),
				AccuracyMath.liveAirSlope(1.0, PROFILE),
				EPSILON
		);
	}

	@Test
	void landingRecoveryUsesBaseTenDecay() {
		double previous = 0.4;
		assertEquals(
				0.04,
				AccuracyMath.decayAirState(previous, PROFILE.landingRecoverySeconds(), PROFILE),
				EPSILON
		);
		assertEquals(previous, AccuracyMath.decayAirState(previous, 0.0, PROFILE), EPSILON);
	}

	@Test
	void airborneStateNeverDropsBelowCurrentLivePenalty() {
		double live = AccuracyMath.liveAirSlope(1.0, PROFILE);
		assertEquals(
				0.5,
				AccuracyMath.updateAirState(0.5, true, 1.0, 0.0, PROFILE),
				EPSILON
		);
		assertEquals(
				live,
				AccuracyMath.updateAirState(0.5, true, 1.0, 10.0, PROFILE),
				EPSILON
		);
	}

	@Test
	void totalSlopeAddsComponentsThenCaps() {
		assertEquals(0.3, AccuracyMath.totalSlope(0.1, 0.2, PROFILE), EPSILON);
		assertEquals(
				PROFILE.totalSlopeCap(),
				AccuracyMath.totalSlope(0.4, 0.4, PROFILE),
				EPSILON
		);
		assertEquals(
				Math.atan(PROFILE.totalSlopeCap()),
				AccuracyMath.halfAngleRadians(PROFILE.totalSlopeCap()),
				EPSILON
		);
	}

	@Test
	void coherentComputationKeepsMovementAndAirComponentsSeparate() {
		AccuracyComputation computation = AccuracyMath.compute(
				0.95,
				0.0,
				1.0,
				true,
				0.0,
				0.05,
				PROFILE
		);

		assertEquals(1.0, computation.movementScale(), EPSILON);
		assertEquals(PROFILE.maxMovementSlope(), computation.movementSlope(), EPSILON);
		assertEquals(1.0, computation.verticalAirScale(), EPSILON);
		assertEquals(
				PROFILE.airBaseSlope() + PROFILE.verticalAirBaseSlope(),
				computation.airStateSlope(),
				EPSILON
		);
		assertEquals(
				PROFILE.maxMovementSlope()
						+ PROFILE.airBaseSlope()
						+ PROFILE.verticalAirBaseSlope(),
				computation.totalSlope(),
				EPSILON
		);
	}

	@Test
	void coherentComputationCanUseResidualAccuracyAndSneakingFloor() {
		AccuracyComputation residual = AccuracyMath.computeWithAccuracyRatio(
				0.0,
				0.0,
				0.0,
				false,
				0.0,
				0.05,
				PROFILE.groundCapRatio(),
				false,
				PROFILE
		);
		assertEquals(0.0, residual.horizontalSpeed(), EPSILON);
		assertEquals(1.0, residual.movementScale(), EPSILON);
		assertEquals(PROFILE.maxMovementSlope(), residual.movementSlope(), EPSILON);

		double stableSneakSpeed = PROFILE.referenceSpeed()
				* PROFILE.sneakingReferenceSpeedRatio();
		AccuracyComputation sneaking = AccuracyMath.computeWithAccuracyRatio(
				stableSneakSpeed,
				0.0,
				0.0,
				false,
				0.0,
				0.05,
				PROFILE.sneakingReferenceSpeedRatio(),
				true,
				PROFILE
		);
		assertEquals(PROFILE.sneakingMaxMovementScale(), sneaking.movementScale(), EPSILON);
		assertEquals(
				PROFILE.maxMovementSlope() * PROFILE.sneakingMaxMovementScale(),
				sneaking.movementSlope(),
				EPSILON
		);

		AccuracyComputation scaleResolved = AccuracyMath.computeWithMovementScale(
				0.0,
				0.0,
				0.0,
				false,
				0.0,
				0.05,
				0.1,
				PROFILE
		);
		assertEquals(0.1, scaleResolved.movementScale(), EPSILON);
		assertEquals(PROFILE.maxMovementSlope() * 0.1, scaleResolved.totalSlope(), EPSILON);
	}

	@Test
	void rejectsImpossibleRuntimeInputs() {
		assertThrows(IllegalArgumentException.class, () -> AccuracyMath.movementScale(-0.01, PROFILE));
		assertThrows(
				IllegalArgumentException.class,
				() -> AccuracyMath.decayAirState(0.1, -0.05, PROFILE)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> AccuracyMath.horizontalSpeed(Double.NaN, 0.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> AccuracyMath.actualAccuracyRatio(-0.01, PROFILE)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> AccuracyMath.movementScaleFromAccuracyRatio(Double.NaN, PROFILE)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> AccuracyMath.sneakingMovementScale(-0.01, PROFILE)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> AccuracyMath.effectiveMovementScale(-0.01, 0.0, false, PROFILE)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> AccuracyMath.updateAccuracyRatio(-0.01, 0.0, false, 0.05, PROFILE)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> AccuracyMath.updateAccuracyRatio(0.0, -0.01, false, 0.05, PROFILE)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> AccuracyMath.updateAccuracyRatio(0.0, 0.0, false, -0.01, PROFILE)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> AccuracyMath.updateRecoveryScale(-0.01, 0.0, false, 0.05, PROFILE)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> AccuracyMath.updateRecoveryScale(0.0, 1.01, false, 0.05, PROFILE)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> AccuracyMath.accuracyRatioFromMovementScale(Double.NaN, PROFILE)
		);
	}
}
