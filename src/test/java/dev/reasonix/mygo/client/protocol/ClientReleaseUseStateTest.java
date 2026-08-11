package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ProtocolCapabilities;
import dev.reasonix.mygo.protocol.ReleaseUseOutcome;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.payload.ReleaseUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.ReleaseUseResultS2C;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientReleaseUseStateTest {
	@Test
	void exactResultConsumesPendingOnceAndReplayCannotConsumeAgain() {
		ClientReleaseUseState state = new ClientReleaseUseState();
		ReleaseUseAttemptC2S request = request(7L, 11L, 3L, 4L);
		state.remember(request);
		ReleaseUseResultS2C result = technical(request);

		assertTrue(state.accept(result, runtime(3L, 4L, 99L)));
		assertFalse(state.accept(result.asReplay(), runtime(3L, 4L, 99L)));
		assertEquals(0, state.pendingCount());
	}

	@Test
	void everyIdentityMismatchLeavesTheLegitimatePendingRequest() {
		ClientReleaseUseState state = new ClientReleaseUseState();
		ReleaseUseAttemptC2S request = request(7L, 11L, 3L, 4L);
		state.remember(request);

		assertFalse(state.accept(technical(request(8L, 11L, 3L, 4L)), runtime(3L, 4L, 99L)));
		assertFalse(state.accept(technical(request(7L, 12L, 3L, 4L)), runtime(3L, 4L, 99L)));
		assertFalse(state.accept(technical(request(7L, 11L, 4L, 4L)), runtime(3L, 4L, 99L)));
		assertFalse(state.accept(technical(request(7L, 11L, 3L, 5L)), runtime(3L, 4L, 99L)));
		assertFalse(state.accept(technical(request), runtime(3L, 4L, 100L)));
		assertEquals(1, state.pendingCount());
		assertTrue(state.accept(technical(request), runtime(3L, 4L, 99L)));
	}

	@Test
	void failedSendForgetsOnlyTheExactPendingRequest() {
		ClientReleaseUseState state = new ClientReleaseUseState();
		ReleaseUseAttemptC2S request = request(7L, 11L, 3L, 4L);
		state.remember(request);

		assertFalse(state.forget(request(7L, 12L, 3L, 4L)));
		assertEquals(1, state.pendingCount());
		assertTrue(state.forget(request));
		assertEquals(0, state.pendingCount());
	}

	@Test
	void authorityBoundaryAndSessionResetClearPending() {
		ClientReleaseUseState state = new ClientReleaseUseState();
		state.remember(request(7L, 11L, 3L, 4L));
		state.clearForAuthorityBoundary();
		assertEquals(0, state.pendingCount());

		state.remember(request(8L, 12L, 3L, 4L));
		state.resetForSession();
		assertEquals(0, state.pendingCount());
	}

	@Test
	void resultRequiresFullReadyReleaseAuthority() {
		ClientReleaseUseState state = new ClientReleaseUseState();
		ReleaseUseAttemptC2S request = request(7L, 11L, 3L, 4L);
		state.remember(request);

		ClientRuntimeState.Snapshot missingRelease = new ClientRuntimeState.Snapshot(
				RuntimeMode.FULL, GameplayConfig.defaults(),
				ProtocolCapabilities.of(ActionCapability.ACTION_AUTHORITY_SYNC),
				3L, 4L, 99L, true
		);
		assertFalse(state.accept(technical(request), missingRelease));
		assertEquals(1, state.pendingCount());
	}

	private static ReleaseUseResultS2C technical(ReleaseUseAttemptC2S request) {
		return ReleaseUseResultS2C.technical(
				request, ReleaseUseOutcome.REJECTED_STATE, request.actionId() + 1L
		);
	}

	private static ReleaseUseAttemptC2S request(
			long actionId,
			long moveSeq,
			long revision,
			long epoch
	) {
		return new ReleaseUseAttemptC2S(
				99L, actionId, moveSeq, revision, epoch, 10.0F, 20.0F
		);
	}

	private static ClientRuntimeState.Snapshot runtime(
			long revision,
			long epoch,
			long seed
	) {
		return new ClientRuntimeState.Snapshot(
				RuntimeMode.FULL,
				GameplayConfig.defaults(),
				ProtocolCapabilities.of(
						ActionCapability.RELEASE_USE,
						ActionCapability.ACTION_AUTHORITY_SYNC
				),
				revision,
				epoch,
				seed,
				true
		);
	}
}
