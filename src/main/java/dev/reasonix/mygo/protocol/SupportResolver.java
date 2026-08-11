package dev.reasonix.mygo.protocol;

import java.util.Objects;

/** Pure support-classification matrix shared by client prediction and server sampling. */
public final class SupportResolver {
	private SupportResolver() {
	}

	public static SupportResolution resolve(SupportFacts facts) {
		Objects.requireNonNull(facts, "facts");
		if (facts.fallFlying()) {
			return new SupportResolution(true, SupportKind.AIRBORNE);
		}
		if (facts.solidGround()) {
			return new SupportResolution(false, SupportKind.SOLID_GROUND);
		}
		if (facts.mounted()) {
			if (facts.fluid()) {
				return new SupportResolution(false, SupportKind.FLUID);
			}
			if (facts.rail()) {
				return new SupportResolution(false, SupportKind.RAIL);
			}
			if (facts.taggedVehicleSupport()) {
				return new SupportResolution(false, SupportKind.VEHICLE_SUPPORT);
			}
			return new SupportResolution(true, SupportKind.AIRBORNE);
		}
		if (facts.climbable()) {
			return new SupportResolution(true, SupportKind.CLIMBABLE);
		}
		if (facts.fluid()) {
			return new SupportResolution(true, SupportKind.FLUID);
		}
		return new SupportResolution(true, SupportKind.AIRBORNE);
	}
}
