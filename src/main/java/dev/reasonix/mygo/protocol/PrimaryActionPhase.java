package dev.reasonix.mygo.protocol;

import java.util.Arrays;

/**
 * Why a primary attempt was emitted. Held mining retries must never acquire
 * the initial click's entity-attack semantics.
 */
public enum PrimaryActionPhase {
	INITIAL_CLICK(0),
	HELD_MINING_ATTEMPT(1);

	private final int wireId;

	PrimaryActionPhase(int wireId) {
		this.wireId = wireId;
	}

	public int wireId() {
		return wireId;
	}

	public boolean allowsEntityAttack() {
		return this == INITIAL_CLICK;
	}

	public static PrimaryActionPhase fromWireId(int wireId) {
		return Arrays.stream(values())
				.filter(value -> value.wireId == wireId)
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException(
						"Unknown primary action phase wire id: " + wireId
				));
	}
}
