package dev.reasonix.mygo.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MyGoConfigFileTest {
	@TempDir
	Path temporaryDirectory;

	@Test
	void missingFileReturnsReportableDefaultsWithoutWriting() {
		Path path = temporaryDirectory.resolve("missing.json");
		MyGoConfigFile<GameplayConfig> file = MyGoConfigFile.gameplay(path);

		ConfigLoadResult<GameplayConfig> result = file.load();

		assertEquals(GameplayConfig.defaults(), result.value());
		assertEquals(ConfigLoadResult.Source.DEFAULTS_MISSING, result.source());
		assertTrue(result.requiresSave());
		assertFalse(Files.exists(path));
	}

	@Test
	void savesAndLoadsUtf8FromAUnicodeWindowsFriendlyPath() throws Exception {
		Path path = temporaryDirectory.resolve("含 空格").resolve("mygo 客户端.json");
		MyGoConfigFile<ClientAppearanceConfig> file = MyGoConfigFile.clientAppearance(path);
		ClientAppearanceConfig expected = ClientAppearanceConfig.defaults();

		file.save(expected);
		ConfigLoadResult<ClientAppearanceConfig> loaded = file.load();

		assertEquals(expected, loaded.value());
		assertEquals(ConfigLoadResult.Source.PRIMARY, loaded.source());
		assertFalse(loaded.requiresSave());
		assertTrue(Files.readString(path, StandardCharsets.UTF_8).contains("formatVersion"));
	}

	@Test
	void previousPrimaryBecomesRecoverableBackup() throws Exception {
		Path path = temporaryDirectory.resolve("gameplay.json");
		MyGoConfigFile<GameplayConfig> file = MyGoConfigFile.gameplay(path);
		GameplayConfig first = GameplayConfig.defaults();
		GameplayConfig second = withGameplayEnabled(first, false);
		file.save(first);
		file.save(second);
		Files.writeString(path, "{broken", StandardCharsets.UTF_8);

		ConfigLoadResult<GameplayConfig> recovered = file.load();

		assertEquals(first, recovered.value());
		assertEquals(ConfigLoadResult.Source.RECOVERED_BACKUP, recovered.source());
		assertTrue(recovered.requiresSave());
		assertTrue(Files.isRegularFile(file.backupPath()));

		file.save(recovered.value());
		assertEquals(
				first,
				MyGoConfigJson.decodeGameplay(
						Files.readString(file.backupPath(), StandardCharsets.UTF_8)
				).value()
		);
	}

	@Test
	void invalidPrimaryFallsBackWithoutOverwritingEvidence() throws Exception {
		Path path = temporaryDirectory.resolve("bad.json");
		String invalid = "{\\\"gameplayEnabled\\\": \\\"not-valid\\\"}";
		Files.writeString(path, invalid, StandardCharsets.UTF_8);
		MyGoConfigFile<GameplayConfig> file = MyGoConfigFile.gameplay(path);

		ConfigLoadResult<GameplayConfig> result = file.load();

		assertEquals(ConfigLoadResult.Source.DEFAULTS_INVALID, result.source());
		assertEquals(GameplayConfig.defaults(), result.value());
		assertTrue(result.report().contains("primary="));
		assertEquals(invalid, Files.readString(path, StandardCharsets.UTF_8));
	}

	@Test
	void invalidPrimaryAndBackupDriveFailClosedGameplayWithoutOverwritingEvidence()
			throws Exception {
		Path path = temporaryDirectory.resolve("double-bad.json");
		MyGoConfigFile<GameplayConfig> file = MyGoConfigFile.gameplay(path);
		String semanticInvalid = MyGoConfigJson.encodeGameplay(GameplayConfig.defaults())
				.replace("\"gameplayEnabled\": true", "\"gameplayEnabled\": \"yes\"");
		String backupInvalid = MyGoConfigJson.encodeGameplay(GameplayConfig.defaults())
				.replace("\"mode\": \"DYNAMIC\"", "\"mode\": \"UNKNOWN\"");
		Files.writeString(path, semanticInvalid, StandardCharsets.UTF_8);
		Files.writeString(file.backupPath(), backupInvalid, StandardCharsets.UTF_8);

		ConfigLoadResult<GameplayConfig> result = file.load();

		assertEquals(ConfigLoadResult.Source.DEFAULTS_INVALID, result.source());
		assertFalse(MyGoConfigs.effectiveGameplay(result).gameplayEnabled());
		assertEquals(semanticInvalid, Files.readString(path, StandardCharsets.UTF_8));
		assertEquals(
				backupInvalid,
				Files.readString(file.backupPath(), StandardCharsets.UTF_8)
		);
	}

	@Test
	void strictLoadExposesValidationFailure() throws Exception {
		Path path = temporaryDirectory.resolve("strict.json");
		Files.writeString(path, "{}", StandardCharsets.UTF_8);
		MyGoConfigFile<GameplayConfig> file = MyGoConfigFile.gameplay(path);

		assertThrows(MyGoConfigException.class, file::loadStrict);
	}

	@Test
	void legacyPrimaryIsReportedAsNeedingPersistence() throws Exception {
		Path path = temporaryDirectory.resolve("legacy.json");
		String legacy = MyGoConfigJson.encodeClientAppearance(ClientAppearanceConfig.defaults())
				.replaceFirst("\\s*\\\"formatVersion\\\"\\s*:\\s*3\\s*,", "");
		Files.writeString(path, legacy, StandardCharsets.UTF_8);
		MyGoConfigFile<ClientAppearanceConfig> file = MyGoConfigFile.clientAppearance(path);

		ConfigLoadResult<ClientAppearanceConfig> result = file.load();

		assertEquals(ConfigLoadResult.Source.MIGRATED_PRIMARY, result.source());
		assertTrue(result.requiresSave());
		assertEquals(ConfigFormat.CURRENT_VERSION, result.value().formatVersion());
	}

	@Test
	void successfulSaveDoesNotLeaveTemporaryFiles() throws Exception {
		Path path = temporaryDirectory.resolve("nested").resolve("gameplay.json");
		MyGoConfigFile<GameplayConfig> file = MyGoConfigFile.gameplay(path);
		file.saveDefaults();
		file.saveDefaults();

		try (var entries = Files.list(path.getParent())) {
			assertTrue(entries.noneMatch(candidate -> candidate.getFileName().toString().endsWith(".tmp")));
		}
	}

	private static GameplayConfig withGameplayEnabled(
			GameplayConfig source,
			boolean enabled
	) {
		return new GameplayConfig(
				source.formatVersion(),
				enabled,
				source.leftClickRandomizationEnabled(),
				source.rightClickRandomizationEnabled(),
				source.accuracy(),
				source.blockTarget()
		);
	}
}
