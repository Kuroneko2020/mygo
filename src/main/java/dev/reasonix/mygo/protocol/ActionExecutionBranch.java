package dev.reasonix.mygo.protocol;

import java.util.Arrays;

/** Vanilla interaction branch that consumed an authoritative action. */
public enum ActionExecutionBranch {
	NONE(0),
	ENTITY(1),
	BLOCK(2),
	ITEM(3);

	private final int wireId;

	ActionExecutionBranch(int wireId) {
		this.wireId = wireId;
	}

	public int wireId() {
		return wireId;
	}

	public static ActionExecutionBranch fromWireId(int wireId) {
		return Arrays.stream(values())
				.filter(value -> value.wireId == wireId)
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException(
						"Unknown action execution branch wire id: " + wireId
				));
	}
}
