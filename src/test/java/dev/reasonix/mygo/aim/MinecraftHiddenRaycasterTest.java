package dev.reasonix.mygo.aim;

import dev.reasonix.mygo.protocol.AimProbeFace;
import dev.reasonix.mygo.protocol.AimProbeRegionStatus;
import dev.reasonix.mygo.target.BlockTargetProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinecraftHiddenRaycasterTest {
	private static final double MAX_GROUND_SLOPE = Math.tan(Math.toRadians(15.0));

	@Test
	void entityMustBeStrictlyCloserThanBlock() {
		assertTrue(MinecraftHiddenRaycaster.entityWins(8.99, 9.0));
		assertFalse(MinecraftHiddenRaycaster.entityWins(9.0, 9.0));
		assertFalse(MinecraftHiddenRaycaster.entityWins(9.01, 9.0));
	}

	@Test
	void selectedHitUsesItsOwnStrictInteractionRange() {
		Vec3 origin = Vec3.ZERO;
		BlockHitResult selected = new BlockHitResult(
				new Vec3(0.0, 0.0, 4.0),
				Direction.NORTH,
				new BlockPos(0, 0, 4),
				false
		);

		assertSame(
				selected,
				MinecraftHiddenRaycaster.filterHitResult(
						selected,
						origin,
						4.0001
				)
		);
		HitResult equalRange = MinecraftHiddenRaycaster.filterHitResult(
				selected,
				origin,
				4.0
		);
		assertEquals(HitResult.Type.MISS, equalRange.getType());
		assertEquals(selected.getLocation(), equalRange.getLocation());
	}

	@Test
	void dynamicRegionUsesTotalSlopeAndGroundMaximum() {
		BlockTargetProfile profile = BlockTargetProfile.defaults();
		BlockHitResult center = northFaceHit(0.5, 0.5);
		BlockHitResult edge = northFaceHit(0.1, 0.5);

		assertEquals(
				AimProbeRegionStatus.ACCEPTED,
				MinecraftHiddenRaycaster.regionStatus(
						Shapes.block(),
						center,
						MAX_GROUND_SLOPE,
						MAX_GROUND_SLOPE,
						profile
				)
		);
		assertEquals(
				AimProbeRegionStatus.OUTSIDE,
				MinecraftHiddenRaycaster.regionStatus(
						Shapes.block(),
						edge,
						MAX_GROUND_SLOPE,
						MAX_GROUND_SLOPE,
						profile
				)
		);
		assertEquals(
				AimProbeRegionStatus.ACCEPTED,
				MinecraftHiddenRaycaster.regionStatus(
						Shapes.block(),
						edge,
						0.0,
						MAX_GROUND_SLOPE,
						profile
				)
		);
	}

	@Test
	void unresolvedSurfaceIsExplicitConservativeFallback() {
		assertEquals(
				AimProbeRegionStatus.UNRESOLVED_FALLBACK,
				MinecraftHiddenRaycaster.regionStatus(
						Shapes.empty(),
						northFaceHit(0.5, 0.5),
						MAX_GROUND_SLOPE,
						MAX_GROUND_SLOPE,
						BlockTargetProfile.defaults()
				)
		);
	}

	@Test
	void mapsEveryMinecraftFaceToStableProbeFace() {
		assertEquals(AimProbeFace.DOWN, MinecraftHiddenRaycaster.toProbeFace(Direction.DOWN));
		assertEquals(AimProbeFace.UP, MinecraftHiddenRaycaster.toProbeFace(Direction.UP));
		assertEquals(AimProbeFace.NORTH, MinecraftHiddenRaycaster.toProbeFace(Direction.NORTH));
		assertEquals(AimProbeFace.SOUTH, MinecraftHiddenRaycaster.toProbeFace(Direction.SOUTH));
		assertEquals(AimProbeFace.WEST, MinecraftHiddenRaycaster.toProbeFace(Direction.WEST));
		assertEquals(AimProbeFace.EAST, MinecraftHiddenRaycaster.toProbeFace(Direction.EAST));
	}

	@Test
	void rejectsNonFiniteOrNegativeSelectionInputs() {
		assertThrows(
				IllegalArgumentException.class,
				() -> MinecraftHiddenRaycaster.entityWins(Double.NaN, 1.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> MinecraftHiddenRaycaster.entityWins(1.0, -1.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> MinecraftHiddenRaycaster.filterHitResult(
						northFaceHit(0.5, 0.5),
						Vec3.ZERO,
						Double.POSITIVE_INFINITY
				)
		);
	}

	private static BlockHitResult northFaceHit(double x, double y) {
		return new BlockHitResult(
				new Vec3(x, y, 0.0),
				Direction.NORTH,
				BlockPos.ZERO,
				false
		);
	}
}
