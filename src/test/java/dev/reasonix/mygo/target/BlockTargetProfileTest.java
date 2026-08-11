package dev.reasonix.mygo.target;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BlockTargetProfileTest {
	private static final double EPSILON = 1.0e-12;

	@Test
	void defaultsUseDynamicMinimumAtFullPressure() {
		BlockTargetProfile profile = BlockTargetProfile.defaults();

		assertEquals(BlockTargetRegionMode.DYNAMIC, profile.mode());
		assertEquals(1.0, profile.sideLengthRatio(0.0), EPSILON);
		assertEquals(0.40, profile.sideLengthRatio(1.0), EPSILON);
	}

	@Test
	void fixedProfileUsesItsFixedRatio() {
		BlockTargetProfile profile = new BlockTargetProfile(
				BlockTargetRegionMode.FIXED,
				0.65,
				0.5
		);

		assertEquals(0.5, profile.sideLengthRatio(0.0), EPSILON);
		assertEquals(0.5, profile.sideLengthRatio(1.0), EPSILON);
	}

	@Test
	void rejectsInvalidAuthoritativeParameters() {
		assertThrows(
				NullPointerException.class,
				() -> new BlockTargetProfile(null, 0.65, 0.5)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> new BlockTargetProfile(BlockTargetRegionMode.DYNAMIC, 0.0, 0.5)
		);
	}
}
