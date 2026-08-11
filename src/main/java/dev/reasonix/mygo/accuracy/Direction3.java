package dev.reasonix.mygo.accuracy;

import java.util.Objects;

/**
 * Small dependency-free vector used by the pure accuracy layer.
 */
public record Direction3(double x, double y, double z) {
	public Direction3 {
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
			throw new IllegalArgumentException("Direction components must be finite");
		}
	}

	public double length() {
		return Math.sqrt(x * x + y * y + z * z);
	}

	public Direction3 normalized() {
		double length = length();
		if (length == 0.0 || !Double.isFinite(length)) {
			throw new IllegalStateException("Cannot normalize a zero or non-finite vector");
		}
		return new Direction3(x / length, y / length, z / length);
	}

	public Direction3 addScaled(Direction3 other, double scale) {
		Objects.requireNonNull(other, "other");
		if (!Double.isFinite(scale)) {
			throw new IllegalArgumentException("scale must be finite");
		}
		return new Direction3(
				x + other.x * scale,
				y + other.y * scale,
				z + other.z * scale
		);
	}

	public double dot(Direction3 other) {
		Objects.requireNonNull(other, "other");
		double result = x * other.x + y * other.y + z * other.z;
		if (!Double.isFinite(result)) {
			throw new IllegalStateException("Dot product is not finite");
		}
		return result;
	}

	public Direction3 cross(Direction3 other) {
		Objects.requireNonNull(other, "other");
		return new Direction3(
				y * other.z - z * other.y,
				z * other.x - x * other.z,
				x * other.y - y * other.x
		);
	}

	public Direction3 scale(double scale) {
		if (!Double.isFinite(scale)) {
			throw new IllegalArgumentException("scale must be finite");
		}
		return new Direction3(x * scale, y * scale, z * scale);
	}

	public Direction3 subtract(Direction3 other) {
		Objects.requireNonNull(other, "other");
		return new Direction3(x - other.x, y - other.y, z - other.z);
	}
}
