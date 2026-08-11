package dev.reasonix.mygo.protocol;

import java.util.Arrays;

/** Stable server settlement categories for one authoritative action attempt. */
public enum ActionSettlementOutcome {
	AIM_ACCEPTED(0, true),
	REJECTED_MISS(1, true),
	REJECTED_REGION(2, true),
	REJECTED_ACTION(3, true),
	BYPASS(4, false),
	REJECTED_AUTHORITY(5, false),
	REJECTED_SNAPSHOT(6, false),
	REJECTED_SEQUENCE(7, false),
	INTERNAL_ERROR(8, false),
	REJECTED_PREDECESSOR_BUSY(9, false, true),
	REJECTED_PREDECESSOR_RETRY(10, false, true),
	REJECTED_PREDECESSOR_MISMATCH(11, false, true);

	private final int wireId;
	private final boolean resolvedAim;
	private final boolean primaryOnly;

	ActionSettlementOutcome(int wireId, boolean resolvedAim) {
		this(wireId, resolvedAim, false);
	}

	ActionSettlementOutcome(int wireId, boolean resolvedAim, boolean primaryOnly) {
		this.wireId = wireId;
		this.resolvedAim = resolvedAim;
		this.primaryOnly = primaryOnly;
	}

	public int wireId() {
		return wireId;
	}

	/** Whether the result carries the sampled offset, direction, and hit. */
	public boolean hasResolvedAim() {
		return resolvedAim;
	}

	/** Whether this outcome is valid only on the primary-action result wire. */
	public boolean isPrimaryOnly() {
		return primaryOnly;
	}

	public static ActionSettlementOutcome fromWireId(int wireId) {
		return Arrays.stream(values())
				.filter(value -> value.wireId == wireId)
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException(
						"Unknown action settlement outcome wire id: " + wireId
				));
	}
}
