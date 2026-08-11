package dev.reasonix.mygo.protocol;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DeterministicAimRandomTest {
	@Test
	void fixedVectorsFreezeCrossJvmResults() {
		assertVector(
				0L,
				0L,
				ActionKind.SECONDARY_USE,
				0x3FEE7E35646B8406L,
				0x3FE7F616171CCD31L
		);
		assertVector(
				0x0123456789ABCDEFL,
				42L,
				ActionKind.PRIMARY_ACTION,
				0x3FD4D1F28B637672L,
				0x3FC15C8B7FDE5334L
		);
		assertVector(
				-1L,
				Long.MAX_VALUE,
				ActionKind.PROJECTILE_USE,
				0x3FD9DE91E0557932L,
				0x3FEF29253B4A6E1AL
		);
	}

	@Test
	void everyInputDimensionChangesTheSample() {
		AimUnitSample base = DeterministicAimRandom.sample(10L, 20L, ActionKind.SECONDARY_USE);
		assertNotEquals(base, DeterministicAimRandom.sample(11L, 20L, ActionKind.SECONDARY_USE));
		assertNotEquals(base, DeterministicAimRandom.sample(10L, 21L, ActionKind.SECONDARY_USE));
		assertNotEquals(base, DeterministicAimRandom.sample(10L, 20L, ActionKind.PRIMARY_ACTION));
	}

	@Test
	void rejectsInvalidActionIdentity() {
		assertThrows(
				IllegalArgumentException.class,
				() -> DeterministicAimRandom.sample(0L, -1L, ActionKind.SECONDARY_USE)
		);
		assertThrows(
				NullPointerException.class,
				() -> DeterministicAimRandom.sample(0L, 0L, null)
		);
		assertThrows(IllegalArgumentException.class, () -> ActionKind.fromWireId(99));
	}

	private static void assertVector(
			long sessionSeed,
			long actionId,
			ActionKind actionKind,
			long expectedRadiusBits,
			long expectedAngleBits
	) {
		AimUnitSample sample = DeterministicAimRandom.sample(
				sessionSeed,
				actionId,
				actionKind
		);
		assertEquals(expectedRadiusBits, Double.doubleToRawLongBits(sample.radius01()));
		assertEquals(expectedAngleBits, Double.doubleToRawLongBits(sample.angle01()));
	}
}
