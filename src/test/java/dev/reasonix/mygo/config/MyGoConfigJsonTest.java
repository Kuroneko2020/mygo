package dev.reasonix.mygo.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MyGoConfigJsonTest {
	@Test
	void gameplayRoundTripsEveryAccuracyAndBlockTargetField() throws Exception {
		GameplayConfig original = GameplayConfig.defaults();

		DecodedConfig<GameplayConfig> decoded = MyGoConfigJson.decodeGameplay(
				MyGoConfigJson.encodeGameplay(original)
		);

		assertEquals(original, decoded.value());
		assertEquals(ConfigFormat.CURRENT_VERSION, decoded.sourceFormatVersion());
		assertFalse(decoded.migrated());
	}

	@Test
	void clientAppearanceRoundTripsIndependently() throws Exception {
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
		ClientAppearanceConfig original = new ClientAppearanceConfig(
				ConfigFormat.CURRENT_VERSION,
				true,
				false,
				crosshair,
				true,
				false,
				true,
				false,
				0x01234567,
				2.25F,
				true,
				0.25,
				Integer.MIN_VALUE,
				Integer.MAX_VALUE,
				false,
				0.35
		);

		DecodedConfig<ClientAppearanceConfig> decoded = MyGoConfigJson.decodeClientAppearance(
				MyGoConfigJson.encodeClientAppearance(original)
		);

		assertEquals(original, decoded.value());
		assertFalse(decoded.migrated());
	}

	@Test
	void currentFormatIsVersionThree() {
		assertEquals(3, ConfigFormat.CURRENT_VERSION);
	}

	@Test
	void versionOneClientMigratesThroughVersionTwoToVersionThree() throws Exception {
		String versionOne = """
				{
				  "formatVersion": 1,
				  "appearanceEnabled": false,
				  "csCrosshairEnabled": true,
				  "vanillaCrosshairDynamicSpreadEnabled": false,
				  "centerDotEnabled": true,
				  "blockTargetFrameEnabled": false,
				  "showFullSizeFrame": true,
				  "frameColor": 305419896,
				  "frameWidthMultiplier": 2.5,
				  "actionMarkerEnabled": false,
				  "actionMarkerDurationSeconds": 0.35,
				  "acceptedMarkerColor": -1,
				  "rejectedMarkerColor": 2130771712,
				  "counterStopSoundEnabled": false,
				  "counterStopSoundVolume": 0.4
				}
				""";

		DecodedConfig<ClientAppearanceConfig> decoded =
				MyGoConfigJson.decodeClientAppearance(versionOne);

		assertEquals(1, decoded.sourceFormatVersion());
		assertTrue(decoded.migrated());
		assertEquals(3, decoded.value().formatVersion());
		assertFalse(decoded.value().appearanceEnabled());
		assertTrue(decoded.value().csCrosshairEnabled());
		assertEquals(CsCrosshairConfig.defaults(), decoded.value().csCrosshair());
		assertFalse(decoded.value().vanillaCrosshairDynamicSpreadEnabled());
		assertTrue(decoded.value().centerDotEnabled());
		assertFalse(decoded.value().blockTargetFrameEnabled());
		assertTrue(decoded.value().showFullSizeFrame());
		assertEquals(305419896, decoded.value().frameColor());
		assertEquals(2.5F, decoded.value().frameWidthMultiplier());
		assertFalse(decoded.value().actionMarkerEnabled());
		assertEquals(0.35, decoded.value().actionMarkerDurationSeconds());
		assertEquals(-1, decoded.value().acceptedMarkerColor());
		assertEquals(2130771712, decoded.value().rejectedMarkerColor());
		assertFalse(decoded.value().counterStopSoundEnabled());
		assertEquals(0.4, decoded.value().counterStopSoundVolume());
	}

	@Test
	void versionOneGameplayMigrationChangesOnlyTheVersionThroughVersionThree() throws Exception {
		String versionOne = versionOneGameplayJson();

		DecodedConfig<GameplayConfig> decoded = MyGoConfigJson.decodeGameplay(versionOne);

		assertEquals(1, decoded.sourceFormatVersion());
		assertTrue(decoded.migrated());
		String expectedVersionThree = versionOne.replace(
				"\"formatVersion\": 1",
				"\"formatVersion\": 3"
		);
		assertEquals(
				com.google.gson.JsonParser.parseString(expectedVersionThree),
				com.google.gson.JsonParser.parseString(MyGoConfigJson.encodeGameplay(decoded.value()))
		);
	}

	@Test
	void versionTwoClientMigratesOutlineColorWithoutChangingExistingFields() throws Exception {
		DecodedConfig<ClientAppearanceConfig> decoded = MyGoConfigJson.decodeClientAppearance(
				versionTwoClientAppearanceJson()
		);

		ClientAppearanceConfig config = decoded.value();
		assertEquals(2, decoded.sourceFormatVersion());
		assertTrue(decoded.migrated());
		assertEquals(3, config.formatVersion());
		assertFalse(config.appearanceEnabled());
		assertTrue(config.csCrosshairEnabled());
		assertEquals(CsCrosshairStyle.STYLE_5_LEGACY, config.csCrosshair().style());
		assertEquals(6.5, config.csCrosshair().length());
		assertEquals(3.0, config.csCrosshair().thickness());
		assertEquals(-2.0, config.csCrosshair().gap());
		assertTrue(config.csCrosshair().tStyle());
		assertTrue(config.csCrosshair().centerDot());
		assertEquals(2.0, config.csCrosshair().centerDotSize());
		assertEquals(0x7F123456, config.csCrosshair().colorArgb());
		assertFalse(config.csCrosshair().outline());
		assertEquals(0xFF000000, config.csCrosshair().outlineColorArgb());
		assertEquals(4.0, config.csCrosshair().outlineThickness());
		assertFalse(config.vanillaCrosshairDynamicSpreadEnabled());
		assertTrue(config.centerDotEnabled());
		assertFalse(config.blockTargetFrameEnabled());
		assertTrue(config.showFullSizeFrame());
		assertEquals(0x12345678, config.frameColor());
		assertEquals(2.5F, config.frameWidthMultiplier());
		assertFalse(config.actionMarkerEnabled());
		assertEquals(0.35, config.actionMarkerDurationSeconds());
		assertEquals(0x01020304, config.acceptedMarkerColor());
		assertEquals(0x05060708, config.rejectedMarkerColor());
		assertFalse(config.counterStopSoundEnabled());
		assertEquals(0.75, config.counterStopSoundVolume());
	}

	@Test
	void versionTwoGameplayMigrationChangesOnlyTheVersion() throws Exception {
		String versionTwo = versionTwoGameplayJson();

		DecodedConfig<GameplayConfig> decoded = MyGoConfigJson.decodeGameplay(versionTwo);

		assertEquals(2, decoded.sourceFormatVersion());
		assertTrue(decoded.migrated());
		String expectedVersionThree = versionTwo.replace(
				"\"formatVersion\": 2",
				"\"formatVersion\": 3"
		);
		assertEquals(
				com.google.gson.JsonParser.parseString(expectedVersionThree),
				com.google.gson.JsonParser.parseString(MyGoConfigJson.encodeGameplay(decoded.value()))
		);
	}

	@Test
	void gameplayAndAppearanceDocumentsDoNotOwnEachOthersFields() {
		String gameplay = MyGoConfigJson.encodeGameplay(GameplayConfig.defaults());
		String appearance = MyGoConfigJson.encodeClientAppearance(ClientAppearanceConfig.defaults());

		assertFalse(gameplay.contains("csCrosshairEnabled"));
		assertFalse(gameplay.contains("counterStopSoundEnabled"));
		assertFalse(appearance.contains("gameplayEnabled"));
		assertFalse(appearance.contains("referenceSpeed"));
		assertFalse(appearance.contains("\"blockTarget\":"));
	}

	@Test
	void unknownFieldsAreIgnored() throws Exception {
		String json = MyGoConfigJson.encodeGameplay(GameplayConfig.defaults())
				.replaceFirst("\\{", "{\\\"futureField\\\": {\\\"nested\\\": 9},");

		DecodedConfig<GameplayConfig> decoded = MyGoConfigJson.decodeGameplay(json);

		assertEquals(GameplayConfig.defaults(), decoded.value());
	}

	@Test
	void unversionedDocumentsUseTheExplicitMigrationEntryPoint() throws Exception {
		String legacy = MyGoConfigJson.encodeGameplay(GameplayConfig.defaults())
				.replaceFirst("\\s*\\\"formatVersion\\\"\\s*:\\s*3\\s*,", "");

		DecodedConfig<GameplayConfig> decoded = MyGoConfigJson.decodeGameplay(legacy);

		assertEquals(ConfigFormat.LEGACY_UNVERSIONED, decoded.sourceFormatVersion());
		assertTrue(decoded.migrated());
		assertEquals(ConfigFormat.CURRENT_VERSION, decoded.value().formatVersion());
	}

	@Test
	void oldUnversionedClientDocumentReceivesNewAppearanceDefaults() throws Exception {
		String oldClientDocument = """
				{
				  "csCrosshairEnabled": false,
				  "vanillaCrosshairDynamicSpreadEnabled": true,
				  "centerDotEnabled": false,
				  "blockTargetFrameEnabled": true,
				  "actionMarkerEnabled": true,
				  "counterStopSoundEnabled": true
				}
				""";

		DecodedConfig<ClientAppearanceConfig> decoded =
				MyGoConfigJson.decodeClientAppearance(oldClientDocument);

		assertTrue(decoded.migrated());
		assertEquals(ConfigFormat.LEGACY_UNVERSIONED, decoded.sourceFormatVersion());
		assertEquals(ClientAppearanceConfig.defaults(), decoded.value());
	}

	@Test
	void rejectsMalformedMissingWrongTypeAndFutureDocuments() {
		String valid = MyGoConfigJson.encodeGameplay(GameplayConfig.defaults());

		assertThrows(MyGoConfigException.class, () -> MyGoConfigJson.decodeGameplay("{"));
		assertThrows(MyGoConfigException.class, () -> MyGoConfigJson.decodeGameplay("[]"));
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeGameplay(valid.replace("\"accuracy\": {", "\"missingAccuracy\": {"))
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeGameplay(valid.replace("\"gameplayEnabled\": true", "\"gameplayEnabled\": \"true\""))
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeGameplay(valid.replace("\"formatVersion\": 3", "\"formatVersion\": 99"))
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeGameplay(valid.replace("\"formatVersion\": 3", "\"formatVersion\": 1.5"))
		);
	}

	@Test
	void rejectsNonFiniteNegativeAndMisorderedAccuracyValues() {
		String valid = MyGoConfigJson.encodeGameplay(GameplayConfig.defaults());

		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeGameplay(replaceNumber(valid, "maxMovementSlope", "-0.01"))
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeGameplay(replaceNumber(valid, "maxMovementSlope", "1e9999"))
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeGameplay(replaceNumber(valid, "preciseRatio", "0.40"))
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeGameplay(replaceNumber(valid, "counterStopRecoverySeconds", "0.21"))
		);
	}

	@Test
	void rejectsInvalidBlockTargetModeAndSideLengths() {
		String valid = MyGoConfigJson.encodeGameplay(GameplayConfig.defaults());

		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeGameplay(valid.replace("\"mode\": \"DYNAMIC\"", "\"mode\": \"UNKNOWN\""))
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeGameplay(replaceNumber(valid, "dynamicMinimumSideLengthRatio", "0"))
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeGameplay(replaceNumber(valid, "fixedSideLengthRatio", "1.1"))
		);
	}

	@Test
	void rejectsInvalidAppearanceNumbersAndNonIntegerColors() {
		String valid = MyGoConfigJson.encodeClientAppearance(ClientAppearanceConfig.defaults());

		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeClientAppearance(
						replaceNumber(valid, "frameWidthMultiplier", "0")
				)
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeClientAppearance(
						replaceNumber(valid, "frameWidthMultiplier", "1e9999")
				)
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeClientAppearance(
						replaceNumber(valid, "actionMarkerDurationSeconds", "-0.1")
				)
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeClientAppearance(
						replaceNumber(valid, "actionMarkerDurationSeconds", "2.01")
				)
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeClientAppearance(
						replaceNumber(valid, "counterStopSoundVolume", "1.1")
				)
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeClientAppearance(
						replaceNumber(valid, "frameColor", "1.5")
				)
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeClientAppearance(
						valid.replace("\"style\": \"STYLE_2_SPLIT\"", "\"style\": \"UNKNOWN\"")
				)
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeClientAppearance(
						valid.replace("\"length\": 4.0", "\"length\": \"4.0\"")
				)
		);
	}

	@Test
	void versionThreeClientRejectsMissingNullWrongTypedAndOutOfRangeOutlineColors() {
		String valid = MyGoConfigJson.encodeClientAppearance(ClientAppearanceConfig.defaults());

		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeClientAppearance(valid.replaceFirst(
						"\\s*\\\"outlineColorArgb\\\"\\s*:\\s*[-+0-9]+\\s*,", ""
				))
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeClientAppearance(
						replaceNumber(valid, "outlineColorArgb", "null")
				)
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeClientAppearance(
						replaceNumber(valid, "outlineColorArgb", "1.5")
				)
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeClientAppearance(
						replaceNumber(valid, "outlineColorArgb", "\"-1\"")
				)
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeClientAppearance(
						replaceNumber(valid, "outlineColorArgb", "2147483648")
				)
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeClientAppearance(
						replaceNumber(valid, "outlineColorArgb", "-2147483649")
				)
		);
	}

	@Test
	void versionThreeClientRoundTripsEveryOutlineColorArgbBitPattern() throws Exception {
		for (int outlineColor : new int[] {0x00000000, 0x80000000, 0xFFFFFFFF}) {
			CsCrosshairConfig defaults = CsCrosshairConfig.defaults();
			CsCrosshairConfig crosshair = new CsCrosshairConfig(
					defaults.style(), defaults.length(), defaults.thickness(), defaults.gap(),
					defaults.tStyle(), defaults.centerDot(), defaults.centerDotSize(),
					defaults.colorArgb(), defaults.outline(), outlineColor,
					defaults.outlineThickness()
			);
			ClientAppearanceConfig original = new ClientAppearanceConfig(
					ConfigFormat.CURRENT_VERSION,
					true, false, crosshair,
					true, false, true, false,
					0x01234567, 1.0F, true, 0.12,
					0xEEFFFFFF, 0xEEFF5555, true, 1.0
			);

			DecodedConfig<ClientAppearanceConfig> decoded = MyGoConfigJson.decodeClientAppearance(
					MyGoConfigJson.encodeClientAppearance(original)
			);

			assertEquals(outlineColor, decoded.value().csCrosshair().outlineColorArgb());
		}
	}

	private static String versionOneGameplayJson() {
		return """
				{
				  "formatVersion": 1,
				  "gameplayEnabled": true,
				  "leftClickRandomizationEnabled": true,
				  "rightClickRandomizationEnabled": true,
				  "accuracy": {
				    "referenceSpeed": 0.28062,
				    "jumpVerticalReference": 0.42,
				    "preciseRatio": 0.34,
				    "counterStopResetRatio": 0.36,
				    "groundCapRatio": 0.95,
				    "movementExponent": 0.25,
				    "maxMovementSlope": 0.2679491924311227,
				    "airBaseSlope": 0.14076,
				    "verticalAirBaseSlope": 0.10094,
				    "verticalAirScaleCap": 2.0,
				    "totalSlopeCap": 0.5177,
				    "landingRecoverySeconds": 0.368,
				    "naturalMovementRecoverySeconds": 0.2,
				    "counterStopRecoverySeconds": 0.08,
				    "sneakingMaxMovementScale": 0.15,
				    "sneakingReferenceSpeedRatio": 0.23076923076923078
				  },
				  "blockTarget": {
				    "mode": "DYNAMIC",
				    "dynamicMinimumSideLengthRatio": 0.4,
				    "fixedSideLengthRatio": 0.5
				  }
				}
				""";
	}

	private static String versionTwoGameplayJson() {
		return """
				{
				  "formatVersion": 2,
				  "gameplayEnabled": true,
				  "leftClickRandomizationEnabled": true,
				  "rightClickRandomizationEnabled": true,
				  "accuracy": {
				    "referenceSpeed": 0.28062,
				    "jumpVerticalReference": 0.42,
				    "preciseRatio": 0.34,
				    "counterStopResetRatio": 0.36,
				    "groundCapRatio": 0.95,
				    "movementExponent": 0.25,
				    "maxMovementSlope": 0.2679491924311227,
				    "airBaseSlope": 0.14076,
				    "verticalAirBaseSlope": 0.10094,
				    "verticalAirScaleCap": 2.0,
				    "totalSlopeCap": 0.5177,
				    "landingRecoverySeconds": 0.368,
				    "naturalMovementRecoverySeconds": 0.2,
				    "counterStopRecoverySeconds": 0.08,
				    "sneakingMaxMovementScale": 0.15,
				    "sneakingReferenceSpeedRatio": 0.23076923076923078
				  },
				  "blockTarget": {
				    "mode": "DYNAMIC",
				    "dynamicMinimumSideLengthRatio": 0.4,
				    "fixedSideLengthRatio": 0.5
				  }
				}
				""";
	}

	private static String versionTwoClientAppearanceJson() {
		return """
				{
				  "formatVersion": 2,
				  "appearanceEnabled": false,
				  "csCrosshairEnabled": true,
				  "csCrosshair": {
				    "style": "STYLE_5_LEGACY",
				    "length": 6.5,
				    "thickness": 3.0,
				    "gap": -2.0,
				    "tStyle": true,
				    "centerDot": true,
				    "centerDotSize": 2.0,
				    "colorArgb": 2131899478,
				    "outline": false,
				    "outlineThickness": 4.0
				  },
				  "vanillaCrosshairDynamicSpreadEnabled": false,
				  "centerDotEnabled": true,
				  "blockTargetFrameEnabled": false,
				  "showFullSizeFrame": true,
				  "frameColor": 305419896,
				  "frameWidthMultiplier": 2.5,
				  "actionMarkerEnabled": false,
				  "actionMarkerDurationSeconds": 0.35,
				  "acceptedMarkerColor": 16909060,
				  "rejectedMarkerColor": 84281096,
				  "counterStopSoundEnabled": false,
				  "counterStopSoundVolume": 0.75
				}
				""";
	}

	private static String replaceNumber(String json, String field, String replacement) {
		return json.replaceFirst(
				"(\\\"" + field + "\\\"\\s*:\\s*)[-+0-9.eE]+",
				"$1" + replacement
		);
	}
}
