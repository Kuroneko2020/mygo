package dev.reasonix.mygo.client.feedback;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientActionFeedbackStateTest {
	private static final long EPOCH = 3L;

	@Test
	void markerLifetimeUsesReceiveTimeAndExpiresAtConfiguredBoundary() {
		ClientActionFeedbackState state = activeState(EPOCH);
		assertTrue(state.accept(
				EPOCH,
				0L,
				MarkerKind.ACCEPTED,
				0.25,
				-0.50,
				0.12,
				1_000_000_000L
		));

		List<ClientActionFeedbackState.Marker> alive = state.snapshot(1_119_999_999L);
		assertEquals(1, alive.size());
		assertEquals(MarkerKind.ACCEPTED, alive.getFirst().kind());
		assertEquals(0.25, alive.getFirst().offsetX());
		assertEquals(-0.50, alive.getFirst().offsetY());

		state.tick(1_120_000_000L);
		assertTrue(state.snapshot(1_120_000_000L).isEmpty());
	}

	@Test
	void configurableLifetimeAndNanoTimeWrapRemainWellDefined() {
		ClientActionFeedbackState state = activeState(EPOCH);
		long start = Long.MAX_VALUE - 10L;
		assertTrue(state.accept(
				EPOCH,
				0L,
				MarkerKind.REJECTED,
				0.0,
				0.0,
				0.000000020,
				start
		));

		assertEquals(1, state.snapshot(start + 19L).size());
		assertTrue(state.snapshot(start + 20L).isEmpty());
	}

	@Test
	void firstReplayIdentityCanDisplayButDuplicatesNeverRenewLifetime() {
		ClientActionFeedbackState state = activeState(EPOCH);
		// The state intentionally does not care whether this first result was a replay.
		assertTrue(state.accept(
				EPOCH,
				7L,
				MarkerKind.REJECTED,
				-0.1,
				0.2,
				0.12,
				0L
		));
		assertFalse(state.accept(
				EPOCH,
				7L,
				MarkerKind.ACCEPTED,
				0.9,
				0.9,
				2.0,
				100_000_000L
		));

		assertTrue(state.snapshot(120_000_000L).isEmpty());
		assertFalse(state.accept(
				EPOCH,
				7L,
				MarkerKind.ACCEPTED,
				0.0,
				0.0,
				0.12,
				130_000_000L
		));
		assertTrue(state.snapshot(130_000_000L).isEmpty());
	}

	@Test
	void outOfOrderIdentitiesAreDeduplicatedExactlyWhenRangesMerge() {
		ClientActionFeedbackState state = activeState(EPOCH);
		assertTrue(state.accept(EPOCH, 2L, MarkerKind.ACCEPTED, 0.0, 0.0, 2.0, 0L));
		assertTrue(state.accept(EPOCH, 0L, MarkerKind.ACCEPTED, 0.0, 0.0, 2.0, 0L));
		assertTrue(state.accept(EPOCH, 1L, MarkerKind.ACCEPTED, 0.0, 0.0, 2.0, 0L));

		assertFalse(state.accept(EPOCH, 0L, MarkerKind.REJECTED, 0.0, 0.0, 2.0, 0L));
		assertFalse(state.accept(EPOCH, 1L, MarkerKind.REJECTED, 0.0, 0.0, 2.0, 0L));
		assertFalse(state.accept(EPOCH, 2L, MarkerKind.REJECTED, 0.0, 0.0, 2.0, 0L));
		assertEquals(3, state.markerCount());
	}

	@Test
	void queueRetainsOnlyNewestSixtyFourMarkersWithoutForgettingDeduplication() {
		ClientActionFeedbackState state = activeState(EPOCH);
		for (long actionId = 0L; actionId <= ClientActionFeedbackState.MAX_MARKERS; actionId++) {
			assertTrue(state.accept(
					EPOCH,
					actionId,
					MarkerKind.ACCEPTED,
					actionId / 100.0,
					0.0,
					2.0,
					0L
			));
		}

		List<ClientActionFeedbackState.Marker> markers = state.snapshot(0L);
		assertEquals(ClientActionFeedbackState.MAX_MARKERS, markers.size());
		assertEquals(1L, markers.getFirst().actionId());
		assertEquals(64L, markers.getLast().actionId());
		assertFalse(state.accept(
				EPOCH,
				0L,
				MarkerKind.REJECTED,
				0.0,
				0.0,
				2.0,
				0L
		));
	}

	@Test
	void authorityAndSessionBoundariesClearMarkersAndDeduplication() {
		ClientActionFeedbackState state = new ClientActionFeedbackState();
		assertFalse(state.accept(
				EPOCH,
				0L,
				MarkerKind.ACCEPTED,
				0.0,
				0.0,
				0.12,
				0L
		));

		state.clearForAuthorityBoundary(EPOCH);
		assertTrue(state.accept(EPOCH, 0L, MarkerKind.ACCEPTED, 0.0, 0.0, 0.12, 0L));
		assertFalse(state.accept(EPOCH + 1L, 0L, MarkerKind.ACCEPTED, 0.0, 0.0, 0.12, 0L));

		state.clearForAuthorityBoundary(EPOCH + 1L);
		assertEquals(EPOCH + 1L, state.authorityEpoch());
		assertTrue(state.snapshot(0L).isEmpty());
		assertTrue(state.accept(EPOCH + 1L, 0L, MarkerKind.ACCEPTED, 0.0, 0.0, 0.12, 0L));

		state.resetForSession();
		assertEquals(0L, state.authorityEpoch());
		assertTrue(state.snapshot(0L).isEmpty());
		assertFalse(state.accept(EPOCH + 1L, 1L, MarkerKind.ACCEPTED, 0.0, 0.0, 0.12, 0L));
	}

	@Test
	void rejectsInvalidIdentityOffsetsAndLifetime() {
		ClientActionFeedbackState state = activeState(EPOCH);
		assertThrows(
				IllegalArgumentException.class,
				() -> state.clearForAuthorityBoundary(0L)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> state.accept(0L, 0L, MarkerKind.ACCEPTED, 0.0, 0.0, 0.12, 0L)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> state.accept(EPOCH, -1L, MarkerKind.ACCEPTED, 0.0, 0.0, 0.12, 0L)
		);
		assertThrows(
				NullPointerException.class,
				() -> state.accept(EPOCH, 0L, null, 0.0, 0.0, 0.12, 0L)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> state.accept(EPOCH, 0L, MarkerKind.ACCEPTED, Double.NaN, 0.0, 0.12, 0L)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> state.accept(EPOCH, 0L, MarkerKind.ACCEPTED, 0.0, 0.0, 0.0, 0L)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> state.accept(EPOCH, 0L, MarkerKind.ACCEPTED, 0.0, 0.0, 2.01, 0L)
		);
	}

	private static ClientActionFeedbackState activeState(long epoch) {
		ClientActionFeedbackState state = new ClientActionFeedbackState();
		state.clearForAuthorityBoundary(epoch);
		return state;
	}
}
