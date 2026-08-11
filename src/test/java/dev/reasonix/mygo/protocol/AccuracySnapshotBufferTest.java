package dev.reasonix.mygo.protocol;

import dev.reasonix.mygo.accuracy.AccuracyComputation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AccuracySnapshotBufferTest {
	@Test
	void returnsOnlyFreshMatchingConfigurationSnapshots() {
		AccuracySnapshotBuffer buffer = new AccuracySnapshotBuffer(4, 5L);
		AccuracySnapshot snapshot = snapshot(2L, 100L, 7L);
		buffer.add(snapshot);

		assertEquals(
				SnapshotLookup.Status.FOUND,
				buffer.find(2L, 105L, 7L).status()
		);
		assertEquals(
				SnapshotLookup.Status.EXPIRED,
				buffer.find(2L, 106L, 7L).status()
		);
		assertEquals(
				SnapshotLookup.Status.CONFIG_MISMATCH,
				buffer.find(2L, 105L, 8L).status()
		);
		assertEquals(
				SnapshotLookup.Status.FUTURE_TICK,
				buffer.find(2L, 99L, 7L).status()
		);
		assertEquals(
				SnapshotLookup.Status.MISSING,
				buffer.find(1L, 105L, 7L).status()
		);
	}

	@Test
	void evictsOldestAndRequiresStrictMoveSequence() {
		AccuracySnapshotBuffer buffer = new AccuracySnapshotBuffer(2, 20L);
		buffer.add(snapshot(5L, 10L, 1L));
		buffer.add(snapshot(6L, 11L, 1L));
		buffer.add(snapshot(7L, 12L, 1L));

		assertEquals(2, buffer.size());
		assertEquals(SnapshotLookup.Status.MISSING, buffer.find(5L, 12L, 1L).status());
		assertEquals(7L, buffer.latestMoveSeq());
		assertThrows(
				IllegalArgumentException.class,
				() -> buffer.add(snapshot(7L, 13L, 1L))
		);
	}

	@Test
	void clearDropsEverySessionBoundSnapshot() {
		AccuracySnapshotBuffer buffer = new AccuracySnapshotBuffer(2, 20L);
		buffer.add(snapshot(0L, 0L, 1L));
		buffer.clear();
		assertEquals(0, buffer.size());
		assertEquals(-1L, buffer.latestMoveSeq());
	}

	@Test
	void rejectsInvalidSnapshotsAndBufferParameters() {
		assertThrows(IllegalArgumentException.class, () -> new AccuracySnapshotBuffer(0, 1L));
		assertThrows(IllegalArgumentException.class, () -> new AccuracySnapshotBuffer(1, -1L));
		assertThrows(
				IllegalArgumentException.class,
				() -> snapshotWithVelocity(0L, 0L, 1L, Double.NaN, 0.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> snapshot(0L, 0L, 0L)
		);
	}

	private static AccuracySnapshot snapshot(long moveSeq, long tick, long revision) {
		return snapshotWithVelocity(moveSeq, tick, revision, 0.1, 0.2);
	}

	private static AccuracySnapshot snapshotWithVelocity(
			long moveSeq,
			long tick,
			long revision,
			double velocityX,
			double velocityZ
	) {
		double horizontalSpeed = Math.hypot(velocityX, velocityZ);
		double totalSlope = 0.1;
		return new AccuracySnapshot(
				moveSeq,
				tick,
				revision,
				1L,
				1,
				velocityX,
				0.0,
				velocityZ,
				-1.0,
				0.0,
				false,
				false,
				SupportKind.SOLID_GROUND,
				RecoveryMode.NATURAL,
				0.5,
				0.5,
				0.5,
				0.5,
				0.5,
				new AccuracyComputation(
						horizontalSpeed,
						0.5,
						totalSlope,
						0.0,
						0.0,
						0.0,
						totalSlope,
						Math.atan(totalSlope)
				)
		);
	}
}
