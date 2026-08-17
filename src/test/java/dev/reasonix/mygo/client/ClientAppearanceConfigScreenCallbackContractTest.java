package dev.reasonix.mygo.client;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientAppearanceConfigScreenCallbackContractTest {
	private static final Path SCREEN_SOURCE = Path.of(
			"src", "client", "java", "dev", "reasonix", "mygo", "client",
			"ClientAppearanceConfigScreen.java"
	);

	@Test
	void styleWidgetUsesItsDeferredStyleCallbackFactory() throws IOException {
		String source = Files.readString(SCREEN_SOURCE, StandardCharsets.UTF_8);
		String init = methodBlock(source, "protected void init()");
		String styleWidget = sourceSlice(
				init,
				"CycleButton<CsCrosshairStyle> style = CycleButton",
				"style.active = current.csCrosshairEnabled();"
		);
		String callbackFactory = methodBlock(
				source,
				"private CycleButton.OnValueChange<CsCrosshairStyle> "
						+ "styleLayoutChangeCallback()"
		);

		assertEquals(
				1,
				occurrences(styleWidget, "styleLayoutChangeCallback()"),
				"The real style widget must use the dedicated callback factory exactly once"
		);
		assertFalse(
				styleWidget.contains("rebuildWidgets("),
				"The real style widget callback must not rebuild synchronously"
		);
		assertDeferredFactory(
				callbackFactory,
				"LayoutChangeKind.STYLE",
				"style"
		);
	}

	@Test
	void booleanToggleWidgetUsesItsDeferredToggleCallbackFactory() throws IOException {
		String source = Files.readString(SCREEN_SOURCE, StandardCharsets.UTF_8);
		String toggle = methodBlock(source, "private AbstractWidget toggle(");
		String callbackFactory = methodBlock(
				source,
				"private CycleButton.OnValueChange<Boolean> "
						+ "booleanToggleLayoutChangeCallback("
		);

		assertEquals(
				1,
				occurrences(toggle, "booleanToggleLayoutChangeCallback(update)"),
				"The real boolean-toggle widget must use the dedicated callback factory exactly once"
		);
		assertFalse(
				toggle.contains("rebuildWidgets("),
				"The real boolean-toggle widget callback must not rebuild synchronously"
		);
		assertDeferredFactory(
				callbackFactory,
				"LayoutChangeKind.BOOLEAN_TOGGLE",
				"boolean-toggle"
		);
	}

	private static void assertDeferredFactory(
			String callbackFactory,
			String expectedKind,
			String callbackName
	) {
		assertEquals(
				1,
				occurrences(callbackFactory, "deferredLayoutChange("),
				() -> "The real " + callbackName + " callback must defer through the shared gate"
		);
		assertEquals(
				1,
				occurrences(callbackFactory, expectedKind),
				() -> "The real " + callbackName + " callback must use " + expectedKind
		);
		assertFalse(
				callbackFactory.contains("rebuildWidgets("),
				() -> "The real " + callbackName + " callback must not rebuild synchronously"
		);
	}

	private static String methodBlock(String source, String signature) {
		int signatureStart = source.indexOf(signature);
		assertTrue(signatureStart >= 0, () -> "Missing callback boundary: " + signature);
		int blockStart = source.indexOf('{', signatureStart + signature.length());
		assertTrue(blockStart >= 0, () -> "Missing method body for: " + signature);

		int depth = 0;
		for (int index = blockStart; index < source.length(); index++) {
			char current = source.charAt(index);
			if (current == '{') {
				depth++;
			} else if (current == '}' && --depth == 0) {
				return source.substring(signatureStart, index + 1);
			}
		}
		throw new AssertionError("Unclosed method body for: " + signature);
	}

	private static String sourceSlice(String source, String startMarker, String endMarker) {
		int start = source.indexOf(startMarker);
		assertTrue(start >= 0, () -> "Missing source boundary: " + startMarker);
		int end = source.indexOf(endMarker, start + startMarker.length());
		assertTrue(end >= 0, () -> "Missing source boundary: " + endMarker);
		return source.substring(start, end + endMarker.length());
	}

	private static int occurrences(String text, String needle) {
		int count = 0;
		int index = 0;
		while ((index = text.indexOf(needle, index)) >= 0) {
			count++;
			index += needle.length();
		}
		return count;
	}
}
