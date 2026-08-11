package dev.reasonix.mygo.protocol;

import java.util.Arrays;

/** Stable reasons why one accepted primary-mining lease stopped. */
public enum PrimaryMiningEndReason {
	BROKEN(0),
	CLIENT_ABORTED(1),
	TARGET_LOST(2),
	TOOL_CHANGED(3),
	OUT_OF_RANGE(4),
	BLOCK_CHANGED(5),
	START_REJECTED(6),
	AUTHORITY_BOUNDARY(7),
	INTERNAL_ERROR(8);

	private final int wireId;

	PrimaryMiningEndReason(int wireId) {
		this.wireId = wireId;
	}

	public int wireId() {
		return wireId;
	}

	public static PrimaryMiningEndReason fromWireId(int wireId) {
		return Arrays.stream(values())
				.filter(value -> value.wireId == wireId)
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException(
						"Unknown primary mining end reason wire id: " + wireId
				));
	}
}
