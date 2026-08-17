package dev.reasonix.mygo.mixin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
		Set<String> actual = compiledClassNames(packageDirectory);

		assertEquals(configured, actual, () -> "unexpected class in defined mixin package: " + difference(actual, configured));
	}

	@Test
	void compiledClassNamesIncludesNestedMixinPackageClasses(@TempDir Path temporaryPackageDirectory) throws Exception {
		Files.createFile(temporaryPackageDirectory.resolve("DirectMixin.class"));
		Files.createFile(temporaryPackageDirectory.resolve("DirectMixin$Inner.class"));
		Path runtimePackage = Files.createDirectories(temporaryPackageDirectory.resolve("runtime"));
		Files.createFile(runtimePackage.resolve("UnconfiguredHelper.class"));

		assertEquals(
				Set.of("DirectMixin", "DirectMixin$Inner", "runtime.UnconfiguredHelper"),
				compiledClassNames(temporaryPackageDirectory)
		);
	}

	private static String capture(Pattern pattern, String source, String label) {
		Matcher matcher = pattern.matcher(source);
		if (!matcher.find()) {
			throw new AssertionError("missing " + label);
		}
		return matcher.group(1);
	}

	private static Set<String> compiledClassNames(Path packageDirectory) throws Exception {
		try (var files = Files.walk(packageDirectory)) {
			return files
					.filter(Files::isRegularFile)
					.map(packageDirectory::relativize)
					.map(Path::toString)
					.filter(name -> name.endsWith(".class"))
					.map(name -> name.substring(0, name.length() - ".class".length()))
					.map(name -> name.replace('/', '.').replace('\\', '.'))
					.collect(Collectors.toCollection(TreeSet::new));
		}
	}

	private static Set<String> difference(Set<String> actual, Set<String> configured) {
		Set<String> unexpected = new TreeSet<>(actual);
		unexpected.removeAll(configured);
		return unexpected;
	}
}
