package dev.reasonix.mygo.protocol;

import java.util.Objects;
import java.util.UUID;

/** Bounded, wire-stable fingerprint of one hidden-ray result. */
public record AimProbeHit(
		AimProbeHitKind kind,
		int blockX,
		int blockY,
		int blockZ,
		AimProbeFace face,
		long entityUuidMost,
		long entityUuidLeast,
		double hitX,
		double hitY,
		double hitZ,
		AimProbeRegionStatus regionStatus
) {
	public AimProbeHit {
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(face, "face");
		Objects.requireNonNull(regionStatus, "regionStatus");
		requireFinite(hitX, "hitX");
		requireFinite(hitY, "hitY");
		requireFinite(hitZ, "hitZ");

		boolean blockLike = kind == AimProbeHitKind.BLOCK
				|| kind == AimProbeHitKind.WORLD_BORDER;
		if (blockLike != (face != AimProbeFace.NONE)) {
			throw new IllegalArgumentException(
					"Only block-like hits may contain a block face"
			);
		}
		if (kind == AimProbeHitKind.BLOCK) {
			if (regionStatus == AimProbeRegionStatus.NOT_APPLICABLE) {
				throw new IllegalArgumentException(
						"Block hits require an explicit region status"
				);
			}
		} else if (regionStatus != AimProbeRegionStatus.NOT_APPLICABLE) {
			throw new IllegalArgumentException(
					"Only block hits may contain a region status"
			);
		}
	}

	public static AimProbeHit none() {
		return simple(AimProbeHitKind.NONE, 0.0, 0.0, 0.0);
	}

	public static AimProbeHit miss(double x, double y, double z) {
		return simple(AimProbeHitKind.MISS, x, y, z);
	}

	public static AimProbeHit entity(UUID uuid, double x, double y, double z) {
		Objects.requireNonNull(uuid, "uuid");
		return new AimProbeHit(
				AimProbeHitKind.ENTITY,
				0,
				0,
				0,
				AimProbeFace.NONE,
				uuid.getMostSignificantBits(),
				uuid.getLeastSignificantBits(),
				x,
				y,
				z,
				AimProbeRegionStatus.NOT_APPLICABLE
		);
	}

	public static AimProbeHit block(
			int x,
			int y,
			int z,
			AimProbeFace face,
			double hitX,
			double hitY,
			double hitZ,
			AimProbeRegionStatus regionStatus
	) {
		return new AimProbeHit(
				AimProbeHitKind.BLOCK,
				x,
				y,
				z,
				face,
				0L,
				0L,
				hitX,
				hitY,
				hitZ,
				regionStatus
		);
	}

	public static AimProbeHit worldBorder(
			int x,
			int y,
			int z,
			AimProbeFace face,
			double hitX,
			double hitY,
			double hitZ
	) {
		return new AimProbeHit(
				AimProbeHitKind.WORLD_BORDER,
				x,
				y,
				z,
				face,
				0L,
				0L,
				hitX,
				hitY,
				hitZ,
				AimProbeRegionStatus.NOT_APPLICABLE
		);
	}

	public UUID entityUuid() {
		if (kind != AimProbeHitKind.ENTITY) {
			throw new IllegalStateException("Only entity hits contain a UUID");
		}
		return new UUID(entityUuidMost, entityUuidLeast);
	}

	/** Compares the selected target, deliberately excluding sub-pixel hit position. */
	public boolean sameTarget(AimProbeHit other) {
		Objects.requireNonNull(other, "other");
		if (kind != other.kind) {
			return false;
		}
		return switch (kind) {
			case NONE, MISS -> true;
			case ENTITY -> entityUuidMost == other.entityUuidMost
					&& entityUuidLeast == other.entityUuidLeast;
			case BLOCK, WORLD_BORDER -> blockX == other.blockX
					&& blockY == other.blockY
					&& blockZ == other.blockZ
					&& face == other.face;
		};
	}

	private static AimProbeHit simple(
			AimProbeHitKind kind,
			double x,
			double y,
			double z
	) {
		return new AimProbeHit(
				kind,
				0,
				0,
				0,
				AimProbeFace.NONE,
				0L,
				0L,
				x,
				y,
				z,
				AimProbeRegionStatus.NOT_APPLICABLE
		);
	}

	private static void requireFinite(double value, String name) {
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException(name + " must be finite");
		}
	}
}
