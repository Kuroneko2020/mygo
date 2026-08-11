package dev.reasonix.mygo.aim;

import dev.reasonix.mygo.accuracy.Direction3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AimDirectionRotationTest {
	private static final double EPSILON = 1.0e-12;

	@Test
	void identityRotationLeavesAnArbitraryDirectionUnchanged() {
		AimDirectionRotation rotation = AimDirectionRotation.between(
				new Direction3(0.0, 0.0, 1.0),
				new Direction3(0.0, 0.0, 1.0)
		);
		Direction3 original = new Direction3(2.0, -3.0, 4.0);

		assertEquals(original, rotation.apply(original));
	}

	@Test
	void mapsTheAuthoritativeForwardToTheHiddenDirection() {
		double inverseSqrtTwo = 1.0 / Math.sqrt(2.0);
		Direction3 source = new Direction3(0.0, 0.0, 1.0);
		Direction3 hidden = new Direction3(
				-inverseSqrtTwo,
				0.0,
				inverseSqrtTwo
		);
		AimDirectionRotation rotation = AimDirectionRotation.between(source, hidden);

		assertDirection(rotation.apply(source), hidden);
	}

	@Test
	void normalizesBothEndpointDirectionsBeforeBuildingTheRotation() {
		double inverseSqrtTwo = 1.0 / Math.sqrt(2.0);
		AimDirectionRotation rotation = AimDirectionRotation.between(
				new Direction3(0.0, 0.0, 2.0),
				new Direction3(-2.0, 0.0, 2.0)
		);

		assertDirection(
				rotation.sourceDirection(),
				new Direction3(0.0, 0.0, 1.0)
		);
		assertDirection(
				rotation.hiddenDirection(),
				new Direction3(-inverseSqrtTwo, 0.0, inverseSqrtTwo)
		);
		assertDirection(
				rotation.apply(rotation.sourceDirection()),
				rotation.hiddenDirection()
		);
	}

	@Test
	void preservesEachProjectileSpeedAndTheAnglesBetweenProjectiles() {
		double inverseSqrtTwo = 1.0 / Math.sqrt(2.0);
		AimDirectionRotation rotation = AimDirectionRotation.between(
				new Direction3(0.0, 0.0, 1.0),
				new Direction3(-inverseSqrtTwo, 0.0, inverseSqrtTwo)
		);
		Direction3 center = new Direction3(0.0, 0.0, 3.0);
		Direction3 left = new Direction3(-0.6, 0.0, 3.0);
		Direction3 right = new Direction3(0.6, 0.0, 3.0);
		Direction3 rotatedCenter = rotation.apply(center);
		Direction3 rotatedLeft = rotation.apply(left);
		Direction3 rotatedRight = rotation.apply(right);

		assertEquals(3.0, rotatedCenter.length(), EPSILON);
		assertEquals(Math.sqrt(9.36), rotatedLeft.length(), EPSILON);
		assertEquals(Math.sqrt(9.36), rotatedRight.length(), EPSILON);
		assertEquals(9.0, rotatedCenter.dot(rotatedLeft), EPSILON);
		assertEquals(9.0, rotatedCenter.dot(rotatedRight), EPSILON);
		assertEquals(8.64, rotatedLeft.dot(rotatedRight), EPSILON);
	}

	@Test
	void remainsStableCloseToAntiparallelWithoutGuessingTheExactAxis() {
		double delta = 1.5e-6;
		Direction3 source = new Direction3(0.0, 0.0, 1.0);
		Direction3 hidden = new Direction3(
				Math.sin(delta),
				0.0,
				-Math.cos(delta)
		);
		Direction3 original = new Direction3(2.0, -3.0, 4.0);
		AimDirectionRotation rotation = AimDirectionRotation.between(source, hidden);

		assertDirection(rotation.apply(source), hidden);
		assertEquals(original.length(), rotation.apply(original).length(), EPSILON);
	}

	@Test
	void leavesAZeroProjectileDirectionAtZero() {
		AimDirectionRotation rotation = AimDirectionRotation.between(
				new Direction3(0.0, 0.0, 1.0),
				new Direction3(1.0, 0.0, 1.0)
		);

		assertEquals(new Direction3(0.0, 0.0, 0.0), rotation.apply(
				new Direction3(0.0, 0.0, 0.0)
		));
	}

	@Test
	void rejectsUndefinedEndpointRotations() {
		Direction3 forward = new Direction3(0.0, 0.0, 1.0);

		assertThrows(
				IllegalArgumentException.class,
				() -> AimDirectionRotation.between(
						new Direction3(0.0, 0.0, 0.0),
						forward
				)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> AimDirectionRotation.between(
						forward,
						new Direction3(0.0, 0.0, 0.0)
				)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> AimDirectionRotation.between(
						forward,
						new Direction3(0.0, 0.0, -1.0)
				)
		);
	}

	private static void assertDirection(Direction3 actual, Direction3 expected) {
		assertEquals(expected.x(), actual.x(), EPSILON);
		assertEquals(expected.y(), actual.y(), EPSILON);
		assertEquals(expected.z(), actual.z(), EPSILON);
	}
}
