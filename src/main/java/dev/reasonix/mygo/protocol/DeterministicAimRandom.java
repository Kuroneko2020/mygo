package dev.reasonix.mygo.protocol;

import java.util.Objects;

/**
 * Explicit SplitMix64-style hashing for client/server aim prediction.
 *
 * <p>This class has no mutable RNG state. The same session seed, action id and
 * stable action kind always produce the same two IEEE-754 values on every JVM.</p>
 */
public final class DeterministicAimRandom {
	private static final long ACTION_SALT = 0x9E3779B97F4A7C15L;
	private static final long KIND_SALT = 0xD1B54A32D192ED03L;
	private static final long RADIUS_SALT = 0x94D049BB133111EBL;
	private static final long ANGLE_SALT = 0xBF58476D1CE4E5B9L;
	private static final double UNIT_53 = 0x1.0p-53;

	private DeterministicAimRandom() {
	}

	public static AimUnitSample sample(
			long sessionSeed,
			long actionId,
			ActionKind actionKind
	) {
		if (actionId < 0L) {
			throw new IllegalArgumentException("actionId must not be negative");
		}
		Objects.requireNonNull(actionKind, "actionKind");

		long actionComponent = mix64(actionId + ACTION_SALT);
		long kindComponent = mix64((actionKind.wireId() + 1L) * KIND_SALT);
		long base = mix64(sessionSeed ^ actionComponent ^ kindComponent);
		return new AimUnitSample(
				toUnitDouble(mix64(base ^ RADIUS_SALT)),
				toUnitDouble(mix64(base ^ ANGLE_SALT))
		);
	}

	static long mix64(long value) {
		long mixed = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
		mixed = (mixed ^ (mixed >>> 27)) * 0x94D049BB133111EBL;
		return mixed ^ (mixed >>> 31);
	}

	private static double toUnitDouble(long value) {
		return (value >>> 11) * UNIT_53;
	}
}
