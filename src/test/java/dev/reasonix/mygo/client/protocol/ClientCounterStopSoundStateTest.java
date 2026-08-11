package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ProtocolCapabilities;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.payload.CounterStopSuccessS2C;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientCounterStopSoundStateTest {
	@Test
	void acceptsOnlyStrictlyIncreasingSequenceForTheReadyAuthority() {
		ClientCounterStopSoundState state = new ClientCounterStopSoundState();
		ClientRuntimeState.Snapshot runtime = runtime(
				RuntimeMode.FULL, true, true, 3L, 4L
		);

		assertTrue(state.accept(new CounterStopSuccessS2C(3L, 4L, 0L), runtime));
		assertTrue(state.accept(new CounterStopSuccessS2C(3L, 4L, 2L), runtime));
		assertFalse(state.accept(new CounterStopSuccessS2C(3L, 4L, 2L), runtime));
		assertFalse(state.accept(new CounterStopSuccessS2C(3L, 4L, 1L), runtime));
	}

	@Test
	void rejectsStaleUnreadyOrUnnegotiatedEvents() {
		ClientCounterStopSoundState state = new ClientCounterStopSoundState();
		CounterStopSuccessS2C event = new CounterStopSuccessS2C(3L, 4L, 0L);

		assertFalse(state.accept(event, runtime(RuntimeMode.FULL, true, true, 2L, 4L)));
		assertFalse(state.accept(event, runtime(RuntimeMode.FULL, true, true, 3L, 5L)));
		assertFalse(state.accept(event, runtime(RuntimeMode.FULL, true, false, 3L, 4L)));
		assertFalse(state.accept(event, runtime(RuntimeMode.FULL, false, true, 3L, 4L)));
		assertFalse(state.accept(event, runtime(RuntimeMode.VISUAL_ONLY, true, true, 3L, 4L)));
		assertFalse(state.accept(event, runtime(RuntimeMode.DISABLED, true, true, 3L, 4L)));
	}

	@Test
	void boundaryAndSessionClearAllowSequenceZeroForReplacementAuthority() {
		ClientCounterStopSoundState state = new ClientCounterStopSoundState();
		assertTrue(state.accept(
				new CounterStopSuccessS2C(3L, 4L, 5L),
				runtime(RuntimeMode.FULL, true, true, 3L, 4L)
		));

		state.clearForAuthorityBoundary();
		assertTrue(state.accept(
				new CounterStopSuccessS2C(3L, 5L, 0L),
				runtime(RuntimeMode.FULL, true, true, 3L, 5L)
		));

		state.resetForSession();
		assertTrue(state.accept(
				new CounterStopSuccessS2C(7L, 1L, 0L),
				runtime(RuntimeMode.FULL, true, true, 7L, 1L)
		));
	}

	private static ClientRuntimeState.Snapshot runtime(
			RuntimeMode mode,
			boolean ready,
			boolean capability,
			long revision,
			long epoch
	) {
		return new ClientRuntimeState.Snapshot(
				mode,
				GameplayConfig.defaults(),
				capability
						? ProtocolCapabilities.of(ActionCapability.COUNTER_STOP_SOUND)
						: ProtocolCapabilities.NONE,
				revision,
				epoch,
				99L,
				ready
		);
	}
}
