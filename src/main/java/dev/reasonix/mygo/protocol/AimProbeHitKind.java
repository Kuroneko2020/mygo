package dev.reasonix.mygo.protocol;

import java.util.Arrays;

/** Stable wire categories for the non-destructive stage-6 ray diagnostic. */
public enum AimProbeHitKind {
	NONE(0),
	MISS(1),
	BLOCK(2),
	ENTITY(3),
	WORLD_BORDER(4);

	private final int wireId;

	AimProbeHitKind(int wireId) {
		this.wireId = wireId;
	}

	public int wireId() {
		return wireId;
	}

	public static AimProbeHitKind fromWireId(int wireId) {
		return Arrays.stream(values())
				.filter(value -> value.wireId == wireId)
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException(
						"Unknown aim probe hit kind wire id: " + wireId
				));
	}
}
