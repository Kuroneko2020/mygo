package dev.reasonix.mygo.aim;

import dev.reasonix.mygo.accuracy.Direction3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AimRayTest {
	private static final double EPSILON = 1.0e-12;

	@Test
	void normalizesDirectionAndEvaluatesNonNegativeDistances() {
		AimPoint3 origin = new AimPoint3(1.0, 2.0, 3.0);
		AimRay ray = new AimRay(origin, new Direction3(0.0, 0.0, 2.0));

		assertEquals(new Direction3(0.0, 0.0, 1.0), ray.direction());
		assertEquals(origin, ray.pointAt(0.0));
		AimPoint3 endpoint = ray.pointAt(4.0);
		assertEquals(1.0, endpoint.x(), EPSILON);
		assertEquals(2.0, endpoint.y(), EPSILON);
		assertEquals(7.0, endpoint.z(), EPSILON);
	}

	@Test
	void rejectsInvalidPointsDirectionsAndDistances() {
		AimPoint3 origin = new AimPoint3(0.0, 0.0, 0.0);
		AimRay ray = new AimRay(origin, new Direction3(1.0, 0.0, 0.0));

		assertThrows(
				IllegalArgumentException.class,
				() -> new AimPoint3(Double.NaN, 0.0, 0.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> new AimRay(origin, new Direction3(0.0, 0.0, 0.0))
		);
		assertThrows(IllegalArgumentException.class, () -> ray.pointAt(-0.01));
		assertThrows(
				IllegalArgumentException.class,
				() -> ray.pointAt(Double.POSITIVE_INFINITY)
		);
	}
}
