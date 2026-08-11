package dev.reasonix.mygo.aim;

import dev.reasonix.mygo.accuracy.Direction3;

import java.util.Objects;

/**
 * Dependency-free orthonormal camera basis used by hidden relative aim.
 *
 * <p>{@code right} is the player's screen-right direction. The basis follows
 * Minecraft's coordinate convention, so {@code right x forward = up}.</p>
 */
public record AimViewBasis(
		Direction3 forward,
		Direction3 right,
		Direction3 up
) {
	private static final double BASIS_EPSILON = 1.0e-9;

	public AimViewBasis {
		Objects.requireNonNull(forward, "forward");
		Objects.requireNonNull(right, "right");
		Objects.requireNonNull(up, "up");
		requireUnit(forward, "forward");
		requireUnit(right, "right");
		requireUnit(up, "up");
		requireOrthogonal(forward, right, "forward/right");
		requireOrthogonal(forward, up, "forward/up");
		requireOrthogonal(right, up, "right/up");

		Direction3 expectedUp = right.cross(forward).normalized();
		if (expectedUp.subtract(up).length() > BASIS_EPSILON) {
			throw new IllegalArgumentException(
					"basis must satisfy right x forward = up"
			);
		}
	}

	/**
	 * Builds a stable basis from a view direction and a screen-right hint.
	 * The hint is orthogonalized, so exact vertical views remain valid as long
	 * as their yaw-derived right hint is supplied.
	 */
	public static AimViewBasis fromForwardAndRight(
			Direction3 forward,
			Direction3 rightHint
	) {
		Direction3 normalizedForward = normalizeArgument(forward, "forward");
		Direction3 checkedRight = Objects.requireNonNull(rightHint, "rightHint");
		double projection = checkedRight.dot(normalizedForward);
		Direction3 orthogonalRight = checkedRight.subtract(
				normalizedForward.scale(projection)
		);
		Direction3 normalizedRight = normalizeArgument(
				orthogonalRight,
				"rightHint must not be parallel to forward"
		);
		Direction3 normalizedUp = normalizedRight
				.cross(normalizedForward)
				.normalized();
		return new AimViewBasis(
				normalizedForward,
				normalizedRight,
				normalizedUp
		);
	}

	/**
	 * Reproduces Minecraft's yaw/pitch view convention without referencing a
	 * Minecraft class. Yaw {@code 0} faces positive Z, yaw {@code 90} faces
	 * negative X, negative pitch looks upward, and positive pitch looks down.
	 */
	public static AimViewBasis fromMinecraftYawPitch(
			double yawDegrees,
			double pitchDegrees
	) {
		requireFinite(yawDegrees, "yawDegrees");
		requireFinite(pitchDegrees, "pitchDegrees");

		double yaw = Math.toRadians(yawDegrees);
		double pitch = Math.toRadians(pitchDegrees);
		double sinYaw = Math.sin(yaw);
		double cosYaw = Math.cos(yaw);
		double sinPitch = Math.sin(pitch);
		double cosPitch = Math.cos(pitch);

		Direction3 forward = new Direction3(
				-sinYaw * cosPitch,
				-sinPitch,
				cosYaw * cosPitch
		);
		Direction3 right = new Direction3(-cosYaw, 0.0, -sinYaw);
		return fromForwardAndRight(forward, right);
	}

	private static Direction3 normalizeArgument(Direction3 direction, String name) {
		Direction3 checked = Objects.requireNonNull(direction, name);
		double length = checked.length();
		if (!Double.isFinite(length) || length <= BASIS_EPSILON) {
			throw new IllegalArgumentException(name + " must have a finite non-zero length");
		}
		return checked.scale(1.0 / length);
	}

	private static void requireUnit(Direction3 direction, String name) {
		if (Math.abs(direction.length() - 1.0) > BASIS_EPSILON) {
			throw new IllegalArgumentException(name + " must be a unit direction");
		}
	}

	private static void requireOrthogonal(
			Direction3 first,
			Direction3 second,
			String name
	) {
		if (Math.abs(first.dot(second)) > BASIS_EPSILON) {
			throw new IllegalArgumentException(name + " must be orthogonal");
		}
	}

	private static void requireFinite(double value, String name) {
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException(name + " must be finite");
		}
	}
}
