package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ActionSettlementOutcome;
import dev.reasonix.mygo.protocol.ProtocolCapabilities;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.payload.SecondaryUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.SecondaryUseResultS2C;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientSecondaryUseStateTest {
	@Test
	void exactSettlementConsumesPendingOnce() {
		ClientSecondaryUseState state = new ClientSecondaryUseState();
		SecondaryUseAttemptC2S request = request(2L, 8L, 3L, 4L);
		state.remember(request);
		SecondaryUseResultS2C result = SecondaryUseResultS2C.technical(
				request,
				ActionSettlementOutcome.REJECTED_SNAPSHOT,
				3L
		);

		assertTrue(state.accept(result, runtime(3L, 4L)));
		assertFalse(state.accept(result.asReplay(), runtime(3L, 4L)));
		assertEquals(0, state.pendingCount());
	}

	@Test
	void rejectedMismatchDoesNotConsumeLegitimatePending() {
		ClientSecondaryUseState state = new ClientSecondaryUseState();
		SecondaryUseAttemptC2S request = request(0L, 7L, 1L, 2L);
		state.remember(request);
		SecondaryUseAttemptC2S wrongMove = request(0L, 8L, 1L, 2L);
		SecondaryUseResultS2C mismatch = SecondaryUseResultS2C.technical(
				wrongMove,
				ActionSettlementOutcome.REJECTED_SNAPSHOT,
				1L
		);

		assertFalse(state.accept(mismatch, runtime(1L, 2L)));
		assertEquals(1, state.pendingCount());
		assertTrue(state.accept(
				SecondaryUseResultS2C.technical(
						request,
						ActionSettlementOutcome.REJECTED_SNAPSHOT,
						1L
				),
				runtime(1L, 2L)
		));
	}

	@Test
	void authorityBoundaryDropsPending() {
		ClientSecondaryUseState state = new ClientSecondaryUseState();
		state.remember(request(0L, 1L, 1L, 1L));
		state.clearForAuthorityBoundary();
		assertEquals(0, state.pendingCount());
	}

	@Test
	void failedSendForgetsOnlyTheExactPendingRequest() {
		ClientSecondaryUseState state = new ClientSecondaryUseState();
		SecondaryUseAttemptC2S request = request(0L, 1L, 1L, 1L);
		state.remember(request);
		assertFalse(state.forget(request(0L, 2L, 1L, 1L)));
		assertEquals(1, state.pendingCount());
		assertTrue(state.forget(request));
		assertEquals(0, state.pendingCount());
	}

	private static SecondaryUseAttemptC2S request(
			long actionId,
			long moveSeq,
			long revision,
			long epoch
	) {
		return new SecondaryUseAttemptC2S(
				99L, actionId, moveSeq, revision, epoch, 0.0F, 0.0F
		);
	}

	private static ClientRuntimeState.Snapshot runtime(long revision, long epoch) {
		return new ClientRuntimeState.Snapshot(
				RuntimeMode.FULL,
				GameplayConfig.defaults(),
				ProtocolCapabilities.of(
						ActionCapability.SECONDARY_USE,
						ActionCapability.ACTION_AUTHORITY_SYNC
				),
				revision,
				epoch,
				99L,
				true
		);
	}
}
