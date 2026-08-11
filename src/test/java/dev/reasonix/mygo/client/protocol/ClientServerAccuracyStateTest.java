package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.accuracy.AccuracyComputation;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.ProtocolCapabilities;
import dev.reasonix.mygo.protocol.RecoveryMode;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.SupportKind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientServerAccuracyStateTest {
	@Test
	void acceptsMonotonicSnapshotsAndRejectsOldSequenceOrEpoch() {
		ClientServerAccuracyState state = new ClientServerAccuracyState();
		ClientRuntimeState.Snapshot runtime = runtime(7L);
		AccuracySnapshot first = snapshot(2L, 5L, 7L, 0.2);
		AccuracySnapshot newer = snapshot(2L, 6L, 7L, 0.3);
		AccuracySnapshot staleSequence = snapshot(2L, 4L, 7L, 0.9);
		AccuracySnapshot nextEpoch = snapshot(3L, 0L, 7L, 0.1);
		AccuracySnapshot staleEpoch = snapshot(2L, 99L, 7L, 1.0);

		assertTrue(state.accept(first, runtime));
		assertFalse(state.accept(staleSequence, runtime));
		assertEquals(first, state.latest().orElseThrow());
		assertFalse(state.accept(newer, runtime));
		assertEquals(newer, state.latest().orElseThrow());
		assertTrue(state.accept(nextEpoch, runtime));
		assertFalse(state.accept(staleEpoch, runtime));
		assertEquals(nextEpoch, state.latest().orElseThrow());
	}

	@Test
	void explicitBoundaryClearsOldSnapshotAndRejectsPreviousEpoch() {
		ClientServerAccuracyState state = new ClientServerAccuracyState();
		ClientRuntimeState.Snapshot runtime = runtime(7L);
		AccuracySnapshot oldSnapshot = snapshot(1L, 8L, 7L, 0.8);
		AccuracySnapshot nextSnapshot = snapshot(2L, 0L, 7L, 0.1);

		assertFalse(state.accept(oldSnapshot, runtime));
		assertTrue(state.beginAuthorityBoundary(7L, 2L, runtime));
		assertTrue(state.latest().isEmpty());
		assertFalse(state.beginAuthorityBoundary(7L, 2L, runtime));
		assertFalse(state.accept(snapshot(1L, 99L, 7L, 1.0), runtime));
		assertFalse(state.accept(nextSnapshot, runtime));
		assertEquals(nextSnapshot, state.latest().orElseThrow());
	}

	@Test
	void rejectsAnotherConfigRevisionAndClearsOnLifecycleBoundary() {
		ClientServerAccuracyState state = new ClientServerAccuracyState();

		state.accept(snapshot(1L, 0L, 8L, 0.5), runtime(7L));
		assertTrue(state.latest().isEmpty());
		state.accept(snapshot(1L, 0L, 7L, 0.5), runtime(7L));
		assertTrue(state.latest().isPresent());
		state.clear();
		assertTrue(state.latest().isEmpty());
	}

	@Test
	void explicitBoundaryMayCompleteTheSameEpochAfterSnapshotFallback() {
		ClientServerAccuracyState state = new ClientServerAccuracyState();
		ClientRuntimeState.Snapshot initial = runtime(7L);
		assertTrue(state.accept(snapshot(2L, 0L, 7L, 0.2), initial));
		assertTrue(state.latest().isPresent());

		ClientRuntimeState.Snapshot unsynced = runtime(7L, 2L, false);
		assertTrue(state.beginAuthorityBoundary(7L, 2L, unsynced));
		assertTrue(state.latest().isEmpty());
		assertFalse(state.beginAuthorityBoundary(7L, 2L, runtime(7L, 2L, true)));
	}

	private static ClientRuntimeState.Snapshot runtime(long revision) {
		return runtime(revision, 1L, true);
	}

	private static ClientRuntimeState.Snapshot runtime(
			long revision,
			long epoch,
			boolean authorityReady
	) {
		return new ClientRuntimeState.Snapshot(
				RuntimeMode.FULL,
				GameplayConfig.defaults(),
				ProtocolCapabilities.PREVIEW_ONLY,
				revision,
				epoch,
				1234L,
				authorityReady
		);
	}

	private static AccuracySnapshot snapshot(
			long epoch,
			long sequence,
			long revision,
			double movementScale
	) {
		AccuracyComputation computation = new AccuracyComputation(
				0.0,
				movementScale,
				movementScale,
				0.0,
				0.0,
				0.0,
				movementScale,
				Math.atan(movementScale)
		);
		return new AccuracySnapshot(
				sequence,
				sequence + 10L,
				revision,
				epoch,
				1,
				0.0,
				0.0,
				0.0,
				0.0,
				0.0,
				false,
				false,
				SupportKind.SOLID_GROUND,
				RecoveryMode.NATURAL,
				0.0,
				0.0,
				movementScale,
				0.0,
				movementScale,
				computation
		);
	}
}
