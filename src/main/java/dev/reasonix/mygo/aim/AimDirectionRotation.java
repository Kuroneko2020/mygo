package dev.reasonix.mygo.aim;

import dev.reasonix.mygo.accuracy.Direction3;

import java.util.Objects;

/** Internal immutable rotation from an authoritative view to hidden aim. */
final class AimDirectionRotation {
	private static final double DIRECTION_EPSILON = 1.0e-12;

	private final Direction3 sourceDirection;
	private final Direction3 hiddenDirection;
	private final Direction3 rotationAxis;
	private final double sine;
	private final double cosine;
	private final boolean identity;

	private AimDirectionRotation(
			Direction3 sourceDirection,
			Direction3 hiddenDirection
	) {
		this.sourceDirection = sourceDirection;
		this.hiddenDirection = hiddenDirection;
		double dot = sourceDirection.dot(hiddenDirection);
		Direction3 cross = sourceDirection.cross(hiddenDirection);
		double crossLength = cross.length();
		if (crossLength <= DIRECTION_EPSILON) {
			if (dot < 0.0) {
				throw new IllegalArgumentException(
						"sourceDirection and hiddenDirection must not be antiparallel"
				);
			}
			this.rotationAxis = new Direction3(0.0, 0.0, 0.0);
			this.sine = 0.0;
			this.cosine = 1.0;
			this.identity = true;
			return;
		}
		double trigonometricLength = Math.hypot(dot, crossLength);
		if (!Double.isFinite(trigonometricLength)
				|| trigonometricLength <= DIRECTION_EPSILON) {
			throw new IllegalArgumentException(
					"sourceDirection and hiddenDirection do not define a stable rotation"
			);
		}
		this.rotationAxis = cross.scale(1.0 / crossLength);
		this.sine = crossLength / trigonometricLength;
		this.cosine = dot / trigonometricLength;
		this.identity = false;
	}

	public static AimDirectionRotation between(
			Direction3 sourceDirection,
			Direction3 hiddenDirection
	) {
		return new AimDirectionRotation(
				normalizeArgument(sourceDirection, "sourceDirection"),
				normalizeArgument(hiddenDirection, "hiddenDirection")
		);
	}

	public Direction3 apply(Direction3 originalDirection) {
		Direction3 checked = Objects.requireNonNull(
				originalDirection,
				"originalDirection"
		);
		if (identity
				|| (checked.x() == 0.0
				&& checked.y() == 0.0
				&& checked.z() == 0.0)) {
			return checked;
		}
		return checked.scale(cosine)
				.addScaled(rotationAxis.cross(checked), sine)
				.addScaled(
						rotationAxis,
						rotationAxis.dot(checked) * (1.0 - cosine)
				);
	}

	public Direction3 sourceDirection() {
		return sourceDirection;
	}

	public Direction3 hiddenDirection() {
		return hiddenDirection;
	}

	private static Direction3 normalizeArgument(
			Direction3 direction,
			String name
	) {
		Direction3 checked = Objects.requireNonNull(direction, name);
		double length = checked.length();
		if (!Double.isFinite(length) || length <= DIRECTION_EPSILON) {
			throw new IllegalArgumentException(
					name + " must have a finite non-zero length"
			);
		}
		return checked.scale(1.0 / length);
	}
}
