package dev.reasonix.mygo.config;

import dev.reasonix.mygo.accuracy.AccuracyProfile;
import dev.reasonix.mygo.target.BlockTargetProfile;
import dev.reasonix.mygo.target.BlockTargetRegionMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigModelsTest {
	@Test
	void failClosedGameplayDefaultsKeepPresentationParametersButDisableAuthority() {
		GameplayConfig normal = GameplayConfig.defaults();
		GameplayConfig safe = GameplayConfig.safeDisabledDefaults();
		assertFalse(safe.gameplayEnabled());
		assertEquals(normal.accuracy(), safe.accuracy());
		assertEquals(normal.blockTarget(), safe.blockTarget());
	}

	@Test
	void invalidPrimaryAndBackupSelectFailClosedLiveGameplay() {
		ConfigLoadResult<GameplayConfig> invalid = new ConfigLoadResult<>(
				GameplayConfig.defaults(),
				ConfigLoadResult.Source.DEFAULTS_INVALID,
				true,
				"both invalid"
		);
		assertFalse(MyGoConfigs.effectiveGameplay(invalid).gameplayEnabled());

		ConfigLoadResult<GameplayConfig> missing = new ConfigLoadResult<>(
				GameplayConfig.defaults(),
				ConfigLoadResult.Source.DEFAULTS_MISSING,
				true,
				"both missing"
		);
		assertTrue(MyGoConfigs.effectiveGameplay(missing).gameplayEnabled());
	}

	@Test
	void gameplayDefaultsOwnAllAuthoritativeParameters() {
		GameplayConfig config = GameplayConfig.defaults();

		assertEquals(ConfigFormat.CURRENT_VERSION, config.formatVersion());
		assertTrue(config.gameplayEnabled());
		assertTrue(config.leftClickRandomizationEnabled());
		assertTrue(config.rightClickRandomizationEnabled());
		assertEquals(GameplayConfig.DEFAULT_REFERENCE_SPEED, config.accuracy().referenceSpeed());
		assertEquals(
				GameplayConfig.DEFAULT_JUMP_VERTICAL_REFERENCE,
				config.accuracy().jumpVerticalReference()
		);
		assertEquals(BlockTargetRegionMode.DYNAMIC, config.blockTarget().mode());
		assertEquals(0.40, config.blockTarget().dynamicMinimumSideLengthRatio());
	}

	@Test
	void clientDefaultsContainPresentationPreferencesOnly() {
		ClientAppearanceConfig config = ClientAppearanceConfig.defaults();

		assertEquals(ConfigFormat.CURRENT_VERSION, config.formatVersion());
		assertTrue(config.appearanceEnabled());
		assertFalse(config.csCrosshairEnabled());
		assertEquals(CsCrosshairConfig.defaults(), config.csCrosshair());
		assertTrue(config.vanillaCrosshairDynamicSpreadEnabled());
		assertFalse(config.centerDotEnabled());
		assertTrue(config.blockTargetFrameEnabled());
		assertFalse(config.showFullSizeFrame());
		assertEquals(0xCC55FFFF, config.frameColor());
		assertEquals(1.0F, config.frameWidthMultiplier());
		assertTrue(config.actionMarkerEnabled());
		assertEquals(0.12, config.actionMarkerDurationSeconds());
		assertEquals(0xEEFFFFFF, config.acceptedMarkerColor());
		assertEquals(0xEEFF5555, config.rejectedMarkerColor());
		assertTrue(config.counterStopSoundEnabled());
		assertEquals(1.0, config.counterStopSoundVolume());
	}

	@Test
	void csCrosshairDefaultsMatchTheFrozenStageElevenContract() {
		CsCrosshairConfig config = CsCrosshairConfig.defaults();

		assertEquals(CsCrosshairStyle.STYLE_2_SPLIT, config.style());
		assertEquals(4.0, config.length());
		assertEquals(1.0, config.thickness());
		assertEquals(3.0, config.gap());
		assertFalse(config.tStyle());
		assertFalse(config.centerDot());
		assertEquals(1.0, config.centerDotSize());
		assertEquals(0xFF00FF00, config.colorArgb());
		assertTrue(config.outline());
		assertEquals(0xFF000000, config.outlineColorArgb());
		assertEquals(1.0, config.outlineThickness());
	}

	@Test
	void csCrosshairRejectsNullStyleAndInvalidNumericFields() {
		CsCrosshairConfig defaults = CsCrosshairConfig.defaults();

		assertThrows(NullPointerException.class, () -> new CsCrosshairConfig(
				null,
				defaults.length(),
				defaults.thickness(),
				defaults.gap(),
				defaults.tStyle(),
				defaults.centerDot(),
				defaults.centerDotSize(),
				defaults.colorArgb(),
				defaults.outline(),
				defaults.outlineColorArgb(),
				defaults.outlineThickness()
		));

		assertRejectsLength(Double.NaN);
		assertRejectsLength(Double.POSITIVE_INFINITY);
		assertRejectsLength(0.49);
		assertRejectsLength(32.01);
		assertRejectsThickness(Double.NaN);
		assertRejectsThickness(Double.NEGATIVE_INFINITY);
		assertRejectsThickness(0.99);
		assertRejectsThickness(8.01);
		assertRejectsGap(Double.NaN);
		assertRejectsGap(Double.POSITIVE_INFINITY);
		assertRejectsGap(-8.01);
		assertRejectsGap(32.01);
		assertRejectsCenterDotSize(Double.NaN);
		assertRejectsCenterDotSize(Double.POSITIVE_INFINITY);
		assertRejectsCenterDotSize(0.99);
		assertRejectsCenterDotSize(8.01);
		assertRejectsOutlineThickness(Double.NaN);
		assertRejectsOutlineThickness(Double.POSITIVE_INFINITY);
		assertRejectsOutlineThickness(0.99);
		assertRejectsOutlineThickness(4.01);
	}

	@Test
	void csCrosshairAcceptsEveryInclusiveNumericBoundaryAndArgbBitPattern() {
		CsCrosshairConfig minimum = new CsCrosshairConfig(
				CsCrosshairStyle.STYLE_3_DYNAMIC,
				0.5,
				1.0,
				-8.0,
				true,
				true,
				1.0,
				Integer.MIN_VALUE,
				false,
				0,
				1.0
		);
		CsCrosshairConfig maximum = new CsCrosshairConfig(
				CsCrosshairStyle.STYLE_5_LEGACY,
				32.0,
				8.0,
				32.0,
				false,
				false,
				8.0,
				Integer.MAX_VALUE,
				true,
				Integer.MIN_VALUE,
				4.0
		);

		assertEquals(-8.0, minimum.gap());
		assertEquals(Integer.MIN_VALUE, minimum.colorArgb());
		assertEquals(0, minimum.outlineColorArgb());
		assertEquals(32.0, maximum.length());
		assertEquals(Integer.MAX_VALUE, maximum.colorArgb());
		assertEquals(Integer.MIN_VALUE, maximum.outlineColorArgb());
	}

	@Test
	void recordsRejectUnsupportedVersionsAndMissingProfiles() {
		GameplayConfig defaults = GameplayConfig.defaults();

		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(
						ClientAppearanceConfig.defaults(),
						0,
						1.0F,
						0.12,
						1.0
				)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> new GameplayConfig(
						4,
						true,
						true,
						true,
						defaults.accuracy(),
						defaults.blockTarget()
				)
		);
		assertThrows(
				NullPointerException.class,
				() -> new GameplayConfig(
						ConfigFormat.CURRENT_VERSION,
						true,
						true,
						true,
						null,
						defaults.blockTarget()
				)
		);
		assertThrows(
				NullPointerException.class,
				() -> new GameplayConfig(
						ConfigFormat.CURRENT_VERSION,
						true,
						true,
						true,
						defaults.accuracy(),
						null
				)
		);
	}

	@Test
	void appearanceRejectsInvalidWidthDurationAndVolumeButAllowsEveryArgbInt() {
		ClientAppearanceConfig defaults = ClientAppearanceConfig.defaults();

		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(defaults, ConfigFormat.CURRENT_VERSION, 0.0F, 0.12, 1.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(defaults, ConfigFormat.CURRENT_VERSION, Float.NaN, 0.12, 1.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(defaults, ConfigFormat.CURRENT_VERSION, Float.POSITIVE_INFINITY, 0.12, 1.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(defaults, ConfigFormat.CURRENT_VERSION, 1.0F, 0.0, 1.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(defaults, ConfigFormat.CURRENT_VERSION, 1.0F, Double.NaN, 1.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(defaults, ConfigFormat.CURRENT_VERSION, 1.0F, 2.01, 1.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(defaults, ConfigFormat.CURRENT_VERSION, 1.0F, 0.12, -0.01)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(defaults, ConfigFormat.CURRENT_VERSION, 1.0F, 0.12, 1.01)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(defaults, ConfigFormat.CURRENT_VERSION, 1.0F, 0.12, Double.POSITIVE_INFINITY)
		);
		assertEquals(
				2.0,
				copyAppearance(defaults, ConfigFormat.CURRENT_VERSION, 1.0F, 2.0, 1.0)
						.actionMarkerDurationSeconds()
		);

		ClientAppearanceConfig allColorBits = new ClientAppearanceConfig(
				ConfigFormat.CURRENT_VERSION,
				defaults.appearanceEnabled(),
				defaults.csCrosshairEnabled(),
				defaults.csCrosshair(),
				defaults.vanillaCrosshairDynamicSpreadEnabled(),
				defaults.centerDotEnabled(),
				defaults.blockTargetFrameEnabled(),
				defaults.showFullSizeFrame(),
				Integer.MIN_VALUE,
				defaults.frameWidthMultiplier(),
				defaults.actionMarkerEnabled(),
				defaults.actionMarkerDurationSeconds(),
				0,
				Integer.MAX_VALUE,
				defaults.counterStopSoundEnabled(),
				defaults.counterStopSoundVolume()
		);
		assertEquals(Integer.MIN_VALUE, allColorBits.frameColor());
		assertEquals(0, allColorBits.acceptedMarkerColor());
		assertEquals(Integer.MAX_VALUE, allColorBits.rejectedMarkerColor());
	}

	@Test
	void callerCanConstructACompleteValidatedGameplaySnapshot() {
		AccuracyProfile accuracy = AccuracyProfile.csStyle(0.3, 0.5);
		BlockTargetProfile blockTarget = new BlockTargetProfile(
				BlockTargetRegionMode.FIXED,
				0.4,
				0.25
		);
		GameplayConfig config = new GameplayConfig(
				ConfigFormat.CURRENT_VERSION,
				false,
				false,
				true,
				accuracy,
				blockTarget
		);

		assertNotNull(config.accuracy());
		assertEquals(0.25, config.blockTarget().fixedSideLengthRatio());
		assertFalse(config.gameplayEnabled());
		assertFalse(config.leftClickRandomizationEnabled());
		assertTrue(config.rightClickRandomizationEnabled());
	}

	private static ClientAppearanceConfig copyAppearance(
			ClientAppearanceConfig source,
			int formatVersion,
			float frameWidthMultiplier,
			double markerDuration,
			double soundVolume
	) {
		return new ClientAppearanceConfig(
				formatVersion,
				source.appearanceEnabled(),
				source.csCrosshairEnabled(),
				source.csCrosshair(),
				source.vanillaCrosshairDynamicSpreadEnabled(),
				source.centerDotEnabled(),
				source.blockTargetFrameEnabled(),
				source.showFullSizeFrame(),
				source.frameColor(),
				frameWidthMultiplier,
				source.actionMarkerEnabled(),
				markerDuration,
				source.acceptedMarkerColor(),
				source.rejectedMarkerColor(),
				source.counterStopSoundEnabled(),
				soundVolume
		);
	}

	private static void assertRejectsLength(double value) {
		CsCrosshairConfig defaults = CsCrosshairConfig.defaults();
		assertThrows(IllegalArgumentException.class, () -> copyCrosshair(
				defaults, value, defaults.thickness(), defaults.gap(),
				defaults.centerDotSize(), defaults.outlineThickness()
		));
	}

	private static void assertRejectsThickness(double value) {
		CsCrosshairConfig defaults = CsCrosshairConfig.defaults();
		assertThrows(IllegalArgumentException.class, () -> copyCrosshair(
				defaults, defaults.length(), value, defaults.gap(),
				defaults.centerDotSize(), defaults.outlineThickness()
		));
	}

	private static void assertRejectsGap(double value) {
		CsCrosshairConfig defaults = CsCrosshairConfig.defaults();
		assertThrows(IllegalArgumentException.class, () -> copyCrosshair(
				defaults, defaults.length(), defaults.thickness(), value,
				defaults.centerDotSize(), defaults.outlineThickness()
		));
	}

	private static void assertRejectsCenterDotSize(double value) {
		CsCrosshairConfig defaults = CsCrosshairConfig.defaults();
		assertThrows(IllegalArgumentException.class, () -> copyCrosshair(
				defaults, defaults.length(), defaults.thickness(), defaults.gap(),
				value, defaults.outlineThickness()
		));
	}

	private static void assertRejectsOutlineThickness(double value) {
		CsCrosshairConfig defaults = CsCrosshairConfig.defaults();
		assertThrows(IllegalArgumentException.class, () -> copyCrosshair(
				defaults, defaults.length(), defaults.thickness(), defaults.gap(),
				defaults.centerDotSize(), value
		));
	}

	private static CsCrosshairConfig copyCrosshair(
			CsCrosshairConfig source,
			double length,
			double thickness,
			double gap,
			double centerDotSize,
			double outlineThickness
	) {
		return new CsCrosshairConfig(
				source.style(),
				length,
				thickness,
				gap,
				source.tStyle(),
				source.centerDot(),
				centerDotSize,
				source.colorArgb(),
				source.outline(),
				source.outlineColorArgb(),
				outlineThickness
		);
	}
}
