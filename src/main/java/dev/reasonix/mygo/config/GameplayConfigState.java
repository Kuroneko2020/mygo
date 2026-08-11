package dev.reasonix.mygo.config;

import java.util.Objects;

/**
 * Thread-safe authoritative configuration plus a monotonically increasing
 * revision. Long-lived snapshots and action tokens bind to this revision.
 */
public final class GameplayConfigState {
	private GameplayConfig config;
	private long revision;

	public GameplayConfigState(GameplayConfig initialConfig) {
		this.config = Objects.requireNonNull(initialConfig, "initialConfig");
		this.revision = 1L;
	}

	public synchronized Snapshot snapshot() {
		return new Snapshot(config, revision);
	}

	public synchronized Snapshot replace(GameplayConfig replacement) {
		Objects.requireNonNull(replacement, "replacement");
		if (replacement.equals(config)) {
			return new Snapshot(config, revision);
		}
		if (revision == Long.MAX_VALUE) {
			throw new IllegalStateException("Gameplay configuration revision exhausted");
		}
		config = replacement;
		revision++;
		return new Snapshot(config, revision);
	}

	public record Snapshot(GameplayConfig config, long revision) {
		public Snapshot {
			Objects.requireNonNull(config, "config");
			if (revision <= 0L) {
				throw new IllegalArgumentException("revision must be positive");
			}
		}
	}
}
