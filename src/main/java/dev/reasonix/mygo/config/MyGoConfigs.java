package dev.reasonix.mygo.config;

import dev.reasonix.mygo.MyGo;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;

/** Common bootstrap for the server-owned gameplay configuration file. */
public final class MyGoConfigs {
	public static final String GAMEPLAY_FILE_NAME = "mygo-gameplay.json";

	private static GameplayConfigState gameplayState = new GameplayConfigState(
			GameplayConfig.safeDisabledDefaults()
	);
	private static MyGoConfigFile<GameplayConfig> gameplayFile;
	private static GameplayConfig gameplayForNextRestart =
			GameplayConfig.safeDisabledDefaults();

	private MyGoConfigs() {
	}

	public static synchronized void initialize(Path configDirectory) {
		Objects.requireNonNull(configDirectory, "configDirectory");
		if (gameplayFile != null) {
			return;
		}

		gameplayFile = MyGoConfigFile.gameplay(
				configDirectory.resolve(GAMEPLAY_FILE_NAME)
		);
		ConfigLoadResult<GameplayConfig> result = gameplayFile.load();
		GameplayConfig loaded = effectiveGameplay(result);
		gameplayState = new GameplayConfigState(loaded);
		gameplayForNextRestart = loaded;
		logResult(GAMEPLAY_FILE_NAME, result);
		persistSafeLoadResult(gameplayFile, result);
	}

	public static synchronized GameplayConfigState.Snapshot gameplaySnapshot() {
		ensureInitialized();
		return gameplayState.snapshot();
	}

	public static synchronized Path gameplayPath() {
		ensureInitialized();
		return gameplayFile.path();
	}

	/**
	 * Returns the value currently staged in the local file for the next full
	 * process start. It can differ from {@link #gameplaySnapshot()} after the
	 * configuration menu saves a change.
	 */
	public static synchronized GameplayConfig gameplayForNextRestart() {
		ensureInitialized();
		return gameplayForNextRestart;
	}

	/**
	 * Persists local/single-player gameplay settings without mutating the live
	 * authoritative revision. Existing connections therefore cannot observe a
	 * half-reconfigured session; a full game restart is required.
	 */
	public static synchronized void saveGameplayForNextRestart(
			GameplayConfig replacement
	) throws IOException, MyGoConfigException {
		ensureInitialized();
		Objects.requireNonNull(replacement, "replacement");
		gameplayFile.save(replacement);
		gameplayForNextRestart = replacement;
	}

	private static void persistSafeLoadResult(
			MyGoConfigFile<GameplayConfig> file,
			ConfigLoadResult<GameplayConfig> result
	) {
		if (result.source() == ConfigLoadResult.Source.DEFAULTS_INVALID) {
			MyGo.LOGGER.error(
					"MyGO will not overwrite invalid gameplay configuration at {}",
					file.path()
			);
			return;
		}
		if (!result.requiresSave()) {
			return;
		}
		try {
			file.save(result.value());
		} catch (IOException | MyGoConfigException exception) {
			MyGo.LOGGER.error(
					"Failed to persist recovered/default MyGO gameplay configuration at {}",
					file.path(),
					exception
			);
		}
	}

	static void logResult(String fileName, ConfigLoadResult<?> result) {
		switch (result.source()) {
			case PRIMARY -> MyGo.LOGGER.info("Loaded {}: {}", fileName, result.report());
			case DEFAULTS_INVALID -> MyGo.LOGGER.error(
					"Using fail-closed defaults for {} (gameplay disabled): {}",
					fileName,
					result.report()
			);
			default -> MyGo.LOGGER.warn("Loaded {} with recovery: {}", fileName, result.report());
		}
	}

	static GameplayConfig effectiveGameplay(ConfigLoadResult<GameplayConfig> result) {
		Objects.requireNonNull(result, "result");
		return result.source() == ConfigLoadResult.Source.DEFAULTS_INVALID
				? GameplayConfig.safeDisabledDefaults()
				: result.value();
	}

	private static void ensureInitialized() {
		if (gameplayFile == null) {
			throw new IllegalStateException("MyGO gameplay configuration is not initialized");
		}
	}
}
