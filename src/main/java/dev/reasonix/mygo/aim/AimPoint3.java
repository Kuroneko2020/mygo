package dev.reasonix.mygo.aim;

import dev.reasonix.mygo.accuracy.Direction3;

import java.util.Objects;

/** Finite world-space point used by the dependency-free hidden-ray layer. */
public record AimPoint3(double x, double y, double z) {
	public AimPoint3 {
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
			throw new IllegalArgumentException("Aim point components must be finite");
		}
	}

	public AimPoint3 addScaled(Direction3 direction, double scale) {
		Objects.requireNonNull(direction, "direction");
		if (!Double.isFinite(scale)) {
			throw new IllegalArgumentException("scale must be finite");
		}
		return new AimPoint3(
				x + direction.x() * scale,
				y + direction.y() * scale,
				z + direction.z() * scale
		);
	}
}
