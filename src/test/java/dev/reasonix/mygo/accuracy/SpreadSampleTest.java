package dev.reasonix.mygo.accuracy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SpreadSampleTest {
	private static final double EPSILON = 1.0e-12;

	@Test
	void zeroSlopeStrictlyReturnsCenter() {
		assertSame(SpreadSample.ZERO, SpreadSample.fromUnitSamples(1.0, 0.75, 0.0));
		assertEquals(0.0, SpreadSample.ZERO.offsetX());
		assertEquals(0.0, SpreadSample.ZERO.offsetY());
	}

	@Test
	void samplesRadiusAndAngleInSlopeSpace() {
		SpreadSample right = SpreadSample.fromUnitSamples(1.0, 0.0, 2.0);
		assertEquals(2.0, right.offsetX(), EPSILON);
		assertEquals(0.0, right.offsetY(), EPSILON);

		SpreadSample up = SpreadSample.fromUnitSamples(0.5, 0.25, 2.0);
		assertEquals(0.0, up.offsetX(), EPSILON);
		assertEquals(1.0, up.offsetY(), EPSILON);
		assertEquals(1.0, up.radius(), EPSILON);
	}

	@Test
	void uniformRadiusInputProducesLockedCenterBias() {
		int sampleCount = 10_001;
		double radiusSum = 0.0;

		for (int index = 0; index < sampleCount; index++) {
			double radius01 = index / (double) (sampleCount - 1);
			radiusSum += SpreadSample.fromUnitSamples(radius01, 0.0, 1.0).radius();
		}

		assertEquals(0.5, radiusSum / sampleCount, 1.0e-4);
	}

	@Test
	void appliesOffsetWithoutChangingCameraBasis() {
		Direction3 forward = new Direction3(0.0, 0.0, 1.0);
		Direction3 right = new Direction3(1.0, 0.0, 0.0);
		Direction3 up = new Direction3(0.0, 1.0, 0.0);

		Direction3 direction = new SpreadSample(1.0, 0.0).apply(forward, right, up);
		double inverseSqrtTwo = 1.0 / Math.sqrt(2.0);

		assertEquals(inverseSqrtTwo, direction.x(), EPSILON);
		assertEquals(0.0, direction.y(), EPSILON);
		assertEquals(inverseSqrtTwo, direction.z(), EPSILON);
		assertEquals(1.0, direction.length(), EPSILON);
	}

	@Test
	void rejectsOutOfRangeSamples() {
		assertThrows(
				IllegalArgumentException.class,
				() -> SpreadSample.fromUnitSamples(-0.01, 0.0, 1.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> SpreadSample.fromUnitSamples(0.5, 1.01, 1.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> SpreadSample.fromUnitSamples(0.5, 0.5, Double.NaN)
		);
	}
}
