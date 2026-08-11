package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.aim.AimRay;
import dev.reasonix.mygo.aim.MinecraftRaycastResult;
import dev.reasonix.mygo.aim.ResolvedAimOffset;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.AimToken;

import java.util.Objects;

/**
 * One read-only, server-owned hidden-ray resolution at an action boundary.
 * The movement snapshot supplies wire identity while {@code sampledSlope}
 * and the hit use the movement/input already accepted for this action.
 */
public record ResolvedServerAim(
		AccuracySnapshot identitySnapshot,
		double sampledSlope,
		ResolvedAimOffset aimOffset,
		AimRay ray,
		MinecraftRaycastResult hit,
		ResolvedActionAccuracy.Source accuracySource
) {
	public ResolvedServerAim {
		Objects.requireNonNull(identitySnapshot, "identitySnapshot");
		if (!Double.isFinite(sampledSlope) || sampledSlope < 0.0) {
			throw new IllegalArgumentException(
					"sampledSlope must be finite and non-negative"
			);
		}
		Objects.requireNonNull(aimOffset, "aimOffset");
		Objects.requireNonNull(ray, "ray");
		Objects.requireNonNull(hit, "hit");
		Objects.requireNonNull(accuracySource, "accuracySource");
		if (Double.doubleToLongBits(sampledSlope)
				!= Double.doubleToLongBits(aimOffset.sampledSlope())) {
			throw new IllegalArgumentException(
					"sampledSlope must match the resolved offset"
			);
		}
		AimToken token = aimOffset.token();
		if (token.moveSeq() != identitySnapshot.moveSeq()
				|| token.configRevision() != identitySnapshot.configRevision()
				|| token.authorityEpoch() != identitySnapshot.authorityEpoch()) {
			throw new IllegalArgumentException(
					"resolved offset identity must match the stored snapshot"
			);
		}
	}
}
