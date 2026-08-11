package dev.reasonix.mygo.client.feedback;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SignedAimProjectionTest {
	private static final double EPSILON = 1.0e-12;

	@Test
	void zeroOffsetProjectsToGuiCenter() {
		assertEquals(
				new SignedAimProjection.GuiPoint(160.0, 90.0),
				SignedAimProjection.project(0.0, 0.0, 1.0, 1.0, 320, 180)
		);
		assertEquals(
				new SignedAimProjection.GuiPoint(160.5, 90.5),
				SignedAimProjection.project(0.0, 0.0, 1.0, 1.0, 321, 181)
		);
	}

	@Test
	void positiveXMovesRightAndPositiveYMovesUp() {
		SignedAimProjection.GuiPoint positive = SignedAimProjection.project(
				0.25,
				0.25,
				1.0,
				2.0,
				320,
				180
		);
		assertEquals(200.0, positive.x(), EPSILON);
		assertEquals(45.0, positive.y(), EPSILON);

		SignedAimProjection.GuiPoint negative = SignedAimProjection.project(
				-0.25,
				-0.25,
				1.0,
				2.0,
				320,
				180
		);
		assertEquals(120.0, negative.x(), EPSILON);
		assertEquals(135.0, negative.y(), EPSILON);
	}

	@Test
	void rejectsInvalidOffsetsProjectionAndGuiDimensions() {
		assertThrows(
				IllegalArgumentException.class,
				() -> SignedAimProjection.project(Double.NaN, 0.0, 1.0, 1.0, 320, 180)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> SignedAimProjection.project(0.0, Double.POSITIVE_INFINITY, 1.0, 1.0, 320, 180)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> SignedAimProjection.project(0.0, 0.0, 0.0, 1.0, 320, 180)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> SignedAimProjection.project(0.0, 0.0, 1.0, -1.0, 320, 180)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> SignedAimProjection.project(0.0, 0.0, 1.0, 1.0, 0, 180)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> SignedAimProjection.project(0.0, 0.0, 1.0, 1.0, 320, -1)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> SignedAimProjection.project(Double.MAX_VALUE, 0.0, 2.0, 1.0, 320, 180)
		);
	}
}
