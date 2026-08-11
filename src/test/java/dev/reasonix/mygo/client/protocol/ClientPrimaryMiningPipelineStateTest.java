package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.AimProbeFace;
import dev.reasonix.mygo.protocol.AimToken;
import dev.reasonix.mygo.protocol.PrimaryMiningEndReason;
import dev.reasonix.mygo.protocol.PrimaryMiningLease;
import org.junit.jupiter.api.Test;

import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.ArmResult.ALREADY_ARMED;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.ArmResult.ARMED;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.ArmResult.BLOCKED;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.ArmResult.IGNORED;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.CancelResult.SENT_RETAINED;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.CompletionCause.CREATIVE;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.CompletionCause.FAILED;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.CompletionCause.SURVIVAL_SUCCESS;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.CompletionCause.UNFINISHED_TARGET_SWITCH;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.EndResult.IGNORED_END;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.EndResult.PREDECESSOR_ENDED;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.EndResult.RETRY_AFTER_NEXT_TICK;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.ReserveResult.NOT_READY;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.ReserveResult.OCCUPIED;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.ReserveResult.RESERVED;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.ReserveResult.INVALID_IDENTITY;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.ResultDisposition.BUSY_WAIT;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.ResultDisposition.CANCELED_CONSUMED;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.ResultDisposition.FAIL_CLOSED;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.ResultDisposition.MATCHED_COMPLETED_SPECULATION;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.SendResult.SENT;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.SuccessorPhase.CANCELED_SENT;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.SuccessorPhase.NONE;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.SuccessorPhase.QUEUED;
import static dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState.SuccessorPhase.SENT_REQUEST;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientPrimaryMiningPipelineStateTest {
	@Test
	void survivalCompletionArmsOnceAndCannotDispatchOnCompletionTick() {
		ClientPrimaryMiningPipelineState state = new ClientPrimaryMiningPipelineState();
		PrimaryMiningLease predecessor = lease(10L, 2, 3, 4);
		ClientPrimaryMiningPipelineState.ActionIdentity successor = identity(11L);
		ClientPrimaryMiningPipelineState.MiningTarget target = target(2, 2, 4);

		assertEquals(ARMED, state.armCompletion(predecessor, SURVIVAL_SUCCESS));
		assertEquals(ALREADY_ARMED, state.armCompletion(predecessor, SURVIVAL_SUCCESS));
		assertFalse(state.dispatchReady());
		assertEquals(NOT_READY, state.reserveSuccessor(successor, target));

		state.advanceClientTick();
		assertTrue(state.dispatchReady());
		assertEquals(
				INVALID_IDENTITY,
				state.reserveSuccessor(
						successor,
						new ClientPrimaryMiningPipelineState.MiningTarget(
								2, 3, 4, AimProbeFace.NORTH
						)
				)
		);
		assertEquals(RESERVED, state.reserveSuccessor(successor, target));
		assertEquals(QUEUED, state.successorPhase());
		assertEquals(OCCUPIED, state.reserveSuccessor(identity(12L), target(2, 1, 4)));
	}

	@Test
	void creativeFailuresAndUnfinishedSwitchNeverArmPipeline() {
		PrimaryMiningLease predecessor = lease(10L, 2, 3, 4);
		for (ClientPrimaryMiningPipelineState.CompletionCause cause : new ClientPrimaryMiningPipelineState.CompletionCause[] {
				CREATIVE, FAILED, UNFINISHED_TARGET_SWITCH
		}) {
			ClientPrimaryMiningPipelineState state = new ClientPrimaryMiningPipelineState();
			assertEquals(IGNORED, state.armCompletion(predecessor, cause));
			state.advanceClientTick();
			assertFalse(state.dispatchReady());
			assertTrue(state.predecessor().isEmpty());
		}
	}

	@Test
	void oneRequestCanCoexistWithWaitingOrAlreadyEndedPredecessor() {
		PrimaryMiningLease predecessor = lease(20L, 4, 5, 6);

		ClientPrimaryMiningPipelineState waiting = armedAndAdvanced(predecessor);
		assertEquals(RESERVED, waiting.reserveSuccessor(identity(21L), target(4, 4, 6)));
		assertFalse(waiting.predecessorEnded());
		assertTrue(waiting.predecessor().isPresent());
		assertTrue(waiting.successorIdentity().isPresent());

		ClientPrimaryMiningPipelineState ended = new ClientPrimaryMiningPipelineState();
		assertEquals(ARMED, ended.armCompletion(predecessor, SURVIVAL_SUCCESS));
		assertEquals(PREDECESSOR_ENDED, ended.acceptEnd(broken(predecessor)));
		ended.advanceClientTick();
		assertEquals(RESERVED, ended.reserveSuccessor(identity(22L), target(4, 4, 6)));
		assertTrue(ended.predecessorEnded());
		assertEquals(OCCUPIED, ended.reserveSuccessor(identity(23L), target(4, 3, 6)));
	}

	@Test
	void cancelingSentRequestRetainsExactIdentityUntilTerminalResult() {
		PrimaryMiningLease predecessor = lease(30L, 6, 7, 8);
		ClientPrimaryMiningPipelineState state = armedAndAdvanced(predecessor);
		ClientPrimaryMiningPipelineState.ActionIdentity request = identity(31L);

		assertEquals(RESERVED, state.reserveSuccessor(request, target(6, 6, 8)));
		assertFalse(state.markSpeculativeStarted(request));
		assertEquals(SENT, state.markSent(request));
		assertFalse(state.markSpeculativeStarted(identity(32L)));
		assertTrue(state.markSpeculativeStarted(request));
		assertFalse(state.markSpeculativeStarted(request));
		assertEquals(SENT_RETAINED, state.cancelSuccessor(request));
		assertEquals(CANCELED_SENT, state.successorPhase());
		assertEquals(request, state.successorIdentity().orElseThrow());

		for (int tick = 0; tick < 20; tick++) {
			state.advanceClientTick();
			assertFalse(state.dispatchReady());
		}
		assertEquals(CANCELED_CONSUMED, state.acceptRejectedResult(request));
		assertEquals(NONE, state.successorPhase());
		assertTrue(state.successorIdentity().isEmpty());
	}

	@Test
	void forgettingUnsentReservationRestoresOneDispatchOpportunity() {
		PrimaryMiningLease predecessor = lease(37L, 7, 8, 9);
		ClientPrimaryMiningPipelineState state = armedAndAdvanced(predecessor);
		ClientPrimaryMiningPipelineState.ActionIdentity first = identity(38L);

		assertEquals(RESERVED, state.reserveSuccessor(first, target(7, 7, 9)));
		assertTrue(state.forgetUnsentSuccessor(first));
		assertEquals(NONE, state.successorPhase());
		assertTrue(state.dispatchReady());
		assertEquals(RESERVED, state.reserveSuccessor(identity(39L), target(7, 7, 9)));
	}

	@Test
	void releaseBeforeReservationSuppressesPipelineUntilExactEndThenClears() {
		PrimaryMiningLease predecessor = lease(39L, 7, 8, 9);
		ClientPrimaryMiningPipelineState state = armedAndAdvanced(predecessor);

		assertTrue(state.suppressUnreservedSuccessor(predecessor));
		for (int tick = 0; tick < 20; tick++) {
			state.advanceClientTick();
			assertFalse(state.dispatchReady());
		}
		assertEquals(PREDECESSOR_ENDED, state.acceptEnd(broken(predecessor)));
		assertCompletelyClear(state);
	}

	@Test
	void canceledSentIdentityClearsOnlyAfterBothResultAndEndInEitherOrder() {
		PrimaryMiningLease predecessor = lease(390L, 7, 8, 9);
		ClientPrimaryMiningPipelineState state = armedAndAdvanced(predecessor);
		ClientPrimaryMiningPipelineState.ActionIdentity request = identity(391L);
		assertEquals(RESERVED, state.reserveSuccessor(request, target(7, 7, 9)));
		assertEquals(SENT, state.markSent(request));
		assertEquals(SENT_RETAINED, state.cancelSuccessor(request));

		assertEquals(PREDECESSOR_ENDED, state.acceptEnd(broken(predecessor)));
		assertEquals(CANCELED_SENT, state.successorPhase());
		assertEquals(CANCELED_CONSUMED, state.acceptRejectedResult(request));
		assertCompletelyClear(state);
	}

	@Test
	void busyWaitNeverResendsAndOnlyExactEndReleasesOneRetry() {
		PrimaryMiningLease predecessor = lease(40L, 8, 9, 10);
		ClientPrimaryMiningPipelineState state = armedAndAdvanced(predecessor);
		ClientPrimaryMiningPipelineState.ActionIdentity first = identity(41L);

		assertEquals(RESERVED, state.reserveSuccessor(first, target(8, 8, 10)));
		assertEquals(SENT, state.markSent(first));
		assertEquals(BUSY_WAIT, state.acceptBusyResult(first));
		assertTrue(state.busyWaiting());
		assertEquals(NONE, state.successorPhase());

		for (int tick = 0; tick < 100; tick++) {
			state.advanceClientTick();
			assertFalse(state.dispatchReady());
			assertEquals(NOT_READY, state.reserveSuccessor(identity(42L), target(8, 8, 10)));
		}

		assertEquals(IGNORED_END, state.acceptEnd(broken(lease(40L, 80, 9, 10))));
		assertTrue(state.busyWaiting());
		assertEquals(RETRY_AFTER_NEXT_TICK, state.acceptEnd(broken(predecessor)));
		assertFalse(state.busyWaiting());
		assertEquals(NOT_READY, state.reserveSuccessor(identity(42L), target(8, 8, 10)));

		state.advanceClientTick();
		assertEquals(RESERVED, state.reserveSuccessor(identity(42L), target(8, 8, 10)));
		assertEquals(OCCUPIED, state.reserveSuccessor(identity(43L), target(8, 7, 10)));
		for (int tick = 0; tick < 20; tick++) {
			state.advanceClientTick();
			assertFalse(state.dispatchReady());
		}
	}

	@Test
	void acceptedBlockResultBeforeExactOldEndFailsClosed() {
		PrimaryMiningLease predecessor = lease(50L, 10, 11, 12);
		ClientPrimaryMiningPipelineState state = armedAndAdvanced(predecessor);
		ClientPrimaryMiningPipelineState.ActionIdentity request = identity(51L);
		PrimaryMiningLease successor = lease(51L, 10, 10, 12);

		assertEquals(RESERVED, state.reserveSuccessor(request, target(successor)));
		assertEquals(SENT, state.markSent(request));
		assertTrue(state.markSpeculativeStarted(request));
		assertEquals(FAIL_CLOSED, state.acceptBlockResult(request, successor));
		assertTrue(state.failedClosed());
		assertEquals(NONE, state.successorPhase());

		assertEquals(PREDECESSOR_ENDED, state.acceptEnd(broken(predecessor)));
		for (int tick = 0; tick < 20; tick++) {
			state.advanceClientTick();
			assertFalse(state.dispatchReady());
		}
	}

	@Test
	void speculativeInstantBreakCannotAdvancePastOneBlock() {
		PrimaryMiningLease predecessor = lease(60L, 12, 13, 14);
		ClientPrimaryMiningPipelineState state = armedAndAdvanced(predecessor);
		ClientPrimaryMiningPipelineState.ActionIdentity request = identity(61L);
		PrimaryMiningLease successor = lease(61L, 12, 12, 14);

		assertEquals(RESERVED, state.reserveSuccessor(request, target(successor)));
		assertEquals(SENT, state.markSent(request));
		assertTrue(state.markSpeculativeStarted(request));
		assertTrue(state.markSpeculativeCompleted(request));
		assertEquals(BLOCKED, state.armCompletion(successor, SURVIVAL_SUCCESS));

		assertEquals(PREDECESSOR_ENDED, state.acceptEnd(broken(predecessor)));
		assertEquals(
				MATCHED_COMPLETED_SPECULATION,
				state.acceptBlockResult(request, successor)
		);
		assertEquals(successor, state.predecessor().orElseThrow());
		assertFalse(state.predecessorEnded());

		for (int tick = 0; tick < 100; tick++) {
			state.advanceClientTick();
			assertFalse(state.dispatchReady());
		}
		assertEquals(RETRY_AFTER_NEXT_TICK, state.acceptEnd(broken(successor)));
		assertFalse(state.dispatchReady());
		state.advanceClientTick();
		assertTrue(state.dispatchReady());
		assertEquals(RESERVED, state.reserveSuccessor(identity(62L), target(12, 11, 14)));
	}

	@Test
	void authorityBoundaryAndSessionResetClearEveryIdentityAndLatch() {
		PrimaryMiningLease predecessor = lease(70L, 14, 15, 16);
		ClientPrimaryMiningPipelineState state = armedAndAdvanced(predecessor);
		ClientPrimaryMiningPipelineState.ActionIdentity request = identity(71L);
		assertEquals(RESERVED, state.reserveSuccessor(request, target(14, 14, 16)));
		assertEquals(SENT, state.markSent(request));
		assertEquals(BUSY_WAIT, state.acceptBusyResult(request));

		state.clearForAuthorityBoundary();
		assertCompletelyClear(state);

		assertEquals(ARMED, state.armCompletion(predecessor, SURVIVAL_SUCCESS));
		state.advanceClientTick();
		assertEquals(RESERVED, state.reserveSuccessor(request, target(14, 14, 16)));
		state.resetForSession();
		assertCompletelyClear(state);
	}

	private static ClientPrimaryMiningPipelineState armedAndAdvanced(
			PrimaryMiningLease predecessor
	) {
		ClientPrimaryMiningPipelineState state = new ClientPrimaryMiningPipelineState();
		assertEquals(ARMED, state.armCompletion(predecessor, SURVIVAL_SUCCESS));
		state.advanceClientTick();
		return state;
	}

	private static void assertCompletelyClear(ClientPrimaryMiningPipelineState state) {
		assertTrue(state.predecessor().isEmpty());
		assertFalse(state.predecessorEnded());
		assertEquals(NONE, state.successorPhase());
		assertTrue(state.successorIdentity().isEmpty());
		assertFalse(state.dispatchReady());
		assertFalse(state.busyWaiting());
		assertFalse(state.failedClosed());
	}

	private static ClientPrimaryMiningPipelineState.ActionIdentity identity(long actionId) {
		return new ClientPrimaryMiningPipelineState.ActionIdentity(
				99L, actionId, actionId + 100L, 3L, 4L
		);
	}

	private static ClientPrimaryMiningPipelineState.MiningTarget target(
			int x,
			int y,
			int z
	) {
		return new ClientPrimaryMiningPipelineState.MiningTarget(
				x, y, z, AimProbeFace.UP
		);
	}

	private static ClientPrimaryMiningPipelineState.MiningTarget target(
			PrimaryMiningLease lease
	) {
		return new ClientPrimaryMiningPipelineState.MiningTarget(
				lease.blockX(), lease.blockY(), lease.blockZ(), lease.initialFace()
		);
	}

	private static PrimaryMiningLease lease(long actionId, int x, int y, int z) {
		return new PrimaryMiningLease(
				new AimToken(
						99L, actionId, actionId + 100L,
						ActionKind.PRIMARY_ACTION, 3L, 4L
				),
				x, y, z, AimProbeFace.UP, 0.2, 0.1, 0.0
		);
	}

	private static ClientPrimaryMiningPipelineState.MiningEnd broken(
			PrimaryMiningLease lease
	) {
		return new ClientPrimaryMiningPipelineState.MiningEnd(
				lease, PrimaryMiningEndReason.BROKEN, 0
		);
	}
}
