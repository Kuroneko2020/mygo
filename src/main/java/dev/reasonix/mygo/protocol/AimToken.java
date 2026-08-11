package dev.reasonix.mygo.protocol;

import java.util.Objects;

/** Immutable identity binding one action to one session, movement, and authority epoch. */
public record AimToken(
		long sessionSeed,
		long actionId,
		long moveSeq,
		ActionKind actionKind,
		long configRevision,
		long authorityEpoch
) {
	public AimToken {
		requireNonNegative(actionId, "actionId");
		requireNonNegative(moveSeq, "moveSeq");
		Objects.requireNonNull(actionKind, "actionKind");
		requirePositive(configRevision, "configRevision");
		requirePositive(authorityEpoch, "authorityEpoch");
	}

	public AimUnitSample unitSample() {
		return DeterministicAimRandom.sample(sessionSeed, actionId, actionKind);
	}

	private static void requireNonNegative(long value, String name) {
		if (value < 0L) {
			throw new IllegalArgumentException(name + " must not be negative");
		}
	}

	private static void requirePositive(long value, String name) {
		if (value <= 0L) {
			throw new IllegalArgumentException(name + " must be positive");
		}
	}
}
