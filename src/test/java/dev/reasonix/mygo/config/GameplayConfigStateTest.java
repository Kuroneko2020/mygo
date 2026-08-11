package dev.reasonix.mygo.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GameplayConfigStateTest {
	@Test
	void revisionChangesOnlyWhenTheAuthoritativeValueChanges() {
		GameplayConfig defaults = GameplayConfig.defaults();
		GameplayConfigState state = new GameplayConfigState(defaults);
		assertEquals(1L, state.snapshot().revision());

		assertEquals(1L, state.replace(defaults).revision());
		GameplayConfig disabled = new GameplayConfig(
				defaults.formatVersion(),
				false,
				defaults.leftClickRandomizationEnabled(),
				defaults.rightClickRandomizationEnabled(),
				defaults.accuracy(),
				defaults.blockTarget()
		);
		GameplayConfigState.Snapshot replaced = state.replace(disabled);
		assertEquals(2L, replaced.revision());
		assertEquals(disabled, replaced.config());
	}
}
