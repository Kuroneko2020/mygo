package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ActionExecutionBranch;
import dev.reasonix.mygo.protocol.ActionSettlementOutcome;
import dev.reasonix.mygo.protocol.AimProbeFace;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeRegionStatus;
import dev.reasonix.mygo.protocol.PrimaryActionPhase;
import dev.reasonix.mygo.protocol.PrimaryMiningEndReason;
import dev.reasonix.mygo.protocol.PrimaryMiningLease;
import dev.reasonix.mygo.protocol.PrimaryMiningPhase;
import dev.reasonix.mygo.protocol.ProtocolCapabilities;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.payload.PrimaryActionAttemptC2S;
import dev.reasonix.mygo.protocol.payload.PrimaryActionResultS2C;
import dev.reasonix.mygo.protocol.payload.PrimaryMiningEndedS2C;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientPrimaryActionStateTest {
	@Test
	void exactTerminalSettlementConsumesPendingOnce() {
		ClientPrimaryActionState state = new ClientPrimaryActionState();
		PrimaryActionAttemptC2S request = request(
				2L, 8L, 3L, 4L, PrimaryActionPhase.INITIAL_CLICK
		);
		state.remember(request);
		PrimaryActionResultS2C result = PrimaryActionResultS2C.technical(
				request, ActionSettlementOutcome.REJECTED_SNAPSHOT, 3L
		);

		assertTrue(state.accept(result, runtime(3L, 4L)));
		assertFalse(state.accept(result.asReplay(), runtime(3L, 4L)));
		assertEquals(0, state.pendingCount());
		assertEquals(PrimaryMiningPhase.NONE, state.miningPhase());
	}

	@Test
	void acceptedBlockMovesFromPermitToActiveAndEndsExactly() {
		ClientPrimaryActionState state = new ClientPrimaryActionState();
		PrimaryActionAttemptC2S request = request(
				3L, 9L, 5L, 6L, PrimaryActionPhase.HELD_MINING_ATTEMPT
		);
		state.remember(request);

		assertTrue(state.accept(blockResult(request), runtime(5L, 6L)));
		PrimaryMiningLease lease = state.pendingMining().orElseThrow();
		assertEquals(PrimaryMiningPhase.PENDING_START, state.miningPhase());
		assertFalse(state.activeMining().isPresent());

		assertTrue(state.activatePending(lease));
		assertFalse(state.activatePending(lease));
		assertEquals(PrimaryMiningPhase.ACTIVE, state.miningPhase());

		PrimaryMiningEndedS2C wrong = new PrimaryMiningEndedS2C(
				lease.token().sessionSeed(), lease.token().actionId(),
				lease.token().moveSeq(), lease.token().configRevision(),
				lease.token().authorityEpoch(), lease.blockX() + 1,
				lease.blockY(), lease.blockZ(), lease.initialFace(),
				PrimaryMiningEndReason.TARGET_LOST, 1
		);
		assertFalse(state.acceptEnd(wrong, runtime(5L, 6L)));
		assertEquals(PrimaryMiningPhase.ACTIVE, state.miningPhase());

		assertTrue(state.acceptEnd(
				PrimaryMiningEndedS2C.from(
						lease, PrimaryMiningEndReason.BROKEN, 0
				),
				runtime(5L, 6L)
		));
		assertEquals(PrimaryMiningPhase.NONE, state.miningPhase());
	}

	@Test
	void releaseBeforeStartCanClearOnlyTheExactPendingPermit() {
		ClientPrimaryActionState state = new ClientPrimaryActionState();
		PrimaryActionAttemptC2S request = request(
				0L, 1L, 1L, 1L, PrimaryActionPhase.INITIAL_CLICK
		);
		state.remember(request);
		assertTrue(state.accept(blockResult(request), runtime(1L, 1L)));
		PrimaryMiningLease pending = state.pendingMining().orElseThrow();

		PrimaryMiningLease wrong = new PrimaryMiningLease(
				pending.token(), pending.blockX() + 1, pending.blockY(), pending.blockZ(),
				pending.initialFace(), pending.sampledSlope(),
				pending.offsetX(), pending.offsetY()
		);
		assertFalse(state.clearPending(wrong));
		assertTrue(state.clearPending(pending));
		assertEquals(PrimaryMiningPhase.NONE, state.miningPhase());
	}

	@Test
	void mismatchedIdentityAndHeldEntityDoNotConsumePending() {
		ClientPrimaryActionState state = new ClientPrimaryActionState();
		PrimaryActionAttemptC2S held = request(
				0L, 7L, 1L, 2L, PrimaryActionPhase.HELD_MINING_ATTEMPT
		);
		state.remember(held);

		assertFalse(state.accept(entityResult(held), runtime(1L, 2L)));
		assertEquals(1, state.pendingCount());

		PrimaryActionAttemptC2S wrongMove = request(
				0L, 8L, 1L, 2L, PrimaryActionPhase.HELD_MINING_ATTEMPT
		);
		assertFalse(state.accept(
				PrimaryActionResultS2C.technical(
						wrongMove, ActionSettlementOutcome.REJECTED_SNAPSHOT, 1L
				),
				runtime(1L, 2L)
		));
		assertEquals(1, state.pendingCount());

		assertTrue(state.accept(
				PrimaryActionResultS2C.technical(
						held, ActionSettlementOutcome.REJECTED_SNAPSHOT, 1L
				),
				runtime(1L, 2L)
		));
	}

	@Test
	void capabilityAuthorityAndSessionSeedGateResults() {
		ClientPrimaryActionState state = new ClientPrimaryActionState();
		PrimaryActionAttemptC2S request = request(
				0L, 0L, 1L, 1L, PrimaryActionPhase.INITIAL_CLICK
		);
		state.remember(request);
		PrimaryActionResultS2C result = PrimaryActionResultS2C.technical(
				request, ActionSettlementOutcome.REJECTED_SNAPSHOT, 1L
		);

		assertFalse(state.accept(result, runtimeWithoutMining(1L, 1L)));
		assertFalse(state.accept(result, runtime(1L, 1L, 100L, true)));
		assertFalse(state.accept(result, runtime(1L, 1L, 99L, false)));
		assertEquals(1, state.pendingCount());
		assertTrue(state.accept(result, runtime(1L, 1L)));
	}

	@Test
	void failedSendAndAuthorityBoundaryClearOnlyOwnedState() {
		ClientPrimaryActionState state = new ClientPrimaryActionState();
		PrimaryActionAttemptC2S request = request(
				0L, 1L, 1L, 1L, PrimaryActionPhase.INITIAL_CLICK
		);
		state.remember(request);
		assertFalse(state.forget(request(
				0L, 2L, 1L, 1L, PrimaryActionPhase.INITIAL_CLICK
		)));
		assertTrue(state.forget(request));

		state.remember(request);
		assertTrue(state.accept(blockResult(request), runtime(1L, 1L)));
		state.clearForAuthorityBoundary();
		assertEquals(0, state.pendingCount());
		assertEquals(PrimaryMiningPhase.NONE, state.miningPhase());
	}

	@Test
	void exactTerminalBlockCanBeConsumedWithoutInstallingSecondPermit() {
		ClientPrimaryActionState state = new ClientPrimaryActionState();
		PrimaryActionAttemptC2S oldRequest = request(
				70L, 170L, 1L, 1L, PrimaryActionPhase.HELD_MINING_ATTEMPT
		);
		state.remember(oldRequest);
		assertTrue(state.accept(blockResult(oldRequest), runtime(1L, 1L)));
		PrimaryMiningLease oldLease = state.pendingMining().orElseThrow();
		assertTrue(state.activatePending(oldLease));

		PrimaryActionAttemptC2S successor = request(
				71L, 171L, 1L, 1L, PrimaryActionPhase.HELD_MINING_ATTEMPT
		);
		state.remember(successor);
		PrimaryActionResultS2C accepted = blockResult(successor);
		assertFalse(state.accept(accepted, runtime(1L, 1L)));
		assertEquals(1, state.pendingCount());

		assertTrue(state.consumeWithoutPermit(accepted, runtime(1L, 1L)));
		assertEquals(0, state.pendingCount());
		assertEquals(oldLease, state.activeMining().orElseThrow());
		assertFalse(state.consumeWithoutPermit(accepted.asReplay(), runtime(1L, 1L)));
	}

	@Test
	void unsyncedTerminalConsumesOnlyTheSavedExactRequestWithoutPermit() {
		ClientPrimaryActionState state = new ClientPrimaryActionState();
		PrimaryActionAttemptC2S sent = request(
				80L, 180L, 2L, 3L, PrimaryActionPhase.HELD_MINING_ATTEMPT
		);
		PrimaryActionAttemptC2S wrong = request(
				81L, 181L, 2L, 3L, PrimaryActionPhase.HELD_MINING_ATTEMPT
		);
		state.remember(sent);
		PrimaryActionResultS2C terminal = blockResult(sent);

		assertFalse(state.consumeUnsyncedTerminal(terminal, wrong));
		assertEquals(1, state.pendingCount());
		assertTrue(state.consumeUnsyncedTerminal(terminal, sent));
		assertEquals(0, state.pendingCount());
		assertEquals(PrimaryMiningPhase.NONE, state.miningPhase());
		assertFalse(state.consumeUnsyncedTerminal(terminal.asReplay(), sent));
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

	private static ClientRuntimeState.Snapshot runtime(long revision, long epoch) {
		return runtime(revision, epoch, 99L, true);
	}

	private static ClientRuntimeState.Snapshot runtime(
			long revision,
			long epoch,
			long sessionSeed,
			boolean authorityReady
	) {
		return new ClientRuntimeState.Snapshot(
				RuntimeMode.FULL,
				GameplayConfig.defaults(),
				ProtocolCapabilities.of(
						ActionCapability.PRIMARY_ATTACK,
						ActionCapability.MINING,
						ActionCapability.ACTION_AUTHORITY_SYNC
				),
				revision,
				epoch,
				sessionSeed,
				authorityReady
		);
	}

	private static ClientRuntimeState.Snapshot runtimeWithoutMining(
			long revision,
			long epoch
	) {
		return new ClientRuntimeState.Snapshot(
				RuntimeMode.FULL,
				GameplayConfig.defaults(),
				ProtocolCapabilities.of(
						ActionCapability.PRIMARY_ATTACK,
						ActionCapability.ACTION_AUTHORITY_SYNC
				),
				revision,
				epoch,
				99L,
				true
		);
	}
}
