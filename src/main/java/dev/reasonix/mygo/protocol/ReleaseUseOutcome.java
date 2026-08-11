package dev.reasonix.mygo.protocol;

import java.util.Arrays;

/** Stable settlement categories for one authoritative release-use action. */
public enum ReleaseUseOutcome {
	FIRED(0, true),
	NOT_FIRED(1, true),
	REJECTED_ACTION(2, false),
	REJECTED_STATE(3, false),
	INTERNAL_ERROR(4, false);

	private final int wireId;
	private final boolean resolvedAim;

	ReleaseUseOutcome(int wireId, boolean resolvedAim) {
		this.wireId = wireId;
		this.resolvedAim = resolvedAim;
	}

	public int wireId() {
		return wireId;
	}

	public boolean hasResolvedAim() {
		return resolvedAim;
	}

	public static ReleaseUseOutcome fromWireId(int wireId) {
		return Arrays.stream(values())
				.filter(value -> value.wireId == wireId)
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException(
						"Unknown release-use outcome wire id: " + wireId
				));
	}
}
