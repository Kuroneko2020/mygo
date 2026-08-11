package dev.reasonix.mygo.protocol;

import java.util.Arrays;

/** Explicit diagnostic outcome; no value in this enum authorizes an action. */
public enum AimProbeStatus {
	OK(0),
	UNSUPPORTED_ATTACK_RANGE(1),
	SNAPSHOT_MISSING(2),
	SNAPSHOT_EXPIRED(3),
	CONFIG_MISMATCH(4),
	AUTHORITY_MISMATCH(5),
	FUTURE_TICK(6),
	SEQUENCE_STALE(7),
	SEQUENCE_GAP(8),
	SEQUENCE_EXHAUSTED(9),
	INTERNAL_ERROR(10);

	private final int wireId;

	AimProbeStatus(int wireId) {
		this.wireId = wireId;
	}

	public int wireId() {
		return wireId;
	}

	public static AimProbeStatus fromWireId(int wireId) {
		return Arrays.stream(values())
				.filter(value -> value.wireId == wireId)
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException(
						"Unknown aim probe status wire id: " + wireId
				));
	}
}
