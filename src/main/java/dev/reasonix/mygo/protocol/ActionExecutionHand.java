package dev.reasonix.mygo.protocol;

import java.util.Arrays;

/** Hand that consumed an authoritative action, or NONE when nothing consumed it. */
public enum ActionExecutionHand {
	NONE(0),
	MAIN_HAND(1),
	OFF_HAND(2);

	private final int wireId;

	ActionExecutionHand(int wireId) {
		this.wireId = wireId;
	}

	public int wireId() {
		return wireId;
	}

	public static ActionExecutionHand fromWireId(int wireId) {
		return Arrays.stream(values())
				.filter(value -> value.wireId == wireId)
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException(
						"Unknown action execution hand wire id: " + wireId
				));
	}
}
