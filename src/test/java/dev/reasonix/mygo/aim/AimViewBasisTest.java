package dev.reasonix.mygo.aim;

import dev.reasonix.mygo.accuracy.Direction3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AimViewBasisTest {
	private static final double EPSILON = 1.0e-12;

	@Test
	void followsMinecraftYawPitchCoordinatesAndScreenRight() {
		AimViewBasis south = AimViewBasis.fromMinecraftYawPitch(0.0, 0.0);
		assertDirection(south.forward(), 0.0, 0.0, 1.0);
		assertDirection(south.right(), -1.0, 0.0, 0.0);
		assertDirection(south.up(), 0.0, 1.0, 0.0);

		AimViewBasis west = AimViewBasis.fromMinecraftYawPitch(90.0, 0.0);
		assertDirection(west.forward(), -1.0, 0.0, 0.0);
		assertDirection(west.right(), 0.0, 0.0, -1.0);
		assertDirection(west.up(), 0.0, 1.0, 0.0);
	}

	@Test
	void exactVerticalViewsRemainOrthonormal() {
		AimViewBasis up = AimViewBasis.fromMinecraftYawPitch(37.0, -90.0);
		AimViewBasis down = AimViewBasis.fromMinecraftYawPitch(37.0, 90.0);

		assertDirection(up.forward(), 0.0, 1.0, 0.0);
		assertDirection(down.forward(), 0.0, -1.0, 0.0);
		assertOrthonormal(up);
		assertOrthonormal(down);
	}

	@Test
	void forwardAndRightFactoryNormalizesAndRemovesProjection() {
		AimViewBasis basis = AimViewBasis.fromForwardAndRight(
				new Direction3(0.0, 0.0, 2.0),
				new Direction3(-2.0, 0.0, 1.0)
		);

		assertDirection(basis.forward(), 0.0, 0.0, 1.0);
		assertDirection(basis.right(), -1.0, 0.0, 0.0);
		assertDirection(basis.up(), 0.0, 1.0, 0.0);
	}

	@Test
	void rejectsDegenerateNonFiniteAndMirroredBases() {
		Direction3 forward = new Direction3(0.0, 0.0, 1.0);
		Direction3 right = new Direction3(-1.0, 0.0, 0.0);

		assertThrows(
				IllegalArgumentException.class,
				() -> AimViewBasis.fromForwardAndRight(
						new Direction3(0.0, 0.0, 0.0),
						right
				)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> AimViewBasis.fromForwardAndRight(forward, forward)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> AimViewBasis.fromMinecraftYawPitch(Double.NaN, 0.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> AimViewBasis.fromMinecraftYawPitch(0.0, Double.POSITIVE_INFINITY)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> new AimViewBasis(
						forward,
						right,
						new Direction3(0.0, -1.0, 0.0)
				)
		);
	}

	private static void assertOrthonormal(AimViewBasis basis) {
		assertEquals(1.0, basis.forward().length(), EPSILON);
		assertEquals(1.0, basis.right().length(), EPSILON);
		assertEquals(1.0, basis.up().length(), EPSILON);
		assertEquals(0.0, basis.forward().dot(basis.right()), EPSILON);
		assertEquals(0.0, basis.forward().dot(basis.up()), EPSILON);
		assertEquals(0.0, basis.right().dot(basis.up()), EPSILON);
		assertEquals(basis.up(), basis.right().cross(basis.forward()).normalized());
	}

	private static void assertDirection(
			Direction3 actual,
			double expectedX,
			double expectedY,
			double expectedZ
	) {
		assertEquals(expectedX, actual.x(), EPSILON);
		assertEquals(expectedY, actual.y(), EPSILON);
		assertEquals(expectedZ, actual.z(), EPSILON);
	}
}
