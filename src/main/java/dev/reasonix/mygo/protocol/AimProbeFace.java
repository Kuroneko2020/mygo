package dev.reasonix.mygo.protocol;

import java.util.Arrays;

/** Minecraft-independent stable wire form of a block face. */
public enum AimProbeFace {
	NONE(0),
	DOWN(1),
	UP(2),
	NORTH(3),
	SOUTH(4),
	WEST(5),
	EAST(6);

	private final int wireId;

	AimProbeFace(int wireId) {
		this.wireId = wireId;
	}

	public int wireId() {
		return wireId;
	}

	public static AimProbeFace fromWireId(int wireId) {
		return Arrays.stream(values())
				.filter(value -> value.wireId == wireId)
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException(
						"Unknown aim probe face wire id: " + wireId
				));
	}
}
