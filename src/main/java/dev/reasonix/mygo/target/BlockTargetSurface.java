package dev.reasonix.mygo.target;

import java.util.Objects;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Shared client/server resolution of the concrete axis-aligned face patch hit
 * inside a block outline shape.
 */
public final class BlockTargetSurface {
	private static final double FACE_MATCH_EPSILON = 1.0e-4;

	private BlockTargetSurface() {
	}

	public static Optional<FacePatch> resolve(
			VoxelShape shape,
			BlockHitResult hit,
			double sideLengthRatio
	) {
		return resolveDetailed(shape, hit, sideLengthRatio).patch();
	}

	/**
	 * Resolves one concrete face patch without turning unsupported shapes into
	 * an implicit miss. Callers may conservatively use the complete first-hit
	 * surface when {@link ResolutionStatus#UNRESOLVED_FALLBACK} is returned.
	 */
	public static SurfaceResolution resolveDetailed(
			VoxelShape shape,
			BlockHitResult hit,
			double sideLengthRatio
	) {
		Objects.requireNonNull(shape, "shape");
		Objects.requireNonNull(hit, "hit");
		BlockTargetRegionMath.areaRatio(sideLengthRatio);
		if (hit.getType() != HitResult.Type.BLOCK
				|| hit.isInside()
				|| hit.isWorldBorderHit()) {
			return SurfaceResolution.invalidHit();
		}
		BlockPos position = hit.getBlockPos();
		Vec3 localHit = hit.getLocation().subtract(
				position.getX(),
				position.getY(),
				position.getZ()
		);
		AABB faceBox = findHitFaceBox(shape, localHit, hit.getDirection());
		if (faceBox == null) {
			return SurfaceResolution.unresolvedFallback();
		}

		double minX = scaledMinimum(faceBox.minX, faceBox.maxX, sideLengthRatio);
		double maxX = scaledMaximum(faceBox.minX, faceBox.maxX, sideLengthRatio);
		double minY = scaledMinimum(faceBox.minY, faceBox.maxY, sideLengthRatio);
		double maxY = scaledMaximum(faceBox.minY, faceBox.maxY, sideLengthRatio);
		double minZ = scaledMinimum(faceBox.minZ, faceBox.maxZ, sideLengthRatio);
		double maxZ = scaledMaximum(faceBox.minZ, faceBox.maxZ, sideLengthRatio);

		return SurfaceResolution.resolved(new FacePatch(
				position,
				hit.getDirection(),
				facePlane(faceBox, hit.getDirection()),
				minX,
				maxX,
				minY,
				maxY,
				minZ,
				maxZ
		));
	}

	private static AABB findHitFaceBox(
			VoxelShape shape,
			Vec3 hit,
			Direction face
	) {
		AABB selected = null;
		double selectedArea = Double.POSITIVE_INFINITY;

		for (AABB box : shape.toAabbs()) {
			if (!containsTangentialPoint(box, hit, face)) {
				continue;
			}
			double distance = Math.abs(facePlane(box, face) - axisCoordinate(hit, face));
			if (distance > FACE_MATCH_EPSILON) {
				continue;
			}
			double area = faceArea(box, face);
			if (selected == null
					|| area < selectedArea
					|| (Double.compare(area, selectedArea) == 0
					&& compareCoordinates(box, selected) < 0)) {
				selected = box;
				selectedArea = area;
			}
		}
		return selected;
	}

	private static int compareCoordinates(AABB first, AABB second) {
		double[] firstCoordinates = {
				first.minX, first.minY, first.minZ,
				first.maxX, first.maxY, first.maxZ
		};
		double[] secondCoordinates = {
				second.minX, second.minY, second.minZ,
				second.maxX, second.maxY, second.maxZ
		};
		for (int index = 0; index < firstCoordinates.length; index++) {
			int comparison = Double.compare(firstCoordinates[index], secondCoordinates[index]);
			if (comparison != 0) {
				return comparison;
			}
		}
		return 0;
	}

	private static boolean containsTangentialPoint(AABB box, Vec3 point, Direction face) {
		return switch (face.getAxis()) {
			case X -> between(point.y, box.minY, box.maxY)
					&& between(point.z, box.minZ, box.maxZ);
			case Y -> between(point.x, box.minX, box.maxX)
					&& between(point.z, box.minZ, box.maxZ);
			case Z -> between(point.x, box.minX, box.maxX)
					&& between(point.y, box.minY, box.maxY);
		};
	}

	private static boolean between(double value, double minimum, double maximum) {
		return value >= minimum - FACE_MATCH_EPSILON
				&& value <= maximum + FACE_MATCH_EPSILON;
	}

	private static double facePlane(AABB box, Direction face) {
		return switch (face) {
			case WEST -> box.minX;
			case EAST -> box.maxX;
			case DOWN -> box.minY;
			case UP -> box.maxY;
			case NORTH -> box.minZ;
			case SOUTH -> box.maxZ;
		};
	}

	private static double axisCoordinate(Vec3 point, Direction face) {
		return switch (face.getAxis()) {
			case X -> point.x;
			case Y -> point.y;
			case Z -> point.z;
		};
	}

	private static double faceArea(AABB box, Direction face) {
		return switch (face.getAxis()) {
			case X -> box.getYsize() * box.getZsize();
			case Y -> box.getXsize() * box.getZsize();
			case Z -> box.getXsize() * box.getYsize();
		};
	}

	private static double scaledMinimum(double minimum, double maximum, double ratio) {
		double center = (minimum + maximum) * 0.5;
		return center - (maximum - minimum) * ratio * 0.5;
	}

	private static double scaledMaximum(double minimum, double maximum, double ratio) {
		double center = (minimum + maximum) * 0.5;
		return center + (maximum - minimum) * ratio * 0.5;
	}

	public record Point3(double x, double y, double z) {
	}

	public enum ResolutionStatus {
		RESOLVED,
		INVALID_HIT,
		UNRESOLVED_FALLBACK
	}

	public record SurfaceResolution(
			ResolutionStatus status,
			Optional<FacePatch> patch
	) {
		public SurfaceResolution {
			Objects.requireNonNull(status, "status");
			Objects.requireNonNull(patch, "patch");
			if ((status == ResolutionStatus.RESOLVED) != patch.isPresent()) {
				throw new IllegalArgumentException(
						"Only RESOLVED surface results may contain a patch"
				);
			}
		}

		static SurfaceResolution resolved(FacePatch patch) {
			return new SurfaceResolution(
					ResolutionStatus.RESOLVED,
					Optional.of(Objects.requireNonNull(patch, "patch"))
			);
		}

		static SurfaceResolution invalidHit() {
			return new SurfaceResolution(
					ResolutionStatus.INVALID_HIT,
					Optional.empty()
			);
		}

		static SurfaceResolution unresolvedFallback() {
			return new SurfaceResolution(
					ResolutionStatus.UNRESOLVED_FALLBACK,
					Optional.empty()
			);
		}
	}

	public record FacePatch(
			BlockPos position,
			Direction face,
			double plane,
			double minX,
			double maxX,
			double minY,
			double maxY,
			double minZ,
			double maxZ
	) {
		public boolean accepts(BlockHitResult hit) {
			if (hit.getType() != HitResult.Type.BLOCK
					|| hit.isInside()
					|| hit.isWorldBorderHit()
					|| !position.equals(hit.getBlockPos())
					|| face != hit.getDirection()) {
				return false;
			}
			Vec3 localHit = hit.getLocation().subtract(
					position.getX(),
					position.getY(),
					position.getZ()
			);
			if (Math.abs(axisCoordinate(localHit, face) - plane) > FACE_MATCH_EPSILON) {
				return false;
			}
			return switch (face.getAxis()) {
				case X -> between(localHit.y, minY, maxY)
						&& between(localHit.z, minZ, maxZ);
				case Y -> between(localHit.x, minX, maxX)
						&& between(localHit.z, minZ, maxZ);
				case Z -> between(localHit.x, minX, maxX)
						&& between(localHit.y, minY, maxY);
			};
		}

		public Point3[] corners() {
			return switch (face.getAxis()) {
				case X -> new Point3[] {
						new Point3(plane, minY, minZ),
						new Point3(plane, maxY, minZ),
						new Point3(plane, maxY, maxZ),
						new Point3(plane, minY, maxZ)
				};
				case Y -> new Point3[] {
						new Point3(minX, plane, minZ),
						new Point3(maxX, plane, minZ),
						new Point3(maxX, plane, maxZ),
						new Point3(minX, plane, maxZ)
				};
				case Z -> new Point3[] {
						new Point3(minX, minY, plane),
						new Point3(maxX, minY, plane),
						new Point3(maxX, maxY, plane),
						new Point3(minX, maxY, plane)
				};
			};
		}
	}
}
