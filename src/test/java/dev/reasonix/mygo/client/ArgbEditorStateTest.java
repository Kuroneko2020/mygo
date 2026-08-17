package dev.reasonix.mygo.client;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArgbEditorStateTest {
	@Test
	void retainsTheLastValidColorWhileAnEditIsIncomplete() {
		ArgbEditorState initial = ArgbEditorState.fromArgb(0x80112233);
		assertEquals("#80112233", initial.rawText());
		assertTrue(initial.valid());

		ArgbEditorState.EditResult invalid = initial.edit("#8011");
		assertEquals("#8011", invalid.state().rawText());
		assertEquals(0x80112233, invalid.state().lastValidArgb());
		assertEquals(ArgbEditorState.Error.INVALID_FORMAT, invalid.state().error().orElseThrow());
		assertTrue(invalid.acceptedArgb().isEmpty());

		ArgbEditorState.EditResult legal = invalid.state().edit("#00abcdef");
		assertEquals(0x00ABCDEF, legal.acceptedArgb().orElseThrow());
		assertEquals("#00abcdef", legal.state().rawText());
		assertEquals(0x00ABCDEF, legal.state().lastValidArgb());
		assertTrue(legal.state().valid());
	}

	@Test
	void commitsOnlyTheCompleteColorAndCanonicalizesOnReopen() {
		ArgbEditorState state = ArgbEditorState.fromArgb(0x80112233);
		int accepted = 0;
		for (String incomplete : List.of("", "#", "#0", "#00", "#00a", "#00ab", "#00abc", "#00abcd")) {
			ArgbEditorState.EditResult edit = state.edit(incomplete);
			if (edit.acceptedArgb().isPresent()) {
				accepted++;
			}
			state = edit.state();
		}

		ArgbEditorState.EditResult legal = state.edit("#00abcdef");
		if (legal.acceptedArgb().isPresent()) {
			accepted++;
		}

		assertEquals(1, accepted);
		assertEquals("#00ABCDEF", ArgbEditorState.fromArgb(legal.state().lastValidArgb()).rawText());
	}
}
