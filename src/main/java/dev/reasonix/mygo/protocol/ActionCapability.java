package dev.reasonix.mygo.protocol;

/** Stable capability bits negotiated independently as each action is implemented. */
public enum ActionCapability {
	TARGET_REGION_PREVIEW(0),
	SECONDARY_USE(1),
	PRIMARY_ATTACK(2),
	MINING(3),
	PROJECTILE_USE(4),
	RELEASE_USE(5),
	ACTION_MARKER(6),
	COUNTER_STOP_SOUND(7),
	HIDDEN_RAY_DIAGNOSTIC(8),
	ACTION_AUTHORITY_SYNC(9),
	MINING_PIPELINE(10),
	TRIDENT_RELEASE(11);

	private final long mask;

	ActionCapability(int bitIndex) {
		this.mask = 1L << bitIndex;
	}

	public long mask() {
		return mask;
	}
}
