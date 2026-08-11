package dev.reasonix.mygo.protocol;

import dev.reasonix.mygo.protocol.payload.PrimaryActionAttemptC2S;
import dev.reasonix.mygo.protocol.payload.PrimaryActionResultS2C;
import dev.reasonix.mygo.protocol.payload.PrimaryMiningEndedS2C;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrimaryMiningLeaseTest {
	@Test
	void factoryLocksExactIdentityTargetAndSample() {
		PrimaryActionAttemptC2S request = request(8L, PrimaryActionPhase.HELD_MINING_ATTEMPT);
		PrimaryActionResultS2C result = blockResult(request);
		PrimaryMiningLease lease = PrimaryMiningLease.from(request, result);

		assertEquals(ActionKind.PRIMARY_ACTION, lease.token().actionKind());
		assertEquals(request.sessionSeed(), lease.token().sessionSeed());
		assertEquals(8L, lease.token().actionId());
		assertEquals(4L, lease.token().moveSeq());
		assertEquals(10, lease.blockX());
		assertEquals(AimProbeFace.NORTH, lease.initialFace());
		assertEquals(0.25, lease.sampledSlope());
		assertEquals(0.1, lease.offsetX());

		PrimaryMiningEndedS2C exact = PrimaryMiningEndedS2C.from(
				lease, PrimaryMiningEndReason.BROKEN, 0
		);
		assertTrue(lease.matches(exact));
		assertFalse(lease.matches(new PrimaryMiningEndedS2C(
				exact.sessionSeed(), exact.actionId(), exact.moveSeq(),
				exact.configRevision(), exact.authorityEpoch(),
				exact.blockX(), exact.blockY(), exact.blockZ(), AimProbeFace.SOUTH,
				exact.reason(), exact.retryDelayTicks()
		)));
		assertFalse(lease.matches(new PrimaryMiningEndedS2C(
				exact.sessionSeed() + 1L, exact.actionId(), exact.moveSeq(),
				exact.configRevision(), exact.authorityEpoch(),
				exact.blockX(), exact.blockY(), exact.blockZ(), exact.initialFace(),
				exact.reason(), exact.retryDelayTicks()
		)));
	}

	@Test
	void constructorAndFactoryRejectNonMiningShapes() {
		AimToken secondary = new AimToken(
				1L, 0L, 0L, ActionKind.SECONDARY_USE, 1L, 1L
		);
		assertThrows(IllegalArgumentException.class, () -> new PrimaryMiningLease(
				secondary, 0, 0, 0, AimProbeFace.UP, 0.0, 0.0, 0.0
		));

		AimToken primary = new AimToken(
				1L, 0L, 0L, ActionKind.PRIMARY_ACTION, 1L, 1L
		);
		assertThrows(IllegalArgumentException.class, () -> new PrimaryMiningLease(
				primary, 0, 0, 0, AimProbeFace.NONE, 0.0, 0.0, 0.0
		));
		assertThrows(IllegalArgumentException.class, () -> new PrimaryMiningLease(
				primary, 0, 0, 0, AimProbeFace.UP, 0.1, 0.2, 0.0
		));

		PrimaryActionAttemptC2S request = request(0L, PrimaryActionPhase.INITIAL_CLICK);
		PrimaryActionResultS2C entity = new PrimaryActionResultS2C(
				0L, 4L, 2L, 3L, ActionSettlementOutcome.AIM_ACCEPTED,
				false, 1L, ActionExecutionBranch.ENTITY,
				0.0, 0.0, 0.0, 0.0, 0.0, 1.0,
				AimProbeHit.entity(UUID.randomUUID(), 0.0, 0.0, 1.0)
		);
		assertThrows(IllegalArgumentException.class,
				() -> PrimaryMiningLease.from(request, entity));
	}

	private static PrimaryActionAttemptC2S request(
			long actionId,
			PrimaryActionPhase phase
	) {
		return new PrimaryActionAttemptC2S(
				55L, actionId, 4L, 2L, 3L, phase, 10.0F, -5.0F
		);
	}

	private static PrimaryActionResultS2C blockResult(
			PrimaryActionAttemptC2S request
	) {
		return new PrimaryActionResultS2C(
				request.actionId(), request.moveSeq(), request.configRevision(),
				request.authorityEpoch(), ActionSettlementOutcome.AIM_ACCEPTED,
				false, request.actionId() + 1L, ActionExecutionBranch.BLOCK,
				0.25, 0.1, -0.1, 0.0, 0.0, 1.0,
				AimProbeHit.block(
						10, 20, 30, AimProbeFace.NORTH, 10.5, 20.5, 30.0,
						AimProbeRegionStatus.ACCEPTED
				)
		);
	}
}
