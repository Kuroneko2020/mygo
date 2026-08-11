package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.protocol.ActionExecutionBranch;
import dev.reasonix.mygo.protocol.ActionSettlementOutcome;
import dev.reasonix.mygo.protocol.AimProbeFace;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeRegionStatus;
import dev.reasonix.mygo.protocol.PrimaryActionPhase;
import dev.reasonix.mygo.protocol.PrimaryMiningEndReason;
import dev.reasonix.mygo.protocol.PrimaryMiningLease;
import dev.reasonix.mygo.protocol.PrimaryMiningPhase;
import dev.reasonix.mygo.protocol.ProtocolLimits;
import dev.reasonix.mygo.protocol.payload.PrimaryActionAttemptC2S;
import dev.reasonix.mygo.protocol.payload.PrimaryActionResultS2C;
import dev.reasonix.mygo.protocol.payload.PrimaryMiningEndedS2C;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerPrimaryActionSessionTest {
	@Test
	void cachesOnlyTheExactOriginalRequest() {
		ServerPrimaryActionSession session = new ServerPrimaryActionSession();
		PrimaryActionAttemptC2S request = request(
				3L, 5L, 7L, 2L, PrimaryActionPhase.INITIAL_CLICK
		);
		PrimaryActionResultS2C result = PrimaryActionResultS2C.technical(
				request, ActionSettlementOutcome.REJECTED_SNAPSHOT, 4L
		);
		session.cacheTerminal(request, result);

		assertEquals(result, session.cached(request).orElseThrow());
		assertFalse(session.cached(request(
				3L, 6L, 7L, 2L, PrimaryActionPhase.INITIAL_CLICK
		)).isPresent());
		assertFalse(session.cached(request(
				3L, 5L, 7L, 2L, PrimaryActionPhase.HELD_MINING_ATTEMPT
		)).isPresent());
	}

	@Test
	void identityCannotBeReplacedAndBlockPermitNeedsLease() {
		ServerPrimaryActionSession session = new ServerPrimaryActionSession();
		PrimaryActionAttemptC2S request = request(
				0L, 1L, 1L, 1L, PrimaryActionPhase.INITIAL_CLICK
		);
		session.cacheTerminal(request, PrimaryActionResultS2C.technical(
				request, ActionSettlementOutcome.REJECTED_SNAPSHOT, 1L
		));
		assertThrows(IllegalStateException.class, () -> session.cacheTerminal(
				request,
				PrimaryActionResultS2C.technical(
						request, ActionSettlementOutcome.INTERNAL_ERROR, 1L
				)
		));
		assertThrows(IllegalArgumentException.class,
				() -> session.cacheTerminal(request, blockResult(request)));
	}

	@Test
	void heldAttemptCanPermitBlockButNeverAttackEntity() {
		ServerPrimaryActionSession session = new ServerPrimaryActionSession();
		PrimaryActionAttemptC2S held = request(
				0L, 1L, 1L, 1L, PrimaryActionPhase.HELD_MINING_ATTEMPT
		);
		PrimaryMiningLease lease = session.rememberPending(held, blockResult(held));
		assertEquals(PrimaryMiningPhase.PENDING_START, session.miningPhase());
		assertEquals(lease, session.pendingMining().orElseThrow());

		ServerPrimaryActionSession entitySession = new ServerPrimaryActionSession();
		assertThrows(IllegalArgumentException.class,
				() -> entitySession.cacheTerminal(held, entityResult(held)));
	}

	@Test
	void pendingPromotesOnceAndExactEndClearsIt() {
		ServerPrimaryActionSession session = new ServerPrimaryActionSession();
		PrimaryActionAttemptC2S request = request(
				4L, 2L, 3L, 4L, PrimaryActionPhase.HELD_MINING_ATTEMPT
		);
		PrimaryMiningLease lease = session.rememberPending(request, blockResult(request));

		PrimaryMiningLease wrong = new PrimaryMiningLease(
				lease.token(), lease.blockX() + 1, lease.blockY(), lease.blockZ(),
				lease.initialFace(), lease.sampledSlope(),
				lease.offsetX(), lease.offsetY()
		);
		assertFalse(session.activate(wrong));
		assertTrue(session.activate(lease));
		assertFalse(session.activate(lease));
		assertEquals(PrimaryMiningPhase.ACTIVE, session.miningPhase());

		PrimaryMiningEndedS2C wrongEnd = new PrimaryMiningEndedS2C(
				lease.token().sessionSeed(), lease.token().actionId(),
				lease.token().moveSeq(), lease.token().configRevision(),
				lease.token().authorityEpoch(), lease.blockX(), lease.blockY(),
				lease.blockZ(), AimProbeFace.DOWN,
				PrimaryMiningEndReason.CLIENT_ABORTED, 1
		);
		assertFalse(session.end(wrongEnd));
		assertTrue(session.end(PrimaryMiningEndedS2C.from(
				lease, PrimaryMiningEndReason.CLIENT_ABORTED, 1
		)));
		assertEquals(PrimaryMiningPhase.NONE, session.miningPhase());
	}

	@Test
	void pendingCanEndBeforeStartAndConflictingLeaseIsRejected() {
		ServerPrimaryActionSession session = new ServerPrimaryActionSession();
		PrimaryActionAttemptC2S first = request(
				0L, 1L, 1L, 1L, PrimaryActionPhase.INITIAL_CLICK
		);
		PrimaryMiningLease lease = session.rememberPending(first, blockResult(first));

		PrimaryActionAttemptC2S second = request(
				1L, 1L, 1L, 1L, PrimaryActionPhase.HELD_MINING_ATTEMPT
		);
		assertThrows(IllegalStateException.class,
				() -> session.rememberPending(second, blockResult(second)));

		assertTrue(session.end(PrimaryMiningEndedS2C.from(
				lease, PrimaryMiningEndReason.CLIENT_ABORTED, 1
		)));
		assertEquals(PrimaryMiningPhase.NONE, session.miningPhase());
		assertThrows(IllegalStateException.class,
				() -> session.rememberPending(first, blockResult(first)));
	}

	@Test
	void resultCacheIsBoundedAndClearDropsMiningState() {
		ServerPrimaryActionSession session = new ServerPrimaryActionSession();
		for (long actionId = 0L;
			 actionId < ProtocolLimits.ACTION_REPLAY_WINDOW + 1L;
			 actionId++) {
			PrimaryActionAttemptC2S request = request(
					actionId, 1L, 1L, 1L, PrimaryActionPhase.INITIAL_CLICK
			);
			session.cacheTerminal(request, PrimaryActionResultS2C.technical(
					request, ActionSettlementOutcome.REJECTED_SNAPSHOT, actionId + 1L
			));
		}
		assertEquals(ProtocolLimits.ACTION_REPLAY_WINDOW, session.cachedResultCount());
		assertFalse(session.cached(request(
				0L, 1L, 1L, 1L, PrimaryActionPhase.INITIAL_CLICK
		)).isPresent());

		PrimaryActionAttemptC2S mining = request(
				100L, 1L, 1L, 1L, PrimaryActionPhase.HELD_MINING_ATTEMPT
		);
		session.rememberPending(mining, blockResult(mining));
		session.clear();
		assertEquals(0, session.cachedResultCount());
		assertEquals(PrimaryMiningPhase.NONE, session.miningPhase());
	}

	private static PrimaryActionAttemptC2S request(
			long actionId,
			long moveSeq,
			long revision,
			long epoch,
			PrimaryActionPhase phase
	) {
		return new PrimaryActionAttemptC2S(
				99L, actionId, moveSeq, revision, epoch, phase, 0.0F, 0.0F
		);
	}

	private static PrimaryActionResultS2C blockResult(
			PrimaryActionAttemptC2S request
	) {
		return new PrimaryActionResultS2C(
				request.actionId(), request.moveSeq(), request.configRevision(),
				request.authorityEpoch(), ActionSettlementOutcome.AIM_ACCEPTED,
				false, request.actionId() + 1L, ActionExecutionBranch.BLOCK,
				0.2, 0.1, 0.0, 0.0, 0.0, 1.0,
				AimProbeHit.block(
						4, 5, 6, AimProbeFace.UP, 4.5, 6.0, 6.5,
						AimProbeRegionStatus.ACCEPTED
				)
		);
	}

	private static PrimaryActionResultS2C entityResult(
			PrimaryActionAttemptC2S request
	) {
		return new PrimaryActionResultS2C(
				request.actionId(), request.moveSeq(), request.configRevision(),
				request.authorityEpoch(), ActionSettlementOutcome.AIM_ACCEPTED,
				false, request.actionId() + 1L, ActionExecutionBranch.ENTITY,
				0.0, 0.0, 0.0, 0.0, 0.0, 1.0,
				AimProbeHit.entity(new UUID(1L, 2L), 0.0, 0.0, 1.0)
		);
	}
}
