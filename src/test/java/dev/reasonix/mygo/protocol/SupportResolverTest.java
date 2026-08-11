package dev.reasonix.mygo.protocol;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SupportResolverTest {
	@Test
	void solidGroundWinsForShiftEdgesAndClimbableBottoms() {
		SupportResolution edge = SupportResolver.resolve(facts(false, true, false, false));
		SupportResolution ladderBottom = SupportResolver.resolve(facts(false, true, true, false));

		assertFalse(edge.airborne());
		assertEquals(SupportKind.SOLID_GROUND, edge.kind());
		assertFalse(ladderBottom.airborne());
		assertEquals(SupportKind.SOLID_GROUND, ladderBottom.kind());
	}

	@Test
	void unmountedClimbableFluidAndFallFlyingRemainAirborne() {
		SupportResolution climbable = SupportResolver.resolve(facts(false, false, true, false));
		SupportResolution fluid = SupportResolver.resolve(facts(false, false, false, true));
		SupportResolution flying = SupportResolver.resolve(new SupportFacts(
				false,
				true,
				false,
				false,
				false,
				false,
				true
		));

		assertTrue(climbable.airborne());
		assertEquals(SupportKind.CLIMBABLE, climbable.kind());
		assertTrue(fluid.airborne());
		assertEquals(SupportKind.FLUID, fluid.kind());
		assertTrue(flying.airborne());
		assertEquals(SupportKind.AIRBORNE, flying.kind());
	}

	@Test
	void mountedFluidRailAndTaggedBlocksArePhysicalSupport() {
		SupportResolution fluid = SupportResolver.resolve(facts(true, false, false, true));
		SupportResolution rail = SupportResolver.resolve(new SupportFacts(
				true,
				false,
				false,
				false,
				true,
				false,
				false
		));
		SupportResolution tagged = SupportResolver.resolve(new SupportFacts(
				true,
				false,
				false,
				false,
				false,
				true,
				false
		));

		assertFalse(fluid.airborne());
		assertEquals(SupportKind.FLUID, fluid.kind());
		assertFalse(rail.airborne());
		assertEquals(SupportKind.RAIL, rail.kind());
		assertFalse(tagged.airborne());
		assertEquals(SupportKind.VEHICLE_SUPPORT, tagged.kind());
	}

	@Test
	void unsupportedVehicleIsAirborne() {
		SupportResolution resolution = SupportResolver.resolve(facts(true, false, false, false));

		assertTrue(resolution.airborne());
		assertEquals(SupportKind.AIRBORNE, resolution.kind());
	}

	private static SupportFacts facts(
			boolean mounted,
			boolean solid,
			boolean climbable,
			boolean fluid
	) {
		return new SupportFacts(mounted, solid, climbable, fluid, false, false, false);
	}
}
