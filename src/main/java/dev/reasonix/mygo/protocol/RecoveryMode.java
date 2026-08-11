package dev.reasonix.mygo.protocol;

/** Recovery branch that produced the snapshot's retained accuracy state. */
public enum RecoveryMode {
	NONE(0),
	NATURAL(1),
	COUNTER_STOP(2);

	private final int wireId;

	RecoveryMode(int wireId) {
		this.wireId = wireId;
	}

	public int wireId() {
		return wireId;
	}

	public static RecoveryMode fromWireId(int wireId) {
		for (RecoveryMode value : values()) {
			if (value.wireId == wireId) {
				return value;
			}
		}
		throw new IllegalArgumentException("invalid recovery mode wire id: " + wireId);
	}
}
