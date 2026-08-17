package dev.reasonix.mygo.protocol;

import java.util.Objects;

/** Immutable wire bitset; unknown future bits survive intersection safely. */
public record ProtocolCapabilities(long bits) {
	public static final ProtocolCapabilities NONE = new ProtocolCapabilities(0L);
	public static final ProtocolCapabilities PREVIEW_ONLY = of(
			ActionCapability.TARGET_REGION_PREVIEW
	);
	public static final ProtocolCapabilities STAGE6_DIAGNOSTIC = of(
			ActionCapability.TARGET_REGION_PREVIEW,
			ActionCapability.HIDDEN_RAY_DIAGNOSTIC
	);
	public static final ProtocolCapabilities STAGE7_SECONDARY_USE = of(
			ActionCapability.TARGET_REGION_PREVIEW,
			ActionCapability.SECONDARY_USE,
			ActionCapability.ACTION_MARKER,
			ActionCapability.HIDDEN_RAY_DIAGNOSTIC,
			ActionCapability.ACTION_AUTHORITY_SYNC
	);
	public static final ProtocolCapabilities STAGE7_REQUIRED = of(
			ActionCapability.TARGET_REGION_PREVIEW,
			ActionCapability.SECONDARY_USE,
			ActionCapability.ACTION_MARKER,
			ActionCapability.ACTION_AUTHORITY_SYNC
	);
	public static final ProtocolCapabilities STAGE8_PRIMARY = of(
			ActionCapability.TARGET_REGION_PREVIEW,
			ActionCapability.SECONDARY_USE,
			ActionCapability.PRIMARY_ATTACK,
			ActionCapability.MINING,
			ActionCapability.ACTION_MARKER,
			ActionCapability.HIDDEN_RAY_DIAGNOSTIC,
			ActionCapability.ACTION_AUTHORITY_SYNC,
			ActionCapability.MINING_PIPELINE
	);
	public static final ProtocolCapabilities STAGE8_REQUIRED = of(
			ActionCapability.TARGET_REGION_PREVIEW,
			ActionCapability.SECONDARY_USE,
			ActionCapability.PRIMARY_ATTACK,
			ActionCapability.MINING,
			ActionCapability.ACTION_MARKER,
			ActionCapability.ACTION_AUTHORITY_SYNC,
			ActionCapability.MINING_PIPELINE
	);
	public static final ProtocolCapabilities STAGE9_BOW = of(
			ActionCapability.TARGET_REGION_PREVIEW,
			ActionCapability.SECONDARY_USE,
			ActionCapability.PRIMARY_ATTACK,
			ActionCapability.MINING,
			ActionCapability.RELEASE_USE,
			ActionCapability.ACTION_MARKER,
			ActionCapability.HIDDEN_RAY_DIAGNOSTIC,
			ActionCapability.ACTION_AUTHORITY_SYNC,
			ActionCapability.MINING_PIPELINE
	);
	public static final ProtocolCapabilities STAGE9_REQUIRED = of(
			ActionCapability.TARGET_REGION_PREVIEW,
			ActionCapability.SECONDARY_USE,
			ActionCapability.PRIMARY_ATTACK,
			ActionCapability.MINING,
			ActionCapability.RELEASE_USE,
			ActionCapability.ACTION_MARKER,
			ActionCapability.ACTION_AUTHORITY_SYNC,
			ActionCapability.MINING_PIPELINE
	);
	public static final ProtocolCapabilities STAGE10_COUNTER_STOP_SOUND =
			STAGE9_BOW.with(ActionCapability.COUNTER_STOP_SOUND);
	public static final ProtocolCapabilities STAGE9C_TRIDENT =
			STAGE10_COUNTER_STOP_SOUND.with(ActionCapability.TRIDENT_RELEASE);
	public static final ProtocolCapabilities STAGE9C_REQUIRED =
			STAGE9_REQUIRED.with(ActionCapability.TRIDENT_RELEASE);

	public static ProtocolCapabilities of(ActionCapability... capabilities) {
		Objects.requireNonNull(capabilities, "capabilities");
		long bits = 0L;
		for (ActionCapability capability : capabilities) {
			bits |= Objects.requireNonNull(capability, "capability").mask();
		}
		return new ProtocolCapabilities(bits);
	}

	public boolean supports(ActionCapability capability) {
		long mask = Objects.requireNonNull(capability, "capability").mask();
		return (bits & mask) != 0L;
	}

	public ProtocolCapabilities intersect(ProtocolCapabilities other) {
		Objects.requireNonNull(other, "other");
		return new ProtocolCapabilities(bits & other.bits);
	}

	public boolean containsAll(ProtocolCapabilities required) {
		Objects.requireNonNull(required, "required");
		return (bits & required.bits) == required.bits;
	}

	public ProtocolCapabilities with(ActionCapability capability) {
		return new ProtocolCapabilities(bits | Objects.requireNonNull(capability, "capability").mask());
	}
}
