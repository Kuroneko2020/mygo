package dev.reasonix.mygo.protocol;

import java.util.LinkedHashMap;
import java.util.Map;

/** Bounded insertion-ordered movement snapshot cache with an explicit TTL. */
public final class AccuracySnapshotBuffer {
	private final int capacity;
	private final long maximumAgeTicks;
	private final LinkedHashMap<Long, AccuracySnapshot> snapshots = new LinkedHashMap<>();
	private long latestMoveSeq = -1L;

	public AccuracySnapshotBuffer(int capacity, long maximumAgeTicks) {
		if (capacity <= 0) {
			throw new IllegalArgumentException("capacity must be greater than zero");
		}
		if (maximumAgeTicks < 0L) {
			throw new IllegalArgumentException("maximumAgeTicks must not be negative");
		}
		this.capacity = capacity;
		this.maximumAgeTicks = maximumAgeTicks;
	}

	public void add(AccuracySnapshot snapshot) {
		if (snapshot == null) {
			throw new NullPointerException("snapshot");
		}
		if (snapshot.moveSeq() <= latestMoveSeq) {
			throw new IllegalArgumentException("moveSeq must increase strictly");
		}
		snapshots.put(snapshot.moveSeq(), snapshot);
		latestMoveSeq = snapshot.moveSeq();
		while (snapshots.size() > capacity) {
			Long oldest = snapshots.keySet().iterator().next();
			snapshots.remove(oldest);
		}
	}

	public SnapshotLookup find(long moveSeq, long currentServerTick, long configRevision) {
		if (moveSeq < 0L || currentServerTick < 0L || configRevision <= 0L) {
			throw new IllegalArgumentException(
					"sequence/tick must not be negative and configRevision must be positive"
			);
		}
		AccuracySnapshot snapshot = snapshots.get(moveSeq);
		if (snapshot == null) {
			return SnapshotLookup.missing(SnapshotLookup.Status.MISSING);
		}
		if (currentServerTick < snapshot.serverTick()) {
			return SnapshotLookup.missing(SnapshotLookup.Status.FUTURE_TICK);
		}
		if (snapshot.configRevision() != configRevision) {
			return SnapshotLookup.missing(SnapshotLookup.Status.CONFIG_MISMATCH);
		}
		if (currentServerTick - snapshot.serverTick() > maximumAgeTicks) {
			return SnapshotLookup.missing(SnapshotLookup.Status.EXPIRED);
		}
		return SnapshotLookup.found(snapshot);
	}

	public int size() {
		return snapshots.size();
	}

	public long latestMoveSeq() {
		return latestMoveSeq;
	}

	public void clear() {
		snapshots.clear();
		latestMoveSeq = -1L;
	}

	public Map<Long, AccuracySnapshot> copy() {
		return Map.copyOf(snapshots);
	}
}
