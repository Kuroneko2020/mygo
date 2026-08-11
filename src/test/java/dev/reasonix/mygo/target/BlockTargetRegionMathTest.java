package dev.reasonix.mygo.target;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BlockTargetRegionMathTest {
	private static final double EPSILON = 1.0e-12;

	@Test
	void totalSlopeMapsGroundMaximumAndAirOverflowToFullPressure() {
		assertEquals(0.0, BlockTargetRegionMath.inaccuracyScale(0.0, 0.25), EPSILON);
		assertEquals(0.5, BlockTargetRegionMath.inaccuracyScale(0.125, 0.25), EPSILON);
		assertEquals(1.0, BlockTargetRegionMath.inaccuracyScale(0.25, 0.25), EPSILON);
		assertEquals(1.0, BlockTargetRegionMath.inaccuracyScale(0.5, 0.25), EPSILON);
		assertEquals(0.0, BlockTargetRegionMath.inaccuracyScale(0.0, 0.0), EPSILON);
		assertEquals(1.0, BlockTargetRegionMath.inaccuracyScale(0.1, 0.0), EPSILON);
	}

	@Test
	void offAlwaysUsesTheCompleteRegion() {
		assertEquals(
				1.0,
				BlockTargetRegionMath.sideLengthRatio(
						BlockTargetRegionMode.OFF,
						1.0,
						0.5
				),
				EPSILON
		);
	}

	@Test
	void dynamicRegionShrinksLinearlyWithInaccuracyScale() {
		double minimum = BlockTargetRegionMath.DEFAULT_DYNAMIC_MINIMUM_SIDE_LENGTH_RATIO;

		assertEquals(
				1.0,
				BlockTargetRegionMath.sideLengthRatio(
						BlockTargetRegionMode.DYNAMIC,
						0.0,
						minimum
				),
				EPSILON
		);
		assertEquals(
				0.70,
				BlockTargetRegionMath.sideLengthRatio(
						BlockTargetRegionMode.DYNAMIC,
						0.5,
						minimum
				),
				EPSILON
		);
		assertEquals(
				minimum,
				BlockTargetRegionMath.sideLengthRatio(
						BlockTargetRegionMode.DYNAMIC,
						1.0,
						minimum
				),
				EPSILON
		);
		assertEquals(0.16, BlockTargetRegionMath.areaRatio(minimum), EPSILON);
	}

	@Test
	void fixedRatioIsASideLengthAndNotAnArea() {
		double sideLengthRatio = BlockTargetRegionMath.sideLengthRatio(
				BlockTargetRegionMode.FIXED,
				0.0,
				BlockTargetRegionMath.DEFAULT_FIXED_SIDE_LENGTH_RATIO
		);

		assertEquals(0.5, sideLengthRatio, EPSILON);
		assertEquals(0.25, BlockTargetRegionMath.areaRatio(sideLengthRatio), EPSILON);
		assertEquals(0.25, BlockTargetRegionMath.centeredInset(sideLengthRatio), EPSILON);
	}

	@Test
	void configuredFullSizeKeepsEveryModeAtFullSize() {
		assertEquals(
				1.0,
				BlockTargetRegionMath.sideLengthRatio(
						BlockTargetRegionMode.DYNAMIC,
						0.75,
						1.0
				),
				EPSILON
		);
		assertEquals(
				1.0,
				BlockTargetRegionMath.sideLengthRatio(
						BlockTargetRegionMode.FIXED,
						0.75,
						1.0
				),
				EPSILON
		);
	}

	@Test
	void rejectsInvalidModeInaccuracyScaleAndSideLengthRatio() {
		assertThrows(
				IllegalArgumentException.class,
				() -> BlockTargetRegionMath.inaccuracyScale(-0.01, 0.25)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> BlockTargetRegionMath.inaccuracyScale(0.1, -0.01)
		);
		assertThrows(
				NullPointerException.class,
				() -> BlockTargetRegionMath.sideLengthRatio(null, 0.0, 0.65)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> BlockTargetRegionMath.sideLengthRatio(
						BlockTargetRegionMode.DYNAMIC,
						-0.01,
						0.65
				)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> BlockTargetRegionMath.sideLengthRatio(
						BlockTargetRegionMode.DYNAMIC,
						1.01,
						0.65
				)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> BlockTargetRegionMath.sideLengthRatio(
						BlockTargetRegionMode.DYNAMIC,
						Double.NaN,
						0.65
				)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> BlockTargetRegionMath.sideLengthRatio(
						BlockTargetRegionMode.FIXED,
						0.0,
						0.0
				)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> BlockTargetRegionMath.sideLengthRatio(
						BlockTargetRegionMode.FIXED,
						0.0,
						1.01
				)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> BlockTargetRegionMath.areaRatio(Double.POSITIVE_INFINITY)
		);
	}
}
