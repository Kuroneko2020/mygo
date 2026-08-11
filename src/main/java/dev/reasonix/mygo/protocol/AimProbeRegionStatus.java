package dev.reasonix.mygo.protocol;

import java.util.Arrays;

/** Result of applying the configured valid region to the first block surface. */
public enum AimProbeRegionStatus {
	NOT_APPLICABLE(0),
	ACCEPTED(1),
	OUTSIDE(2),
	UNRESOLVED_FALLBACK(3);

	private final int wireId;

	AimProbeRegionStatus(int wireId) {
		this.wireId = wireId;
	}

	public int wireId() {
		return wireId;
	}

	public static AimProbeRegionStatus fromWireId(int wireId) {
		return Arrays.stream(values())
				.filter(value -> value.wireId == wireId)
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException(
						"Unknown aim probe region status wire id: " + wireId
				));
	}
}
