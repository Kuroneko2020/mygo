package dev.reasonix.mygo.protocol;

import java.util.Objects;
import java.util.Optional;

/** Explicit lookup result so expired/config-mismatched actions cannot silently fallback. */
public record SnapshotLookup(Status status, Optional<AccuracySnapshot> snapshot) {
	public SnapshotLookup {
		Objects.requireNonNull(status, "status");
		Objects.requireNonNull(snapshot, "snapshot");
		if ((status == Status.FOUND) != snapshot.isPresent()) {
			throw new IllegalArgumentException("Only FOUND lookups may contain a snapshot");
		}
	}

	public static SnapshotLookup found(AccuracySnapshot snapshot) {
		return new SnapshotLookup(Status.FOUND, Optional.of(snapshot));
	}

	public static SnapshotLookup missing(Status status) {
		if (status == Status.FOUND) {
			throw new IllegalArgumentException("FOUND requires a snapshot");
		}
		return new SnapshotLookup(status, Optional.empty());
	}

	public enum Status {
		FOUND,
		MISSING,
		EXPIRED,
		CONFIG_MISMATCH,
		AUTHORITY_MISMATCH,
		FUTURE_TICK
	}
}
