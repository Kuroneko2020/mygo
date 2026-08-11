package dev.reasonix.mygo.aim;

import dev.reasonix.mygo.accuracy.Direction3;
import dev.reasonix.mygo.accuracy.SpreadSample;
import dev.reasonix.mygo.protocol.AimToken;

import java.util.Objects;

/**
 * One action's locked relative slope offset.
 *
 * <p>No absolute yaw, pitch, or world direction is retained. Long actions
 * apply the same relative offset to their current authoritative view.</p>
 */
public record ResolvedAimOffset(
		AimToken token,
		double sampledSlope,
		SpreadSample relativeOffset
) {
	private static final double SLOPE_EPSILON = 1.0e-12;

	public ResolvedAimOffset {
		Objects.requireNonNull(token, "token");
		if (!Double.isFinite(sampledSlope) || sampledSlope < 0.0) {
			throw new IllegalArgumentException(
					"sampledSlope must be finite and non-negative"
			);
		}
		Objects.requireNonNull(relativeOffset, "relativeOffset");
		double radius = relativeOffset.radius();
		if (!Double.isFinite(radius) || radius > sampledSlope + SLOPE_EPSILON) {
			throw new IllegalArgumentException(
					"relativeOffset must remain within sampledSlope"
			);
		}
	}

	public Direction3 directionFor(AimViewBasis basis) {
		AimViewBasis checked = Objects.requireNonNull(basis, "basis");
		return relativeOffset.apply(
				checked.forward(),
				checked.right(),
				checked.up()
		);
	}

	public AimRay rayFrom(AimPoint3 origin, AimViewBasis basis) {
		return new AimRay(
				Objects.requireNonNull(origin, "origin"),
				directionFor(basis)
		);
	}
}
