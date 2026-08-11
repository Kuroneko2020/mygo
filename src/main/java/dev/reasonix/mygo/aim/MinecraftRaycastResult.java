package dev.reasonix.mygo.aim;

import dev.reasonix.mygo.protocol.AimProbeFace;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeHitKind;
import dev.reasonix.mygo.protocol.AimProbeRegionStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;

/**
 * Type-safe Minecraft hit retained alongside its bounded wire fingerprint.
 *
 * <p>The raw hit is the exact object selected by the hidden ray. Consumers can
 * therefore execute against the same entity or block intersection without a
 * UUID lookup, reconstruction, or second raycast.</p>
 */
public sealed interface MinecraftRaycastResult permits
		MinecraftRaycastResult.EntityHit,
		MinecraftRaycastResult.BlockHit,
		MinecraftRaycastResult.Miss {
	HitResult rawHit();

	AimProbeHit fingerprint();

	static MinecraftRaycastResult of(
			HitResult rawHit,
			AimProbeHit fingerprint
	) {
		HitResult checkedHit = Objects.requireNonNull(rawHit, "rawHit");
		AimProbeHit checkedFingerprint = Objects.requireNonNull(
				fingerprint,
				"fingerprint"
		);
		if (checkedHit instanceof EntityHitResult entityHit) {
			return new EntityHit(entityHit, checkedFingerprint);
		}
		if (checkedHit instanceof BlockHitResult blockHit) {
			return blockHit.getType() == HitResult.Type.MISS
					? new Miss(blockHit, checkedFingerprint)
					: new BlockHit(blockHit, checkedFingerprint);
		}
		throw new IllegalArgumentException(
				"Unsupported raw hit type: " + checkedHit.getClass().getName()
		);
	}

	record EntityHit(
			EntityHitResult rawHit,
			AimProbeHit fingerprint
	) implements MinecraftRaycastResult {
		public EntityHit {
			Objects.requireNonNull(rawHit, "rawHit");
			Objects.requireNonNull(fingerprint, "fingerprint");
			if (rawHit.getType() != HitResult.Type.ENTITY
					|| fingerprint.kind() != AimProbeHitKind.ENTITY) {
				throw new IllegalArgumentException(
						"Entity raw hit requires an ENTITY fingerprint"
				);
			}
			Entity entity = Objects.requireNonNull(
					rawHit.getEntity(),
					"rawHit.entity"
			);
			if (!entity.getUUID().equals(fingerprint.entityUuid())) {
				throw new IllegalArgumentException(
						"Entity fingerprint UUID does not match raw hit"
				);
			}
			requireCanonicalNonBlockFingerprint(fingerprint);
			requireSameLocation(rawHit.getLocation(), fingerprint);
		}
	}

	record BlockHit(
			BlockHitResult rawHit,
			AimProbeHit fingerprint
	) implements MinecraftRaycastResult {
		public BlockHit {
			Objects.requireNonNull(rawHit, "rawHit");
			Objects.requireNonNull(fingerprint, "fingerprint");
			if (rawHit.getType() != HitResult.Type.BLOCK) {
				throw new IllegalArgumentException(
						"Block result requires a BLOCK raw hit"
				);
			}
			AimProbeHitKind expectedKind = rawHit.isWorldBorderHit()
					? AimProbeHitKind.WORLD_BORDER
					: AimProbeHitKind.BLOCK;
			if (fingerprint.kind() != expectedKind) {
				throw new IllegalArgumentException(
						"Block fingerprint kind does not match raw hit"
				);
			}
			BlockPos position = rawHit.getBlockPos();
			if (position.getX() != fingerprint.blockX()
					|| position.getY() != fingerprint.blockY()
					|| position.getZ() != fingerprint.blockZ()
					|| toProbeFace(rawHit.getDirection()) != fingerprint.face()) {
				throw new IllegalArgumentException(
						"Block fingerprint target does not match raw hit"
				);
			}
			if (fingerprint.entityUuidMost() != 0L
					|| fingerprint.entityUuidLeast() != 0L) {
				throw new IllegalArgumentException(
						"Block fingerprint contains an entity UUID"
				);
			}
			if (!rawHit.isWorldBorderHit()
					&& rawHit.isInside()
					&& fingerprint.regionStatus()
						!= AimProbeRegionStatus.UNRESOLVED_FALLBACK) {
				throw new IllegalArgumentException(
						"Inside block hit requires unresolved region fallback"
				);
			}
			requireSameLocation(rawHit.getLocation(), fingerprint);
		}
	}

	record Miss(
			BlockHitResult rawHit,
			AimProbeHit fingerprint
	) implements MinecraftRaycastResult {
		public Miss {
			Objects.requireNonNull(rawHit, "rawHit");
			Objects.requireNonNull(fingerprint, "fingerprint");
			if (rawHit.getType() != HitResult.Type.MISS
					|| fingerprint.kind() != AimProbeHitKind.MISS) {
				throw new IllegalArgumentException(
						"Miss raw hit requires a MISS fingerprint"
				);
			}
			if (rawHit.isInside() || rawHit.isWorldBorderHit()) {
				throw new IllegalArgumentException(
						"Miss raw hit contains block-only flags"
				);
			}
			requireCanonicalNonBlockFingerprint(fingerprint);
			requireSameLocation(rawHit.getLocation(), fingerprint);
		}
	}

	private static void requireCanonicalNonBlockFingerprint(AimProbeHit hit) {
		if (hit.blockX() != 0
				|| hit.blockY() != 0
				|| hit.blockZ() != 0
				|| hit.face() != AimProbeFace.NONE
				|| hit.regionStatus() != AimProbeRegionStatus.NOT_APPLICABLE) {
			throw new IllegalArgumentException(
					"Non-block fingerprint contains block-only data"
			);
		}
		if (hit.kind() != AimProbeHitKind.ENTITY
				&& (hit.entityUuidMost() != 0L || hit.entityUuidLeast() != 0L)) {
			throw new IllegalArgumentException(
					"Non-entity fingerprint contains an entity UUID"
			);
		}
	}

	private static void requireSameLocation(Vec3 location, AimProbeHit hit) {
		if (Double.compare(location.x, hit.hitX()) != 0
				|| Double.compare(location.y, hit.hitY()) != 0
				|| Double.compare(location.z, hit.hitZ()) != 0) {
			throw new IllegalArgumentException(
					"Fingerprint location does not match raw hit"
			);
		}

	}

	private static AimProbeFace toProbeFace(Direction direction) {
		return switch (Objects.requireNonNull(direction, "direction")) {
			case DOWN -> AimProbeFace.DOWN;
			case UP -> AimProbeFace.UP;
			case NORTH -> AimProbeFace.NORTH;
			case SOUTH -> AimProbeFace.SOUTH;
			case WEST -> AimProbeFace.WEST;
			case EAST -> AimProbeFace.EAST;
		};
	}
}
