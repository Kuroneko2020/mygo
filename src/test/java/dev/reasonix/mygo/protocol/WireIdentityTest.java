package dev.reasonix.mygo.protocol;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WireIdentityTest {
	@Test
	void actionKindsAndCapabilitiesHaveUniqueStableWireIdentities() {
		long actionKindIds = Arrays.stream(ActionKind.values())
				.mapToInt(ActionKind::wireId)
				.distinct()
				.count();
		long capabilityMasks = Arrays.stream(ActionCapability.values())
				.mapToLong(ActionCapability::mask)
				.distinct()
				.count();
		assertEquals(ActionKind.values().length, actionKindIds);
		assertEquals(ActionCapability.values().length, capabilityMasks);
		assertEquals(1L << 11, ActionCapability.TRIDENT_RELEASE.mask());
	}

	@Test
	void aimProbeEnumsHaveExplicitStableWireIds() {
		assertWireIds(
				new int[] {0, 1, 2, 3, 4, 5, 6},
				Arrays.stream(AimProbeFace.values()).mapToInt(AimProbeFace::wireId).toArray()
		);
		assertWireIds(
				new int[] {0, 1, 2, 3, 4},
				Arrays.stream(AimProbeHitKind.values()).mapToInt(AimProbeHitKind::wireId).toArray()
		);
		assertWireIds(
				new int[] {0, 1, 2, 3},
				Arrays.stream(AimProbeRegionStatus.values())
						.mapToInt(AimProbeRegionStatus::wireId)
						.toArray()
		);
		assertWireIds(
				new int[] {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10},
				Arrays.stream(AimProbeStatus.values()).mapToInt(AimProbeStatus::wireId).toArray()
		);

		for (AimProbeFace value : AimProbeFace.values()) {
			assertEquals(value, AimProbeFace.fromWireId(value.wireId()));
		}
		for (AimProbeHitKind value : AimProbeHitKind.values()) {
			assertEquals(value, AimProbeHitKind.fromWireId(value.wireId()));
		}
		for (AimProbeRegionStatus value : AimProbeRegionStatus.values()) {
			assertEquals(value, AimProbeRegionStatus.fromWireId(value.wireId()));
		}
		for (AimProbeStatus value : AimProbeStatus.values()) {
			assertEquals(value, AimProbeStatus.fromWireId(value.wireId()));
		}

		assertThrows(IllegalArgumentException.class, () -> AimProbeFace.fromWireId(-1));
		assertThrows(IllegalArgumentException.class, () -> AimProbeFace.fromWireId(7));
		assertThrows(IllegalArgumentException.class, () -> AimProbeHitKind.fromWireId(-1));
		assertThrows(IllegalArgumentException.class, () -> AimProbeHitKind.fromWireId(5));
		assertThrows(IllegalArgumentException.class, () -> AimProbeRegionStatus.fromWireId(-1));
		assertThrows(IllegalArgumentException.class, () -> AimProbeRegionStatus.fromWireId(4));
		assertThrows(IllegalArgumentException.class, () -> AimProbeStatus.fromWireId(-1));
		assertThrows(IllegalArgumentException.class, () -> AimProbeStatus.fromWireId(11));
	}

	private static void assertWireIds(int[] expected, int[] actual) {
		assertEquals(expected.length, Arrays.stream(actual).distinct().count());
		org.junit.jupiter.api.Assertions.assertArrayEquals(expected, actual);
	}
}
