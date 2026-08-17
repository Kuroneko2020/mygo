package dev.reasonix.mygo.crosshair;

import dev.reasonix.mygo.accuracy.CrosshairGapMath;
import dev.reasonix.mygo.config.CsCrosshairConfig;
import dev.reasonix.mygo.config.CsCrosshairStyle;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsCrosshairLayoutTest {
	private static final int COLOR = 0x7F12AB34;
	private static final int OUTLINE_COLOR = 0x40123456;
	private static final CrosshairGapMath.ProjectedGap MOVEMENT =
			new CrosshairGapMath.ProjectedGap(6, 8);

	@Test
	void styleTwoKeepsInnerSegmentsFixedAndMovesOnlyOuterSegments() {
		List<CsCrosshairRect> actual = compute(config(CsCrosshairStyle.STYLE_2_SPLIT));

		assertEquals(List.of(
				rect(45, 40, 2, 1), rect(37, 40, 2, 1),
				rect(54, 40, 2, 1), rect(62, 40, 2, 1),
				rect(50, 35, 1, 2), rect(50, 25, 1, 2),
				rect(50, 44, 1, 2), rect(50, 54, 1, 2)
		), actual);
	}

	@Test
	void styleThreeMovesCompleteArmsOnEachProjectedAxis() {
		assertEquals(List.of(
				rect(37, 40, 4, 1),
				rect(60, 40, 4, 1),
				rect(50, 25, 1, 4),
				rect(50, 52, 1, 4)
		), compute(config(CsCrosshairStyle.STYLE_3_DYNAMIC)));
	}

	@Test
	void styleFourIgnoresMovementAndUsesOnlyBaseGap() {
		assertEquals(List.of(
				rect(43, 40, 4, 1),
				rect(54, 40, 4, 1),
				rect(50, 33, 1, 4),
				rect(50, 44, 1, 4)
		), compute(config(CsCrosshairStyle.STYLE_4_STATIC)));
	}

	@Test
	void styleFiveIgnoresMovementAndUsesActionPulseOnBothAxes() {
		assertEquals(List.of(
				rect(37, 40, 4, 1),
				rect(60, 40, 4, 1),
				rect(50, 27, 1, 4),
				rect(50, 50, 1, 4)
		), CsCrosshairLayout.compute(
				100, 80, 50, 40,
				config(CsCrosshairStyle.STYLE_5_LEGACY),
				MOVEMENT,
				6.0
		));
	}

	@Test
	void tStyleRemovesOnlyTheUpperArmAndCenterDotRemainsCentered() {
		CsCrosshairConfig config = new CsCrosshairConfig(
				CsCrosshairStyle.STYLE_4_STATIC,
				4.0, 1.0, 3.0,
				true, true, 1.0,
				COLOR, false, OUTLINE_COLOR, 1.0
		);

		assertEquals(List.of(
				rect(43, 40, 4, 1),
				rect(54, 40, 4, 1),
				rect(50, 44, 1, 4),
				rect(50, 40, 1, 1)
		), compute(config));
	}

	@Test
	void outlinesUseConfiguredColorBeforeAlphaPreservingBodyCommands() {
		CsCrosshairConfig config = new CsCrosshairConfig(
				CsCrosshairStyle.STYLE_4_STATIC,
				4.0, 1.0, 3.0,
				false, true, 1.0,
				COLOR, true, OUTLINE_COLOR, 1.0
		);

		assertEquals(List.of(
				new CsCrosshairRect(42, 39, 6, 3, OUTLINE_COLOR),
				new CsCrosshairRect(53, 39, 6, 3, OUTLINE_COLOR),
				new CsCrosshairRect(49, 32, 3, 6, OUTLINE_COLOR),
				new CsCrosshairRect(49, 43, 3, 6, OUTLINE_COLOR),
				new CsCrosshairRect(49, 39, 3, 3, OUTLINE_COLOR),
				rect(43, 40, 4, 1),
				rect(54, 40, 4, 1),
				rect(50, 33, 1, 4),
				rect(50, 44, 1, 4),
				rect(50, 40, 1, 1)
		), compute(config));
		List<CsCrosshairRect> commands = compute(config);
		assertEquals(OUTLINE_COLOR, commands.getFirst().argb());
		assertEquals(COLOR, commands.get(commands.size() / 2).argb());
	}

	@Test
	void negativeGapMayOverlapTheCenterWithoutChangingTheConfiguredColor() {
		CsCrosshairConfig config = new CsCrosshairConfig(
				CsCrosshairStyle.STYLE_4_STATIC,
				4.0, 1.0, -2.0,
				false, false, 1.0,
				COLOR, false, OUTLINE_COLOR, 1.0
		);

		assertEquals(List.of(
				rect(48, 40, 4, 1),
				rect(49, 40, 4, 1),
				rect(50, 38, 1, 4),
				rect(50, 39, 1, 4)
		), compute(config));
	}

	@Test
	void oddThicknessStaysCenteredWhileEvenThicknessUsesCenterParity() {
		CsCrosshairConfig even = new CsCrosshairConfig(
				CsCrosshairStyle.STYLE_4_STATIC,
				1.0, 2.0, 0.0,
				false, false, 1.0,
				COLOR, false, OUTLINE_COLOR, 1.0
		);
		CsCrosshairConfig odd = new CsCrosshairConfig(
				CsCrosshairStyle.STYLE_4_STATIC,
				0.5, 3.0, 0.0,
				false, false, 1.0,
				COLOR, false, OUTLINE_COLOR, 1.0
		);

		assertEquals(new CsCrosshairRect(49, 40, 1, 2, COLOR), compute(even).getFirst());
		assertEquals(new CsCrosshairRect(49, 39, 1, 3, COLOR), compute(odd).getFirst());
		assertEquals(new CsCrosshairRect(50, 39, 2, 1, COLOR), compute(even).get(2));
		assertEquals(new CsCrosshairRect(49, 39, 3, 1, COLOR), compute(odd).get(2));
	}

	@Test
	void adjacentCentersReuseEvenThicknessAndDotCoverageWithoutOneSidedBias() {
		CsCrosshairConfig even = new CsCrosshairConfig(
				CsCrosshairStyle.STYLE_4_STATIC,
				1.0, 2.0, 0.0,
				false, true, 2.0,
				COLOR, false, OUTLINE_COLOR, 1.0
		);

		assertEquals(List.of(
				rect(49, 40, 1, 2), rect(51, 40, 1, 2),
				rect(50, 39, 2, 1), rect(50, 41, 2, 1),
				rect(50, 40, 2, 2)
		), CsCrosshairLayout.compute(
				100, 80, 50, 40, even,
				new CrosshairGapMath.ProjectedGap(0, 0), 0.0
		));
		assertEquals(List.of(
				rect(50, 40, 1, 2), rect(52, 40, 1, 2),
				rect(50, 40, 2, 1), rect(50, 42, 2, 1),
				rect(50, 40, 2, 2)
		), CsCrosshairLayout.compute(
				100, 80, 51, 41, even,
				new CrosshairGapMath.ProjectedGap(0, 0), 0.0
		));
	}

	@Test
	void everyCommandIsClippedAndTheReturnedListIsImmutable() {
		CsCrosshairConfig config = new CsCrosshairConfig(
				CsCrosshairStyle.STYLE_4_STATIC,
				4.0, 3.0, 0.0,
				false, false, 1.0,
				COLOR, false, OUTLINE_COLOR, 1.0
		);
		List<CsCrosshairRect> actual = CsCrosshairLayout.compute(
				3, 3, 1, 1, config,
				new CrosshairGapMath.ProjectedGap(0, 0),
				0.0
		);

		assertEquals(List.of(
				new CsCrosshairRect(0, 0, 1, 3, COLOR),
				new CsCrosshairRect(2, 0, 1, 3, COLOR),
				new CsCrosshairRect(0, 0, 3, 1, COLOR),
				new CsCrosshairRect(0, 2, 3, 1, COLOR)
		), actual);
		assertThrows(UnsupportedOperationException.class, () -> actual.add(rect(0, 0, 1, 1)));
	}

	@Test
	void extremeCentersAndProjectedGapsNeverOverflow() {
		CsCrosshairConfig config = config(CsCrosshairStyle.STYLE_3_DYNAMIC);
		CrosshairGapMath.ProjectedGap maximum = new CrosshairGapMath.ProjectedGap(
				Integer.MAX_VALUE,
				Integer.MAX_VALUE
		);

		List<CsCrosshairRect> positive = assertDoesNotThrow(() -> CsCrosshairLayout.compute(
				100, 80, Integer.MAX_VALUE, Integer.MAX_VALUE,
				config, maximum, 0.0
		));
		List<CsCrosshairRect> negative = assertDoesNotThrow(() -> CsCrosshairLayout.compute(
				100, 80, Integer.MIN_VALUE, Integer.MIN_VALUE,
				config, maximum, 0.0
		));

		assertTrue(positive.stream().allMatch(CsCrosshairLayoutTest::insideViewport));
		assertTrue(negative.stream().allMatch(CsCrosshairLayoutTest::insideViewport));
	}

	private static List<CsCrosshairRect> compute(CsCrosshairConfig config) {
		return CsCrosshairLayout.compute(100, 80, 50, 40, config, MOVEMENT, 0.0);
	}

	private static CsCrosshairConfig config(CsCrosshairStyle style) {
		return new CsCrosshairConfig(
				style,
				4.0, 1.0, 3.0,
				false, false, 1.0,
				COLOR, false, OUTLINE_COLOR, 1.0
		);
	}

	private static CsCrosshairRect rect(int x, int y, int width, int height) {
		return new CsCrosshairRect(x, y, width, height, COLOR);
	}

	private static boolean insideViewport(CsCrosshairRect rect) {
		return rect.x() >= 0 && rect.y() >= 0
				&& (long) rect.x() + rect.width() <= 100L
				&& (long) rect.y() + rect.height() <= 80L;
	}
}
