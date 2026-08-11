package dev.reasonix.mygo.protocol;

/** Authoritative support category recorded with one movement snapshot. */
public enum SupportKind {
	SOLID_GROUND(0),
	CLIMBABLE(1),
	FLUID(2),
	RAIL(3),
	VEHICLE_SUPPORT(4),
	AIRBORNE(5);

	private final int wireId;

	SupportKind(int wireId) {
		this.wireId = wireId;
	}

	public int wireId() {
		return wireId;
	}

	public static SupportKind fromWireId(int wireId) {
		for (SupportKind value : values()) {
			if (value.wireId == wireId) {
				return value;
			}
		}
		throw new IllegalArgumentException("invalid support kind wire id: " + wireId);
	}
}
