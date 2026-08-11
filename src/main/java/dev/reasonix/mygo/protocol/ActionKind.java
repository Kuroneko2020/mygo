package dev.reasonix.mygo.protocol;

import java.util.Arrays;

/**
 * Coarse physical action categories known before any hidden ray chooses a
 * target. Wire identifiers are explicit and must never be replaced with enum
 * ordinals.
 */
public enum ActionKind {
	SECONDARY_USE(0),
	PRIMARY_ACTION(1),
	RELEASE_USE(2),
	PROJECTILE_USE(3);

	private final int wireId;

	ActionKind(int wireId) {
		this.wireId = wireId;
	}

	public int wireId() {
		return wireId;
	}

	public static ActionKind fromWireId(int wireId) {
		return Arrays.stream(values())
				.filter(kind -> kind.wireId == wireId)
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException(
						"Unknown action kind wire id: " + wireId
				));
	}
}
