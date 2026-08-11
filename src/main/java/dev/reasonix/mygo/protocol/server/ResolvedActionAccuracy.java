package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.accuracy.AccuracyStateStep;
import dev.reasonix.mygo.protocol.AccuracySnapshot;

import java.util.Objects;

/**
 * Read-only accuracy resolution for one action. The stored snapshot supplies
 * the already-issued movement identity used by deterministic aim randomness;
 * the step may be recomputed from a newer authoritative movement sample.
 */
public record ResolvedActionAccuracy(
		AccuracySnapshot identitySnapshot,
		AccuracyStateStep step,
		Source source
) {
	public ResolvedActionAccuracy {
		Objects.requireNonNull(identitySnapshot, "identitySnapshot");
		Objects.requireNonNull(step, "step");
		Objects.requireNonNull(source, "source");
	}

	public enum Source {
		CURRENT_TICK_CANONICAL,
		CURRENT_TICK_REFINEMENT,
		NEXT_TICK_PREVIEW
	}
}
