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
						2,
						true,
						true,
						true,
						defaults.accuracy(),
						defaults.blockTarget()
				)
		);
		assertThrows(
				NullPointerException.class,
				() -> new GameplayConfig(1, true, true, true, null, defaults.blockTarget())
		);
		assertThrows(
				NullPointerException.class,
				() -> new GameplayConfig(1, true, true, true, defaults.accuracy(), null)
		);
	}

	@Test
	void appearanceRejectsInvalidWidthDurationAndVolumeButAllowsEveryArgbInt() {
		ClientAppearanceConfig defaults = ClientAppearanceConfig.defaults();

		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(defaults, 1, 0.0F, 0.12, 1.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(defaults, 1, Float.NaN, 0.12, 1.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(defaults, 1, Float.POSITIVE_INFINITY, 0.12, 1.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(defaults, 1, 1.0F, 0.0, 1.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(defaults, 1, 1.0F, Double.NaN, 1.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(defaults, 1, 1.0F, 2.01, 1.0)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(defaults, 1, 1.0F, 0.12, -0.01)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(defaults, 1, 1.0F, 0.12, 1.01)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> copyAppearance(defaults, 1, 1.0F, 0.12, Double.POSITIVE_INFINITY)
		);
		assertEquals(
				2.0,
				copyAppearance(defaults, 1, 1.0F, 2.0, 1.0)
						.actionMarkerDurationSeconds()
		);

		ClientAppearanceConfig allColorBits = new ClientAppearanceConfig(
				1,
				defaults.appearanceEnabled(),
				defaults.csCrosshairEnabled(),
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
}
