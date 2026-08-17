package dev.reasonix.mygo.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColorMenuResourceContractTest {
	private static final List<String> COLOR_KEYS = List.of(
			"mygo.config.appearance.cs.color",
			"mygo.config.appearance.cs.outline_color",
			"mygo.config.appearance.frame_color",
			"mygo.config.appearance.accepted_marker_color",
			"mygo.config.appearance.rejected_marker_color",
			"mygo.config.appearance.color_error"
	);

	@Test
	void bothLanguagesExposeCompleteColorEditorTextWithoutTheObsoleteNote() throws IOException {
		for (String language : List.of("en_us", "zh_cn")) {
			JsonObject translations = loadLanguage(language);
			for (String key : COLOR_KEYS) {
				JsonElement value = translations.get(key);
				assertNotNull(value, () -> language + " is missing " + key);
				assertTrue(
						value.isJsonPrimitive() && !value.getAsString().isBlank(),
						() -> language + " has a blank or non-string " + key
				);
			}

			assertTrue(
					translations.get("mygo.config.appearance.color_error")
							.getAsString()
							.contains("#AARRGGBB"),
					() -> language + " color error must document literal #AARRGGBB"
			);
			assertFalse(
					translations.has("mygo.config.appearance.cs.color_note"),
					() -> language + " still exposes the obsolete JSON-only color note"
			);
		}
	}

	private static JsonObject loadLanguage(String language) throws IOException {
		String path = "assets/mygo/lang/" + language + ".json";
		try (InputStream stream = ColorMenuResourceContractTest.class
				.getClassLoader()
				.getResourceAsStream(path)) {
			assertNotNull(stream, () -> "Missing language resource " + path);
			return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
					.getAsJsonObject();
		}
	}
}
