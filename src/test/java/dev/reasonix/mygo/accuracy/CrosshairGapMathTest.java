package dev.reasonix.mygo.accuracy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CrosshairGapMathTest {
	@Test
	void projectsSlopeWithBothAxesAndGuiDimensions() {
		assertEquals(
				new CrosshairGapMath.ProjectedGap(0, 0),
				CrosshairGapMath.project(0.0, 1.0, 1.0, 320, 180)
		);
		assertEquals(
				new CrosshairGapMath.ProjectedGap(40, 45),
				CrosshairGapMath.project(0.25, 1.0, 2.0, 320, 180)
		);
	}

	@Test
	void rejectsInvalidInputs() {
		assertThrows(
				IllegalArgumentException.class,
				() -> CrosshairGapMath.project(Double.NaN, 1.0, 1.0, 320, 180)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> CrosshairGapMath.project(0.1, 0.0, 1.0, 320, 180)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> CrosshairGapMath.project(0.1, 1.0, -1.0, 320, 180)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> CrosshairGapMath.project(0.1, 1.0, 1.0, -1, 180)
		);
	}
}
