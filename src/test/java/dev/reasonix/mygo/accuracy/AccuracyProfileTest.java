package dev.reasonix.mygo.accuracy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AccuracyProfileTest {
	@Test
	void csStyleUsesLockedCsInspiredAndHandfeelValues() {
		AccuracyProfile profile = AccuracyProfile.csStyle(1.0, 1.0);

		assertEquals(0.34, profile.preciseRatio());
		assertEquals(0.36, profile.counterStopResetRatio());
		assertEquals(0.95, profile.groundCapRatio());
		assertEquals(0.25, profile.movementExponent());
		assertEquals(Math.tan(Math.toRadians(15.0)), profile.maxMovementSlope());
		assertEquals(15.0, Math.toDegrees(Math.atan(profile.maxMovementSlope())), 1.0e-12);
		assertEquals(0.14076, profile.airBaseSlope());
		assertEquals(0.10094, profile.verticalAirBaseSlope());
		assertEquals(2.0, profile.verticalAirScaleCap());
		assertEquals(0.51770, profile.totalSlopeCap());
		assertEquals(0.368, profile.landingRecoverySeconds());
		assertEquals(0.20, profile.naturalMovementRecoverySeconds());
		assertEquals(0.08, profile.counterStopRecoverySeconds());
		assertEquals(0.15, profile.sneakingMaxMovementScale());
		assertEquals(3.0 / 13.0, profile.sneakingReferenceSpeedRatio());
	}

	@Test
	void rejectsUnknownReferenceValues() {
		assertThrows(IllegalArgumentException.class, () -> AccuracyProfile.csStyle(0.0, 1.0));
		assertThrows(IllegalArgumentException.class, () -> AccuracyProfile.csStyle(1.0, 0.0));
		assertThrows(IllegalArgumentException.class, () -> AccuracyProfile.csStyle(Double.NaN, 1.0));
		assertThrows(IllegalArgumentException.class, () -> AccuracyProfile.csStyle(1.0, Double.POSITIVE_INFINITY));
	}

	@Test
	void rejectsInvalidRatioOrdering() {
		AccuracyProfile valid = AccuracyProfile.csStyle(1.0, 1.0);

		assertThrows(IllegalArgumentException.class, () -> copyWithRatios(valid, -0.01, 0.36, 0.95));
		assertThrows(IllegalArgumentException.class, () -> copyWithRatios(valid, 0.36, 0.36, 0.95));
		assertThrows(IllegalArgumentException.class, () -> copyWithRatios(valid, 0.34, 0.96, 0.95));
		assertThrows(IllegalArgumentException.class, () -> copyWithRatios(valid, 0.34, 0.96, 1.01));
	}

	@Test
	void rejectsNonFiniteOrNegativeTuningValues() {
		AccuracyProfile valid = AccuracyProfile.csStyle(1.0, 1.0);

		assertThrows(IllegalArgumentException.class, () -> new AccuracyProfile(
				valid.referenceSpeed(),
				valid.jumpVerticalReference(),
				valid.preciseRatio(),
				valid.counterStopResetRatio(),
				valid.groundCapRatio(),
				Double.NaN,
				valid.maxMovementSlope(),
				valid.airBaseSlope(),
				valid.verticalAirBaseSlope(),
				valid.verticalAirScaleCap(),
				valid.totalSlopeCap(),
				valid.landingRecoverySeconds()
		));
		assertThrows(IllegalArgumentException.class, () -> new AccuracyProfile(
				valid.referenceSpeed(),
				valid.jumpVerticalReference(),
				valid.preciseRatio(),
				valid.counterStopResetRatio(),
				valid.groundCapRatio(),
				valid.movementExponent(),
				-0.01,
				valid.airBaseSlope(),
				valid.verticalAirBaseSlope(),
				valid.verticalAirScaleCap(),
				valid.totalSlopeCap(),
				valid.landingRecoverySeconds()
		));
	}

	@Test
	void rejectsInvalidMovementRecoveryAndSneakingValues() {
		AccuracyProfile valid = AccuracyProfile.csStyle(1.0, 1.0);

		assertThrows(
				IllegalArgumentException.class,
				() -> copyWithMovementFeel(valid, 0.0, 0.08, 0.15, 3.0 / 13.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyWithMovementFeel(valid, Double.NaN, 0.08, 0.15, 3.0 / 13.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyWithMovementFeel(valid, 0.20, 0.0, 0.15, 3.0 / 13.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyWithMovementFeel(valid, 0.20, 0.21, 0.15, 3.0 / 13.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyWithMovementFeel(valid, 0.20, 0.08, -0.01, 3.0 / 13.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyWithMovementFeel(valid, 0.20, 0.08, 1.01, 3.0 / 13.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyWithMovementFeel(valid, 0.20, 0.08, 0.15, 0.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyWithMovementFeel(valid, 0.20, 0.08, 0.15, 0.96)
		);
	}

	private static AccuracyProfile copyWithRatios(
			AccuracyProfile profile,
			double preciseRatio,
			double resetRatio,
			double capRatio
	) {
		return new AccuracyProfile(
				profile.referenceSpeed(),
				profile.jumpVerticalReference(),
				preciseRatio,
				resetRatio,
				capRatio,
				profile.movementExponent(),
				profile.maxMovementSlope(),
				profile.airBaseSlope(),
				profile.verticalAirBaseSlope(),
				profile.verticalAirScaleCap(),
				profile.totalSlopeCap(),
				profile.landingRecoverySeconds()
		);
	}

	private static AccuracyProfile copyWithMovementFeel(
			AccuracyProfile profile,
			double naturalRecoverySeconds,
			double counterStopRecoverySeconds,
			double sneakingMaxMovementScale,
			double sneakingReferenceSpeedRatio
	) {
		return new AccuracyProfile(
				profile.referenceSpeed(),
				profile.jumpVerticalReference(),
				profile.preciseRatio(),
				profile.counterStopResetRatio(),
				profile.groundCapRatio(),
				profile.movementExponent(),
				profile.maxMovementSlope(),
				profile.airBaseSlope(),
				profile.verticalAirBaseSlope(),
				profile.verticalAirScaleCap(),
				profile.totalSlopeCap(),
				profile.landingRecoverySeconds(),
				naturalRecoverySeconds,
				counterStopRecoverySeconds,
				sneakingMaxMovementScale,
				sneakingReferenceSpeedRatio
		);
	}
}
