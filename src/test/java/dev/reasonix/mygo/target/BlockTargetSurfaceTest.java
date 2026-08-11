package dev.reasonix.mygo.target;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockTargetSurfaceTest {
	private static final double EPSILON = 1.0e-12;
	private static final BlockPos POSITION = new BlockPos(0, 0, 0);

	@Test
	void fullBlockFaceContractsAroundItsCenter() {
		BlockHitResult sourceHit = hit(new Vec3(1.0, 0.5, 0.5), Direction.EAST);
		BlockTargetSurface.FacePatch patch = BlockTargetSurface.resolve(
				Shapes.block(),
				sourceHit,
				0.5
		).orElseThrow();

		assertEquals(0.25, patch.minY(), EPSILON);
		assertEquals(0.75, patch.maxY(), EPSILON);
		assertEquals(0.25, patch.minZ(), EPSILON);
		assertEquals(0.75, patch.maxZ(), EPSILON);
		assertTrue(patch.accepts(sourceHit));
		assertFalse(patch.accepts(hit(new Vec3(1.0, 0.1, 0.5), Direction.EAST)));
	}

	@Test
	void allSixFacesResolveWithTheSameCenteredContract() {
		Direction[] faces = Direction.values();
		Vec3[] locations = {
				new Vec3(0.5, 0.0, 0.5),
				new Vec3(0.5, 1.0, 0.5),
				new Vec3(0.5, 0.5, 0.0),
				new Vec3(0.5, 0.5, 1.0),
				new Vec3(0.0, 0.5, 0.5),
				new Vec3(1.0, 0.5, 0.5)
		};

		for (int index = 0; index < faces.length; index++) {
			BlockHitResult source = hit(locations[index], faces[index]);
			BlockTargetSurface.FacePatch patch = BlockTargetSurface.resolve(
					Shapes.block(),
					source,
					0.5
			).orElseThrow();
			assertTrue(patch.accepts(source));
		}
	}

	@Test
	void halfBlockUsesItsActualTopSurface() {
		BlockTargetSurface.FacePatch patch = BlockTargetSurface.resolve(
				Shapes.box(0.0, 0.0, 0.0, 1.0, 0.5, 1.0),
				hit(new Vec3(0.5, 0.5, 0.5), Direction.UP),
				0.5
		).orElseThrow();

		assertEquals(0.5, patch.plane(), EPSILON);
		assertEquals(0.25, patch.minX(), EPSILON);
		assertEquals(0.75, patch.maxX(), EPSILON);
		assertEquals(0.25, patch.minZ(), EPSILON);
		assertEquals(0.75, patch.maxZ(), EPSILON);
	}

	@Test
	void unsupportedShapeIsExplicitFallbackInsteadOfImplicitMiss() {
		BlockTargetSurface.SurfaceResolution resolution =
				BlockTargetSurface.resolveDetailed(
						Shapes.empty(),
						hit(new Vec3(1.0, 0.5, 0.5), Direction.EAST),
						0.5
				);

		assertEquals(
				BlockTargetSurface.ResolutionStatus.UNRESOLVED_FALLBACK,
				resolution.status()
		);
		assertTrue(resolution.patch().isEmpty());
	}

	@Test
	void missInsideAndWorldBorderHitsAreRejectedBeforeShapeResolution() {
		BlockHitResult source = hit(new Vec3(1.0, 0.5, 0.5), Direction.EAST);
		BlockHitResult[] invalid = {
				BlockHitResult.miss(source.getLocation(), Direction.EAST, POSITION),
				new BlockHitResult(source.getLocation(), Direction.EAST, POSITION, true),
				source.hitBorder()
		};

		for (BlockHitResult hit : invalid) {
			BlockTargetSurface.SurfaceResolution resolution =
					BlockTargetSurface.resolveDetailed(Shapes.block(), hit, 0.5);
			assertEquals(
					BlockTargetSurface.ResolutionStatus.INVALID_HIT,
					resolution.status()
			);
			assertTrue(resolution.patch().isEmpty());
		}
	}

	@Test
	void patchRejectsAnotherFaceEvenAtTheSamePosition() {
		BlockTargetSurface.FacePatch patch = BlockTargetSurface.resolve(
				Shapes.block(),
				hit(new Vec3(1.0, 0.5, 0.5), Direction.EAST),
				0.65
		).orElseThrow();

		assertFalse(patch.accepts(hit(new Vec3(0.5, 1.0, 0.5), Direction.UP)));
	}

	@Test
	void patchRejectsAParallelFaceAtAnotherDepth() {
		BlockTargetSurface.FacePatch patch = BlockTargetSurface.resolve(
				Shapes.or(
						Shapes.box(0.0, 0.0, 0.0, 0.25, 1.0, 1.0),
						Shapes.box(0.75, 0.0, 0.0, 1.0, 1.0, 1.0)
				),
				hit(new Vec3(0.25, 0.5, 0.5), Direction.EAST),
				0.65
		).orElseThrow();

		assertTrue(patch.accepts(hit(new Vec3(0.25, 0.5, 0.5), Direction.EAST)));
		assertFalse(patch.accepts(hit(new Vec3(1.0, 0.5, 0.5), Direction.EAST)));
	}

	private static BlockHitResult hit(Vec3 location, Direction direction) {
		return new BlockHitResult(location, direction, POSITION, false);
	}
}
