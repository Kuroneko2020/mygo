package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.protocol.SupportKind;

import java.util.Objects;

/** One server-observed, already-applied movement/input/support sample. */
public record AuthoritativeMovementSample(
		long serverTick,
		String levelKey,
		int playerEntityId,
		int carrierEntityId,
		double positionX,
		double positionY,
		double positionZ,
		double appliedMovementX,
		double appliedMovementY,
		double appliedMovementZ,
		double processedInputX,
		double processedInputZ,
		boolean counterStopEligible,
		boolean airborne,
		boolean movingSlowly,
		SupportKind supportKind
) {
	public AuthoritativeMovementSample {
		if (serverTick < 0L) {
			throw new IllegalArgumentException("serverTick must not be negative");
		}
		if (levelKey == null || levelKey.isBlank()) {
			throw new IllegalArgumentException("levelKey must not be blank");
		}
		if (playerEntityId < 0 || carrierEntityId < 0) {
			throw new IllegalArgumentException("entity ids must not be negative");
		}
		requireFinite(positionX, "positionX");
		requireFinite(positionY, "positionY");
		requireFinite(positionZ, "positionZ");
		requireFinite(appliedMovementX, "appliedMovementX");
		requireFinite(appliedMovementY, "appliedMovementY");
		requireFinite(appliedMovementZ, "appliedMovementZ");
		requireFinite(processedInputX, "processedInputX");
		requireFinite(processedInputZ, "processedInputZ");
		Objects.requireNonNull(supportKind, "supportKind");
		if (!airborne && supportKind == SupportKind.AIRBORNE) {
			throw new IllegalArgumentException("AIRBORNE support kind requires airborne=true");
		}
	}

	public boolean mounted() {
		return carrierEntityId != playerEntityId;
	}

	private static void requireFinite(double value, String name) {
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException(name + " must be finite");
		}
	}
}
