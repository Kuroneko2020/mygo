package dev.reasonix.mygo.mixin;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class MixinPackageIsolationTest {
	private static final Pattern PACKAGE = Pattern.compile("\\\"package\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"");
	private static final Pattern MIXINS = Pattern.compile("\\\"mixins\\\"\\s*:\\s*\\[(.*?)]", Pattern.DOTALL);
	private static final Pattern STRING = Pattern.compile("\\\"([^\\\"]+)\\\"");

	@Test
	void definedMixinPackageContainsOnlyConfiguredMixinClasses() throws Exception {
		ClassLoader loader = getClass().getClassLoader();
		String config;
		try (InputStream stream = loader.getResourceAsStream("mygo.mixins.json")) {
			assertNotNull(stream, "mygo.mixins.json");
			config = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
		}

		String mixinPackage = capture(PACKAGE, config, "mixin package");
		String mixinBody = capture(MIXINS, config, "mixins array");
		Set<String> configured = STRING.matcher(mixinBody)
				.results()
				.map(match -> match.group(1))
				.collect(Collectors.toCollection(TreeSet::new));

		String packagePath = mixinPackage.replace('.', '/');
		URL marker = loader.getResource(packagePath + "/ProjectileMixin.class");
		assertNotNull(marker, "compiled ProjectileMixin.class");
		assertEquals("file", marker.getProtocol(), "main test output must be an exploded class directory");

		Path packageDirectory = Path.of(marker.toURI()).getParent();
		Set<String> actual;
		try (var files = Files.list(packageDirectory)) {
			actual = files
					.map(path -> path.getFileName().toString())
					.filter(name -> name.endsWith(".class"))
					.map(name -> name.substring(0, name.length() - ".class".length()))
					.collect(Collectors.toCollection(TreeSet::new));
		}

		assertEquals(configured, actual, () -> "unexpected class in defined mixin package: " + difference(actual, configured));
	}

	private static String capture(Pattern pattern, String source, String label) {
		Matcher matcher = pattern.matcher(source);
		if (!matcher.find()) {
			throw new AssertionError("missing " + label);
		}
		return matcher.group(1);
	}

	private static Set<String> difference(Set<String> actual, Set<String> configured) {
		Set<String> unexpected = new TreeSet<>(actual);
		unexpected.removeAll(configured);
		return unexpected;
	}
}
