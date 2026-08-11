package dev.reasonix.mygo.aim;

import dev.reasonix.mygo.accuracy.Direction3;
import dev.reasonix.mygo.protocol.AimProbeFace;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeRegionStatus;
import dev.reasonix.mygo.target.BlockTargetProfile;
import dev.reasonix.mygo.target.BlockTargetRegionMath;
import dev.reasonix.mygo.target.BlockTargetSurface;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Objects;

/**
 * Minecraft 26.2 adapter for the ordinary hidden-ray path.
 *
 * <p>This mirrors {@code LocalPlayer.pick}: the supplied ray origin is the
 * action's eye position, blocks use {@code OUTLINE/NONE}, a block truncates
 * the entity search, and the selected block/entity is filtered by its own
 * interaction range. An entity wins only when its intersection is strictly
 * closer than the block intersection.</p>
 *
 * <p>The adapter deliberately does not inspect or approximate
 * {@code DataComponents.ATTACK_RANGE}; callers must classify that path as
 * unsupported until its special targeting rules have been mirrored.</p>
 */
public final class MinecraftHiddenRaycaster {
	private MinecraftHiddenRaycaster() {
	}

	public static AimProbeHit raycast(
			Entity source,
			AimRay ray,
			double blockInteractionRange,
			double entityInteractionRange,
			double totalSlope,
			double groundMaximumSlope,
			BlockTargetProfile targetProfile
	) {
		return raycastDetailed(
				source,
				ray,
				blockInteractionRange,
				entityInteractionRange,
				totalSlope,
				groundMaximumSlope,
				targetProfile
		).fingerprint();
	}

	public static MinecraftRaycastResult raycastDetailed(
			Entity source,
			AimRay ray,
			double blockInteractionRange,
			double entityInteractionRange,
			double totalSlope,
			double groundMaximumSlope,
			BlockTargetProfile targetProfile
	) {
		Entity checkedSource = Objects.requireNonNull(source, "source");
		AimRay checkedRay = Objects.requireNonNull(ray, "ray");
		requireRange(blockInteractionRange, "blockInteractionRange");
		requireRange(entityInteractionRange, "entityInteractionRange");
		BlockTargetProfile checkedTargetProfile = Objects.requireNonNull(
				targetProfile,
				"targetProfile"
		);
		double inaccuracyScale = BlockTargetRegionMath.inaccuracyScale(
				totalSlope,
				groundMaximumSlope
		);
		double sideLengthRatio = checkedTargetProfile.sideLengthRatio(
				inaccuracyScale
		);

		Level level = checkedSource.level();
		Vec3 from = toVec3(checkedRay.origin());
		Direction3 direction3 = checkedRay.direction();
		Vec3 direction = new Vec3(
				direction3.x(),
				direction3.y(),
				direction3.z()
		);
		double maxDistance = Math.max(
				blockInteractionRange,
				entityInteractionRange
		);
		double maxDistanceSq = maxDistance * maxDistance;
		Vec3 fullDelta = direction.scale(maxDistance);
		Vec3 fullTo = from.add(fullDelta);
		BlockHitResult blockHit = level.clip(new ClipContext(
				from,
				fullTo,
				ClipContext.Block.OUTLINE,
				ClipContext.Fluid.NONE,
				checkedSource
		));
		double blockDistanceSq = blockHit.getLocation().distanceToSqr(from);
		if (blockHit.getType() != HitResult.Type.MISS) {
			maxDistanceSq = blockDistanceSq;
			maxDistance = Math.sqrt(maxDistanceSq);
		}

		Vec3 entityDelta = direction.scale(maxDistance);
		Vec3 entityTo = from.add(entityDelta);
		AABB entitySearch = checkedSource
				.getBoundingBox()
				.expandTowards(entityDelta)
				.inflate(1.0, 1.0, 1.0);
		EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
				checkedSource,
				from,
				entityTo,
				entitySearch,
				EntitySelector.CAN_BE_PICKED,
				maxDistanceSq
		);

		HitResult selected = entityHit != null && entityWins(
				entityHit.getLocation().distanceToSqr(from),
				blockDistanceSq
		)
				? filterHitResult(entityHit, from, entityInteractionRange)
				: filterHitResult(blockHit, from, blockInteractionRange);
		AimProbeHit fingerprint = toProbeHit(
				level,
				checkedSource,
				selected,
				sideLengthRatio
		);
		return MinecraftRaycastResult.of(selected, fingerprint);
	}

	static boolean entityWins(double entityDistanceSq, double blockDistanceSq) {
		requireDistanceSquared(entityDistanceSq, "entityDistanceSq");
		requireDistanceSquared(blockDistanceSq, "blockDistanceSq");
		return entityDistanceSq < blockDistanceSq;
	}

	static HitResult filterHitResult(
			HitResult hitResult,
			Vec3 from,
			double maxRange
	) {
		HitResult checkedHit = Objects.requireNonNull(hitResult, "hitResult");
		Vec3 checkedFrom = Objects.requireNonNull(from, "from");
		requireRange(maxRange, "maxRange");
		Vec3 location = checkedHit.getLocation();
		if (location.closerThan(checkedFrom, maxRange)) {
			return checkedHit;
		}

		Direction direction = Direction.getApproximateNearest(
				location.x - checkedFrom.x,
				location.y - checkedFrom.y,
				location.z - checkedFrom.z
		);
		return BlockHitResult.miss(
				location,
				direction,
				BlockPos.containing(location)
		);
	}

	static AimProbeRegionStatus regionStatus(
			VoxelShape shape,
			BlockHitResult hit,
			double totalSlope,
			double groundMaximumSlope,
			BlockTargetProfile targetProfile
	) {
		double inaccuracyScale = BlockTargetRegionMath.inaccuracyScale(
				totalSlope,
				groundMaximumSlope
		);
		double sideLengthRatio = Objects.requireNonNull(
				targetProfile,
				"targetProfile"
		).sideLengthRatio(inaccuracyScale);
		return regionStatus(shape, hit, sideLengthRatio);
	}

	static AimProbeFace toProbeFace(Direction direction) {
		return switch (Objects.requireNonNull(direction, "direction")) {
			case DOWN -> AimProbeFace.DOWN;
			case UP -> AimProbeFace.UP;
			case NORTH -> AimProbeFace.NORTH;
			case SOUTH -> AimProbeFace.SOUTH;
			case WEST -> AimProbeFace.WEST;
			case EAST -> AimProbeFace.EAST;
		};
	}

	private static AimProbeHit toProbeHit(
			Level level,
			Entity source,
			HitResult selected,
			double sideLengthRatio
	) {
		Vec3 location = selected.getLocation();
		if (selected instanceof EntityHitResult entityHit) {
			return AimProbeHit.entity(
					entityHit.getEntity().getUUID(),
					location.x,
					location.y,
					location.z
			);
		}
		if (!(selected instanceof BlockHitResult blockHit)
				|| selected.getType() == HitResult.Type.MISS) {
			return AimProbeHit.miss(location.x, location.y, location.z);
		}

		BlockPos position = blockHit.getBlockPos();
		AimProbeFace face = toProbeFace(blockHit.getDirection());
		if (blockHit.isWorldBorderHit()) {
			return AimProbeHit.worldBorder(
					position.getX(),
					position.getY(),
					position.getZ(),
					face,
					location.x,
					location.y,
					location.z
			);
		}

		VoxelShape shape = level
				.getBlockState(position)
				.getShape(level, position, CollisionContext.of(source));
		AimProbeRegionStatus status = regionStatus(
				shape,
				blockHit,
				sideLengthRatio
		);
		return AimProbeHit.block(
				position.getX(),
				position.getY(),
				position.getZ(),
				face,
				location.x,
				location.y,
				location.z,
				status
		);
	}

	private static AimProbeRegionStatus regionStatus(
			VoxelShape shape,
			BlockHitResult hit,
			double sideLengthRatio
	) {
		BlockTargetSurface.SurfaceResolution resolution =
				BlockTargetSurface.resolveDetailed(
						Objects.requireNonNull(shape, "shape"),
						Objects.requireNonNull(hit, "hit"),
						sideLengthRatio
				);
		if (resolution.status()
				!= BlockTargetSurface.ResolutionStatus.RESOLVED) {
			return AimProbeRegionStatus.UNRESOLVED_FALLBACK;
		}
		return resolution.patch().orElseThrow().accepts(hit)
				? AimProbeRegionStatus.ACCEPTED
				: AimProbeRegionStatus.OUTSIDE;
	}

	private static Vec3 toVec3(AimPoint3 point) {
		return new Vec3(point.x(), point.y(), point.z());
	}

	private static void requireRange(double value, String name) {
		if (!Double.isFinite(value) || value < 0.0) {
			throw new IllegalArgumentException(
					name + " must be finite and non-negative"
			);
		}
	}

	private static void requireDistanceSquared(double value, String name) {
		if (!Double.isFinite(value) || value < 0.0) {
			throw new IllegalArgumentException(
					name + " must be finite and non-negative"
			);
		}
	}
}
