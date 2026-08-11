package dev.reasonix.mygo.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrosshairRenderModeTest {
	@Test
	void appearanceAndVanillaFallbackConditionsAlwaysSelectOriginalRendering() {
		assertEquals(CrosshairRenderMode.VANILLA_ORIGINAL, decide(false, false, true, true, true, true, false, false, true));
		assertEquals(CrosshairRenderMode.VANILLA_ORIGINAL, decide(true, true, true, false, true, true, false, false, true));
		assertEquals(CrosshairRenderMode.VANILLA_ORIGINAL, decide(true, true, true, true, false, true, false, false, true));
		assertEquals(CrosshairRenderMode.VANILLA_ORIGINAL, decide(true, true, true, true, true, false, false, false, true));
		assertEquals(CrosshairRenderMode.VANILLA_ORIGINAL, decide(true, true, true, true, true, true, true, false, true));
		assertEquals(CrosshairRenderMode.VANILLA_ORIGINAL, decide(true, true, true, true, true, true, false, true, true));
	}

	@Test
	void csCustomWinsOverVanillaSpreadButNeedsProjection() {
		assertEquals(CrosshairRenderMode.CS_CUSTOM, decide(true, true, true, true, true, true, false, false, true));
		assertEquals(CrosshairRenderMode.CS_CUSTOM, decide(true, true, false, true, true, true, false, false, true));
		assertEquals(CrosshairRenderMode.VANILLA_ORIGINAL, decide(true, true, true, true, true, true, false, false, false));
	}

	@Test
	void vanillaSpreadPreservesTheExistingZeroGapPathWithoutProjection() {
		assertEquals(CrosshairRenderMode.VANILLA_SPREAD, decide(true, false, false, true, true, true, false, false, false));
		assertEquals(CrosshairRenderMode.VANILLA_SPREAD, decide(true, false, true, true, true, true, false, false, true));
		assertEquals(CrosshairRenderMode.VANILLA_ORIGINAL, decide(true, false, true, true, true, true, false, false, false));
	}

	@Test
	void onlyCustomModesDrawTheAttackIndicatorAfterTheirCrosshair() {
		assertFalse(CrosshairRenderMode.VANILLA_ORIGINAL.drawAttackIndicatorAfterCrosshair());
		assertTrue(CrosshairRenderMode.VANILLA_SPREAD.drawAttackIndicatorAfterCrosshair());
		assertTrue(CrosshairRenderMode.CS_CUSTOM.drawAttackIndicatorAfterCrosshair());
	}

	private static CrosshairRenderMode decide(
			boolean appearanceEnabled,
			boolean csEnabled,
			boolean dynamicSpreadEnabled,
			boolean playerAvailable,
			boolean gameModeAvailable,
			boolean firstPerson,
			boolean spectator,
			boolean threeDimensionalDebugCrosshair,
			boolean projectionUsable
	) {
		return CrosshairRenderMode.decide(new CrosshairRenderMode.Conditions(
				appearanceEnabled,
				csEnabled,
				dynamicSpreadEnabled,
				playerAvailable,
				gameModeAvailable,
				firstPerson,
				spectator,
				threeDimensionalDebugCrosshair,
				projectionUsable
		));
	}
}
