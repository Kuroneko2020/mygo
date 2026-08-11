package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.protocol.PrimaryMiningEndReason;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerMiningPredecessorStateTest {
	private static final long REVISION = 7L;
	private static final long EPOCH = 3L;

	@Test
	void busyDoesNotClaimAndExactEndAllowsOneRetry() {
		ServerMiningPredecessorState state = new ServerMiningPredecessorState();
		state.rememberMining(10L, REVISION, EPOCH);

		assertEquals(
				MiningPredecessorAdmission.REJECTED_BUSY,
				state.admit(11L, 10L, REVISION, EPOCH, 100L)
		);
		assertFalse(state.recordEnd(
				9L, REVISION, EPOCH, PrimaryMiningEndReason.BROKEN, 100L, 0
		));
		assertEquals(
				MiningPredecessorAdmission.REJECTED_BUSY,
				state.admit(11L, 10L, REVISION, EPOCH, 100L)
		);

		assertTrue(state.recordEnd(
				10L, REVISION, EPOCH, PrimaryMiningEndReason.BROKEN, 100L, 0
		));
		assertEquals(
				MiningPredecessorAdmission.REJECTED_BUSY,
				state.admit(11L, 10L, REVISION, EPOCH, 100L),
				"the already-settled BUSY request must remain a BUSY replay"
		);
		assertEquals(
				MiningPredecessorAdmission.CLAIMED,
				state.admit(12L, 10L, REVISION, EPOCH, 100L)
		);
		assertEquals(
				MiningPredecessorAdmission.REJECTED_MISMATCH,
				state.admit(13L, 10L, REVISION, EPOCH, 100L)
		);
	}

	@Test
	void rightClickActionIdsDoNotEvictWaitingPredecessor() {
		ServerMiningPredecessorState state = brokenPredecessor(5L, 40L, 0);
		long firstMiningSuccessorAfterSixtyFourOtherActions = 70L;

		assertEquals(
				MiningPredecessorAdmission.CLAIMED,
				state.admit(
						firstMiningSuccessorAfterSixtyFourOtherActions,
						5L,
						REVISION,
						EPOCH,
						40L
				)
		);
	}

	@Test
	void firstActionAfterBrokenClaimsBeforeAnyDownstreamOutcome() {
		ServerMiningPredecessorState state = brokenPredecessor(20L, 80L, 0);

		assertEquals(
				MiningPredecessorAdmission.CLAIMED,
				state.admit(21L, 20L, REVISION, EPOCH, 80L)
		);
		assertEquals(
				MiningPredecessorAdmission.REJECTED_MISMATCH,
				state.admit(22L, 20L, REVISION, EPOCH, 80L),
				"the predecessor stays claimed even when downstream resolution is BLOCK, MISS, or region rejection"
		);
	}

	@Test
	void sameRequestReplayIsIdempotentButDifferentActionCannotReuseClaim() {
		ServerMiningPredecessorState state = brokenPredecessor(30L, 120L, 0);

		assertEquals(
				MiningPredecessorAdmission.CLAIMED,
				state.admit(31L, 30L, REVISION, EPOCH, 120L)
		);
		assertEquals(
				MiningPredecessorAdmission.CLAIM_REPLAY,
				state.admit(31L, 30L, REVISION, EPOCH, 120L)
		);
		assertEquals(
				MiningPredecessorAdmission.REJECTED_MISMATCH,
				state.admit(32L, 30L, REVISION, EPOCH, 120L)
		);
	}

	@Test
	void retryAndMismatchDoNotClaimTheOldRecord() {
		ServerMiningPredecessorState state = brokenPredecessor(40L, 200L, 5);

		assertEquals(
				MiningPredecessorAdmission.REJECTED_RETRY,
				state.admit(41L, 40L, REVISION, EPOCH, 204L)
		);
		assertEquals(
				MiningPredecessorAdmission.REJECTED_MISMATCH,
				state.admit(42L, 40L, REVISION + 1L, EPOCH, 205L)
		);
		assertEquals(
				MiningPredecessorAdmission.CLAIMED,
				state.admit(43L, 40L, REVISION, EPOCH, 205L)
		);

		ServerMiningPredecessorState failed = new ServerMiningPredecessorState();
		failed.rememberMining(50L, REVISION, EPOCH);
		assertTrue(failed.recordEnd(
				50L,
				REVISION,
				EPOCH,
				PrimaryMiningEndReason.TARGET_LOST,
				300L,
				0
		));
		assertEquals(
				MiningPredecessorAdmission.REJECTED_RETRY,
				failed.admit(51L, 50L, REVISION, EPOCH, 999L)
		);
	}

	@Test
	void authorityBoundaryClearsBusyLatchAndTombstone() {
		ServerMiningPredecessorState state = new ServerMiningPredecessorState();
		state.rememberMining(60L, REVISION, EPOCH);
		assertEquals(
				MiningPredecessorAdmission.REJECTED_BUSY,
				state.admit(61L, 60L, REVISION, EPOCH, 400L)
		);

		state.clear();

		assertFalse(state.recordEnd(
				60L, REVISION, EPOCH, PrimaryMiningEndReason.BROKEN, 400L, 0
		));
		assertEquals(
				MiningPredecessorAdmission.REJECTED_MISMATCH,
				state.admit(62L, 60L, REVISION, EPOCH, 400L)
		);
	}

	private static ServerMiningPredecessorState brokenPredecessor(
			long actionId,
			long currentTick,
			int retryAfterTicks
	) {
		ServerMiningPredecessorState state = new ServerMiningPredecessorState();
		state.rememberMining(actionId, REVISION, EPOCH);
		assertTrue(state.recordEnd(
				actionId,
				REVISION,
				EPOCH,
				PrimaryMiningEndReason.BROKEN,
				currentTick,
				retryAfterTicks
		));
		return state;
	}
}
