package dev.reasonix.mygo.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MyGoConfigsStagingTest {
	@TempDir
	Path temporaryDirectory;

	@Test
	void stagingForRestartPersistsWithoutMutatingLiveAuthority() throws Exception {
		MyGoConfigs.initialize(temporaryDirectory);
		GameplayConfigState.Snapshot before = MyGoConfigs.gameplaySnapshot();
		GameplayConfig replacement = new GameplayConfig(
				before.config().formatVersion(),
				false,
				false,
				true,
				before.config().accuracy(),
				before.config().blockTarget()
		);

		MyGoConfigs.saveGameplayForNextRestart(replacement);

		assertEquals(before, MyGoConfigs.gameplaySnapshot());
		assertEquals(replacement, MyGoConfigs.gameplayForNextRestart());
		assertEquals(
				replacement,
				MyGoConfigFile.gameplay(MyGoConfigs.gameplayPath())
						.loadStrict()
						.value()
		);
	}
}
