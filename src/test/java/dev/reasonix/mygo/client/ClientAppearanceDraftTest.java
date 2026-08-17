package dev.reasonix.mygo.client;

import dev.reasonix.mygo.config.ClientAppearanceConfig;
import dev.reasonix.mygo.config.ConfigFormat;
import dev.reasonix.mygo.config.CsCrosshairConfig;
import dev.reasonix.mygo.config.CsCrosshairStyle;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.DoubleFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientAppearanceDraftTest {
	@Test
	void changingOneCsFieldPreservesEveryOtherCsFrameMarkerAndSoundField() {
		ClientAppearanceConfig original = nonDefaultAppearance();

		ClientAppearanceConfig changed = ClientAppearanceDraft.from(original)
				.withLength(12.5)
				.toConfig();

		assertEquals(12.5, changed.csCrosshair().length());
		assertEquals(original.csCrosshair().style(), changed.csCrosshair().style());
		assertEquals(original.csCrosshair().thickness(), changed.csCrosshair().thickness());
		assertEquals(original.csCrosshair().gap(), changed.csCrosshair().gap());
		assertEquals(original.csCrosshair().tStyle(), changed.csCrosshair().tStyle());
		assertEquals(original.csCrosshair().centerDot(), changed.csCrosshair().centerDot());
		assertEquals(original.csCrosshair().centerDotSize(), changed.csCrosshair().centerDotSize());
		assertEquals(original.csCrosshair().colorArgb(), changed.csCrosshair().colorArgb());
		assertEquals(original.csCrosshair().outline(), changed.csCrosshair().outline());
		assertEquals(
				original.csCrosshair().outlineColorArgb(),
				changed.csCrosshair().outlineColorArgb()
		);
		assertEquals(
				original.csCrosshair().outlineThickness(),
				changed.csCrosshair().outlineThickness()
		);
		assertEquals(original.frameColor(), changed.frameColor());
		assertEquals(original.frameWidthMultiplier(), changed.frameWidthMultiplier());
		assertEquals(original.actionMarkerEnabled(), changed.actionMarkerEnabled());
		assertEquals(
				original.actionMarkerDurationSeconds(),
				changed.actionMarkerDurationSeconds()
		);
		assertEquals(original.acceptedMarkerColor(), changed.acceptedMarkerColor());
		assertEquals(original.rejectedMarkerColor(), changed.rejectedMarkerColor());
		assertEquals(original.counterStopSoundEnabled(), changed.counterStopSoundEnabled());
		assertEquals(original.counterStopSoundVolume(), changed.counterStopSoundVolume());
	}

	@Test
	void fieldSpecificMethodsComposeWithoutDroppingUneditedValues() {
		ClientAppearanceConfig changed = ClientAppearanceDraft.from(nonDefaultAppearance())
				.withAppearanceEnabled(true)
				.withCsCrosshairEnabled(false)
				.withStyle(CsCrosshairStyle.STYLE_4_STATIC)
				.withThickness(8.0)
				.withGap(32.0)
				.withTStyle(false)
				.withCsCenterDot(false)
				.withOutline(true)
				.withVanillaDynamicSpread(true)
				.withVanillaCenterDot(false)
				.withBlockTargetFrame(true)
				.withFullSizeFrame(false)
				.withFrameWidth(1.5F)
				.withActionMarker(true)
				.withActionMarkerDuration(0.5)
				.withCounterStopSoundEnabled(true)
				.withCounterStopSoundVolume(0.25)
				.toConfig();

		assertTrue(changed.appearanceEnabled());
		assertFalse(changed.csCrosshairEnabled());
		assertEquals(CsCrosshairStyle.STYLE_4_STATIC, changed.csCrosshair().style());
		assertEquals(6.5, changed.csCrosshair().length());
		assertEquals(8.0, changed.csCrosshair().thickness());
		assertEquals(32.0, changed.csCrosshair().gap());
		assertFalse(changed.csCrosshair().tStyle());
		assertFalse(changed.csCrosshair().centerDot());
		assertEquals(0x7F123456, changed.csCrosshair().colorArgb());
		assertTrue(changed.csCrosshair().outline());
		assertEquals(0x40123456, changed.csCrosshair().outlineColorArgb());
		assertTrue(changed.vanillaCrosshairDynamicSpreadEnabled());
		assertFalse(changed.centerDotEnabled());
		assertTrue(changed.blockTargetFrameEnabled());
		assertFalse(changed.showFullSizeFrame());
		assertEquals(1.5F, changed.frameWidthMultiplier());
		assertTrue(changed.actionMarkerEnabled());
		assertEquals(0.5, changed.actionMarkerDurationSeconds());
		assertTrue(changed.counterStopSoundEnabled());
		assertEquals(0.25, changed.counterStopSoundVolume());
	}

	@Test
	void liveSliderUpdatesComposeAgainstTheLatestDraftInsteadOfTheOpeningSnapshot() {
		AtomicReference<ClientAppearanceDraft> draft = new AtomicReference<>(
				ClientAppearanceDraft.from(nonDefaultAppearance())
		);
		DoubleFunction<ClientAppearanceDraft> markerDuration =
				ClientAppearanceConfigScreen.liveDoubleUpdate(
						draft::get,
						ClientAppearanceDraft::withActionMarkerDuration
				);
		DoubleFunction<ClientAppearanceDraft> soundVolume =
				ClientAppearanceConfigScreen.liveDoubleUpdate(
						draft::get,
						ClientAppearanceDraft::withCounterStopSoundVolume
				);

		draft.set(draft.get().withLength(12.5));
		draft.set(markerDuration.apply(0.5));
		draft.set(draft.get().withFrameWidth(1.5F));
		draft.set(soundVolume.apply(0.25));

		ClientAppearanceConfig changed = draft.get().toConfig();
		assertEquals(12.5, changed.csCrosshair().length());
		assertEquals(1.5F, changed.frameWidthMultiplier());
		assertEquals(0.5, changed.actionMarkerDurationSeconds());
		assertEquals(0.25, changed.counterStopSoundVolume());
	}

	@Test
	void colorSettersChangeOnlyTheirTargetAndComposeWithoutReplacingTheOpeningSnapshot() {
		ClientAppearanceConfig original = nonDefaultAppearance();
		ClientAppearanceDraft draft = ClientAppearanceDraft.from(original);

		assertEquals(
				withColors(original, 0x11223344, original.csCrosshair().outlineColorArgb(),
						original.frameColor(), original.acceptedMarkerColor(), original.rejectedMarkerColor()),
				draft.withCsColor(0x11223344).toConfig()
		);
		assertEquals(
				withColors(original, original.csCrosshair().colorArgb(), 0x55667788,
						original.frameColor(), original.acceptedMarkerColor(), original.rejectedMarkerColor()),
				draft.withCsOutlineColor(0x55667788).toConfig()
		);
		assertEquals(
				withColors(original, original.csCrosshair().colorArgb(), original.csCrosshair().outlineColorArgb(),
						0x99AABBCC, original.acceptedMarkerColor(), original.rejectedMarkerColor()),
				draft.withFrameColor(0x99AABBCC).toConfig()
		);
		assertEquals(
				withColors(original, original.csCrosshair().colorArgb(), original.csCrosshair().outlineColorArgb(),
						original.frameColor(), 0xDDEEFF00, original.rejectedMarkerColor()),
				draft.withAcceptedMarkerColor(0xDDEEFF00).toConfig()
		);
		assertEquals(
				withColors(original, original.csCrosshair().colorArgb(), original.csCrosshair().outlineColorArgb(),
						original.frameColor(), original.acceptedMarkerColor(), 0x13579BDF),
				draft.withRejectedMarkerColor(0x13579BDF).toConfig()
		);

		ClientAppearanceDraft edited = draft
				.withCsColor(0x11223344)
				.withCsOutlineColor(0x55667788)
				.withFrameColor(0x99AABBCC)
				.withAcceptedMarkerColor(0xDDEEFF00)
				.withRejectedMarkerColor(0x13579BDF);
		assertEquals(
				withColors(original, 0x11223344, 0x55667788, 0x99AABBCC, 0xDDEEFF00, 0x13579BDF),
				edited.toConfig()
		);

		ClientAppearanceConfig reset = edited.reset().toConfig();
		assertEquals(ClientAppearanceConfig.defaults().csCrosshair().colorArgb(), reset.csCrosshair().colorArgb());
		assertEquals(
				ClientAppearanceConfig.defaults().csCrosshair().outlineColorArgb(),
				reset.csCrosshair().outlineColorArgb()
		);
		assertEquals(ClientAppearanceConfig.defaults().frameColor(), reset.frameColor());
		assertEquals(ClientAppearanceConfig.defaults().acceptedMarkerColor(), reset.acceptedMarkerColor());
		assertEquals(ClientAppearanceConfig.defaults().rejectedMarkerColor(), reset.rejectedMarkerColor());
		assertEquals(original, edited.cancelledConfig());
		assertEquals(original, edited.reset().cancelledConfig());
	}

	@Test
	void resetUsesVersionThreeDefaultsWhileCancelAlwaysRestoresTheOpeningSnapshot() {
		ClientAppearanceConfig original = nonDefaultAppearance();
		ClientAppearanceDraft edited = ClientAppearanceDraft.from(original)
				.withStyle(CsCrosshairStyle.STYLE_3_DYNAMIC)
				.withLength(20.0)
				.withCounterStopSoundVolume(0.1);

		assertEquals(ClientAppearanceConfig.defaults(), edited.reset().toConfig());
		assertEquals(3, edited.reset().toConfig().formatVersion());
		assertEquals(original, edited.cancelledConfig());
		assertEquals(original, edited.reset().cancelledConfig());
	}

	private static ClientAppearanceConfig nonDefaultAppearance() {
		CsCrosshairConfig crosshair = new CsCrosshairConfig(
				CsCrosshairStyle.STYLE_5_LEGACY,
				6.5,
				3.0,
				-2.0,
				true,
				true,
				2.0,
				0x7F123456,
				false,
				0x40123456,
				4.0
		);
		return new ClientAppearanceConfig(
				ConfigFormat.CURRENT_VERSION,
				false,
				true,
				crosshair,
				false,
				true,
				false,
				true,
				0x12345678,
				2.5F,
				false,
				0.35,
				0x01020304,
				0x05060708,
				false,
				0.75
		);
	}

	private static ClientAppearanceConfig withColors(
			ClientAppearanceConfig source,
			int csColor,
			int csOutlineColor,
			int frameColor,
			int acceptedMarkerColor,
			int rejectedMarkerColor
	) {
		CsCrosshairConfig crosshair = source.csCrosshair();
		return new ClientAppearanceConfig(
				source.formatVersion(),
				source.appearanceEnabled(),
				source.csCrosshairEnabled(),
				new CsCrosshairConfig(
						crosshair.style(), crosshair.length(), crosshair.thickness(), crosshair.gap(),
						crosshair.tStyle(), crosshair.centerDot(), crosshair.centerDotSize(), csColor,
						crosshair.outline(), csOutlineColor, crosshair.outlineThickness()
				),
				source.vanillaCrosshairDynamicSpreadEnabled(),
				source.centerDotEnabled(),
				source.blockTargetFrameEnabled(),
				source.showFullSizeFrame(),
				frameColor,
				source.frameWidthMultiplier(),
				source.actionMarkerEnabled(),
				source.actionMarkerDurationSeconds(),
				acceptedMarkerColor,
				rejectedMarkerColor,
				source.counterStopSoundEnabled(),
				source.counterStopSoundVolume()
		);
	}
}
