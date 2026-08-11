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
		ClientAppearanceConfig original = new ClientAppearanceConfig(
				ConfigFormat.CURRENT_VERSION,
				true,
				false,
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
				.replaceFirst("\\s*\\\"formatVersion\\\"\\s*:\\s*1\\s*,", "");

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
				() -> MyGoConfigJson.decodeGameplay(valid.replace("\"formatVersion\": 1", "\"formatVersion\": 99"))
		);
		assertThrows(
				MyGoConfigException.class,
				() -> MyGoConfigJson.decodeGameplay(valid.replace("\"formatVersion\": 1", "\"formatVersion\": 1.5"))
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
	}

	private static String replaceNumber(String json, String field, String replacement) {
		return json.replaceFirst(
				"(\\\"" + field + "\\\"\\s*:\\s*)[-+0-9.eE]+",
				"$1" + replacement
		);
	}
}
