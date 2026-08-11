package dev.reasonix.mygo.accuracy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class Direction3Test {
	private static final double EPSILON = 1.0e-12;

	@Test
	void exposesMinimalVectorAlgebraForSharedAimMath() {
		Direction3 first = new Direction3(1.0, 2.0, 3.0);
		Direction3 second = new Direction3(-4.0, 5.0, -6.0);

		assertEquals(-12.0, first.dot(second), EPSILON);
		assertEquals(
				new Direction3(-27.0, -6.0, 13.0),
				first.cross(second)
		);
		assertEquals(new Direction3(2.0, 4.0, 6.0), first.scale(2.0));
		assertEquals(new Direction3(5.0, -3.0, 9.0), first.subtract(second));
	}

	@Test
	void crossProductPreservesRightHandedCoordinateAlgebra() {
		Direction3 x = new Direction3(1.0, 0.0, 0.0);
		Direction3 y = new Direction3(0.0, 1.0, 0.0);
		Direction3 z = new Direction3(0.0, 0.0, 1.0);

		assertEquals(z, x.cross(y));
		assertEquals(x, y.cross(z));
		assertEquals(y, z.cross(x));
	}

	@Test
	void rejectsNonFiniteScale() {
		Direction3 direction = new Direction3(1.0, 0.0, 0.0);
		assertThrows(IllegalArgumentException.class, () -> direction.scale(Double.NaN));
		assertThrows(
				IllegalArgumentException.class,
				() -> direction.addScaled(direction, Double.POSITIVE_INFINITY)
		);
	}
}
