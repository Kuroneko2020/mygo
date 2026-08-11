package dev.reasonix.mygo.protocol;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AimProbeHitTest {
	@Test
	void factoriesProduceValidatedFingerprints() {
		AimProbeHit none = AimProbeHit.none();
		assertEquals(AimProbeHitKind.NONE, none.kind());
		assertEquals(AimProbeFace.NONE, none.face());
		assertEquals(AimProbeRegionStatus.NOT_APPLICABLE, none.regionStatus());

		AimProbeHit miss = AimProbeHit.miss(1.25, -2.5, 3.75);
		assertEquals(AimProbeHitKind.MISS, miss.kind());
		assertEquals(1.25, miss.hitX());
		assertEquals(-2.5, miss.hitY());
		assertEquals(3.75, miss.hitZ());

		UUID uuid = UUID.fromString("12345678-90ab-cdef-1234-567890abcdef");
		AimProbeHit entity = AimProbeHit.entity(uuid, 4.0, 5.0, 6.0);
		assertEquals(AimProbeHitKind.ENTITY, entity.kind());
		assertEquals(uuid, entity.entityUuid());

		AimProbeHit block = AimProbeHit.block(
				1,
				2,
				3,
				AimProbeFace.NORTH,
				1.5,
				2.5,
				3.0,
				AimProbeRegionStatus.ACCEPTED
		);
		assertEquals(AimProbeHitKind.BLOCK, block.kind());
		assertEquals(AimProbeFace.NORTH, block.face());
		assertEquals(AimProbeRegionStatus.ACCEPTED, block.regionStatus());

		AimProbeHit border = AimProbeHit.worldBorder(
				7,
				8,
				9,
				AimProbeFace.WEST,
				7.0,
				8.5,
				9.5
		);
		assertEquals(AimProbeHitKind.WORLD_BORDER, border.kind());
		assertEquals(AimProbeRegionStatus.NOT_APPLICABLE, border.regionStatus());
		assertThrows(IllegalStateException.class, block::entityUuid);
	}

	@Test
	void constructorRejectsInvalidFacesRegionsAndCoordinates() {
		assertThrows(NullPointerException.class, () -> hit(
				null, AimProbeFace.NONE, AimProbeRegionStatus.NOT_APPLICABLE, 0.0, 0.0, 0.0
		));
		assertThrows(NullPointerException.class, () -> hit(
				AimProbeHitKind.MISS, null, AimProbeRegionStatus.NOT_APPLICABLE, 0.0, 0.0, 0.0
		));
		assertThrows(NullPointerException.class, () -> hit(
				AimProbeHitKind.MISS, AimProbeFace.NONE, null, 0.0, 0.0, 0.0
		));
		assertThrows(IllegalArgumentException.class, () -> hit(
				AimProbeHitKind.MISS, AimProbeFace.UP,
				AimProbeRegionStatus.NOT_APPLICABLE, 0.0, 0.0, 0.0
		));
		assertThrows(IllegalArgumentException.class, () -> hit(
				AimProbeHitKind.BLOCK, AimProbeFace.NONE,
				AimProbeRegionStatus.ACCEPTED, 0.0, 0.0, 0.0
		));
		assertThrows(IllegalArgumentException.class, () -> hit(
				AimProbeHitKind.WORLD_BORDER, AimProbeFace.NONE,
				AimProbeRegionStatus.NOT_APPLICABLE, 0.0, 0.0, 0.0
		));
		assertThrows(IllegalArgumentException.class, () -> hit(
				AimProbeHitKind.BLOCK, AimProbeFace.UP,
				AimProbeRegionStatus.NOT_APPLICABLE, 0.0, 0.0, 0.0
		));
		assertThrows(IllegalArgumentException.class, () -> hit(
				AimProbeHitKind.ENTITY, AimProbeFace.NONE,
				AimProbeRegionStatus.OUTSIDE, 0.0, 0.0, 0.0
		));
		assertThrows(IllegalArgumentException.class, () -> hit(
				AimProbeHitKind.MISS, AimProbeFace.NONE,
				AimProbeRegionStatus.NOT_APPLICABLE, Double.NaN, 0.0, 0.0
		));
		assertThrows(IllegalArgumentException.class, () -> hit(
				AimProbeHitKind.MISS, AimProbeFace.NONE,
				AimProbeRegionStatus.NOT_APPLICABLE, 0.0, Double.POSITIVE_INFINITY, 0.0
		));
		assertThrows(IllegalArgumentException.class, () -> hit(
				AimProbeHitKind.MISS, AimProbeFace.NONE,
				AimProbeRegionStatus.NOT_APPLICABLE, 0.0, 0.0, Double.NEGATIVE_INFINITY
		));
	}

	@Test
	void sameTargetIgnoresHitPositionButPreservesTargetIdentity() {
		assertTrue(AimProbeHit.none().sameTarget(AimProbeHit.none()));
		assertTrue(AimProbeHit.miss(1.0, 2.0, 3.0).sameTarget(
				AimProbeHit.miss(-10.0, -20.0, -30.0)
		));
		assertFalse(AimProbeHit.none().sameTarget(AimProbeHit.miss(0.0, 0.0, 0.0)));

		UUID firstUuid = UUID.fromString("12345678-90ab-cdef-1234-567890abcdef");
		UUID secondUuid = UUID.fromString("12345678-90ab-cdef-1234-567890abcdee");
		assertTrue(AimProbeHit.entity(firstUuid, 1.0, 2.0, 3.0).sameTarget(
				AimProbeHit.entity(firstUuid, 9.0, 8.0, 7.0)
		));
		assertFalse(AimProbeHit.entity(firstUuid, 1.0, 2.0, 3.0).sameTarget(
				AimProbeHit.entity(secondUuid, 1.0, 2.0, 3.0)
		));

		AimProbeHit accepted = AimProbeHit.block(
				4, 5, 6, AimProbeFace.EAST,
				5.0, 5.5, 6.5, AimProbeRegionStatus.ACCEPTED
		);
		AimProbeHit outside = AimProbeHit.block(
				4, 5, 6, AimProbeFace.EAST,
				5.0, 5.1, 6.1, AimProbeRegionStatus.OUTSIDE
		);
		assertTrue(accepted.sameTarget(outside));
		assertFalse(accepted.sameTarget(AimProbeHit.block(
				4, 5, 7, AimProbeFace.EAST,
				5.0, 5.5, 7.5, AimProbeRegionStatus.ACCEPTED
		)));
		assertFalse(accepted.sameTarget(AimProbeHit.block(
				4, 5, 6, AimProbeFace.WEST,
				4.0, 5.5, 6.5, AimProbeRegionStatus.ACCEPTED
		)));
		assertThrows(NullPointerException.class, () -> accepted.sameTarget(null));
	}

	private static AimProbeHit hit(
			AimProbeHitKind kind,
			AimProbeFace face,
			AimProbeRegionStatus regionStatus,
			double hitX,
			double hitY,
			double hitZ
	) {
		return new AimProbeHit(
				kind,
				1,
				2,
				3,
				face,
				4L,
				5L,
				hitX,
				hitY,
				hitZ,
				regionStatus
		);
	}
}
