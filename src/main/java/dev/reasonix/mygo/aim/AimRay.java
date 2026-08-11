package dev.reasonix.mygo.aim;

import dev.reasonix.mygo.accuracy.Direction3;

import java.util.Objects;

/**
 * World-space ray with no baked-in reach distance.
 *
 * <p>Minecraft adapters may evaluate the same origin and direction with the
 * original block and entity reach distances independently.</p>
 */
public record AimRay(AimPoint3 origin, Direction3 direction) {
	private static final double UNIT_EPSILON = 1.0e-12;

	public AimRay {
		Objects.requireNonNull(origin, "origin");
		direction = normalizedDirection(direction);
	}

	public AimPoint3 pointAt(double distance) {
		if (!Double.isFinite(distance) || distance < 0.0) {
			throw new IllegalArgumentException("distance must be finite and non-negative");
		}
		return origin.addScaled(direction, distance);
	}

	private static Direction3 normalizedDirection(Direction3 direction) {
		Direction3 checked = Objects.requireNonNull(direction, "direction");
		double length = checked.length();
		if (!Double.isFinite(length) || length == 0.0) {
			throw new IllegalArgumentException("direction must have a finite non-zero length");
		}
		if (Math.abs(length - 1.0) <= UNIT_EPSILON) {
			return checked;
		}
		return checked.scale(1.0 / length);
	}
}
