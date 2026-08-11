package dev.reasonix.mygo.config;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * UTF-8 configuration storage with same-directory atomic replacement and a
 * last-known-file backup. It is safe for Unicode and space-containing Windows
 * paths and never overwrites a malformed file merely because loading failed.
 */
public final class MyGoConfigFile<T> {
	private final Path path;
	private final Path backupPath;
	private final Adapter<T> adapter;
	private final Supplier<T> defaults;

	private MyGoConfigFile(
			Path path,
			Adapter<T> adapter,
			Supplier<T> defaults
	) {
		Objects.requireNonNull(path, "path");
		this.path = path.toAbsolutePath().normalize();
		if (this.path.getFileName() == null || this.path.getParent() == null) {
			throw new IllegalArgumentException("Configuration path must name a file");
		}
		this.backupPath = this.path.resolveSibling(this.path.getFileName() + ".bak");
		this.adapter = Objects.requireNonNull(adapter, "adapter");
		this.defaults = Objects.requireNonNull(defaults, "defaults");
	}

	public static MyGoConfigFile<GameplayConfig> gameplay(Path path) {
		return new MyGoConfigFile<>(
				path,
				new Adapter<>() {
					@Override
					public String encode(GameplayConfig value) {
						return MyGoConfigJson.encodeGameplay(value);
					}

					@Override
					public DecodedConfig<GameplayConfig> decode(String json)
							throws MyGoConfigException {
						return MyGoConfigJson.decodeGameplay(json);
					}
				},
				GameplayConfig::defaults
		);
	}

	public static MyGoConfigFile<ClientAppearanceConfig> clientAppearance(Path path) {
		return new MyGoConfigFile<>(
				path,
				new Adapter<>() {
					@Override
					public String encode(ClientAppearanceConfig value) {
						return MyGoConfigJson.encodeClientAppearance(value);
					}

					@Override
					public DecodedConfig<ClientAppearanceConfig> decode(String json)
							throws MyGoConfigException {
						return MyGoConfigJson.decodeClientAppearance(json);
					}
				},
				ClientAppearanceConfig::defaults
		);
	}

	public Path path() {
		return path;
	}

	public Path backupPath() {
		return backupPath;
	}

	/**
	 * Loads without throwing for malformed content. The primary is tried first,
	 * then the backup, then immutable defaults. No file is changed by this call.
	 */
	public ConfigLoadResult<T> load() {
		Attempt<T> primary = tryRead(path);
		if (primary.decoded() != null) {
			DecodedConfig<T> decoded = primary.decoded();
			return new ConfigLoadResult<>(
					decoded.value(),
					decoded.migrated()
							? ConfigLoadResult.Source.MIGRATED_PRIMARY
							: ConfigLoadResult.Source.PRIMARY,
					decoded.migrated(),
					decoded.migrated()
							? "Loaded legacy primary configuration; save is required to persist formatVersion "
									+ ConfigFormat.CURRENT_VERSION
							: "Loaded primary configuration"
			);
		}

		Attempt<T> backup = tryRead(backupPath);
		if (backup.decoded() != null) {
			String primaryReason = primary.missing()
					? "primary configuration is missing"
					: "primary configuration failed: " + primary.failure();
			return new ConfigLoadResult<>(
					backup.decoded().value(),
					ConfigLoadResult.Source.RECOVERED_BACKUP,
					true,
					"Recovered backup because " + primaryReason
			);
		}

		T fallback = Objects.requireNonNull(defaults.get(), "defaults supplier returned null");
		if (primary.missing() && backup.missing()) {
			return new ConfigLoadResult<>(
					fallback,
					ConfigLoadResult.Source.DEFAULTS_MISSING,
					true,
					"No primary or backup configuration exists; using defaults"
			);
		}

		String primaryReason = primary.missing() ? "missing" : primary.failure();
		String backupReason = backup.missing() ? "missing" : backup.failure();
		return new ConfigLoadResult<>(
				fallback,
				ConfigLoadResult.Source.DEFAULTS_INVALID,
				true,
				"Using defaults; primary=" + primaryReason + "; backup=" + backupReason
		);
	}

	/**
	 * Strictly loads only the primary file and exposes any I/O or validation
	 * failure to callers that must not continue with fallback values.
	 */
	public DecodedConfig<T> loadStrict() throws IOException, MyGoConfigException {
		if (!Files.isRegularFile(path)) {
			throw new MyGoConfigException("Primary configuration is missing or not a regular file: " + path);
		}
		return adapter.decode(Files.readString(path, StandardCharsets.UTF_8));
	}

	/**
	 * Saves a fully validated value. A valid old primary becomes {@code .bak};
	 * an invalid primary never replaces an existing recovery copy. The new
	 * primary is first forced to a same-directory temporary file and then
	 * atomically replaced when the filesystem supports it.
	 */
	public void save(T value) throws IOException, MyGoConfigException {
		Objects.requireNonNull(value, "value");
		String json = adapter.encode(value);
		// Defensive round-trip: never write something this build cannot load.
		adapter.decode(json);

		Path parent = path.getParent();
		Files.createDirectories(parent);
		if (Files.exists(path) && !Files.isRegularFile(path)) {
			throw new IOException("Configuration target is not a regular file: " + path);
		}

		String temporaryPrefix = "." + path.getFileName() + ".";
		Path primaryTemporary = null;
		Path backupTemporary = null;
		try {
			primaryTemporary = Files.createTempFile(parent, temporaryPrefix, ".tmp");
			writeForced(primaryTemporary, json.getBytes(StandardCharsets.UTF_8));

			// Never replace a known-good recovery copy with a malformed primary.
			// This matters when a caller explicitly persists a value recovered by load().
			if (isValidConfiguration(path)) {
				backupTemporary = Files.createTempFile(parent, temporaryPrefix + "backup.", ".tmp");
				Files.copy(
						path,
						backupTemporary,
						StandardCopyOption.REPLACE_EXISTING
				);
				forceExistingFile(backupTemporary);
				moveReplacing(backupTemporary, backupPath);
				backupTemporary = null;
			}

			moveReplacing(primaryTemporary, path);
			primaryTemporary = null;
		} finally {
			deleteTemporary(primaryTemporary);
			deleteTemporary(backupTemporary);
		}
	}

	public void saveDefaults() throws IOException, MyGoConfigException {
		save(Objects.requireNonNull(defaults.get(), "defaults supplier returned null"));
	}

	private boolean isValidConfiguration(Path candidate) {
		if (!Files.isRegularFile(candidate)) {
			return false;
		}
		try {
			adapter.decode(Files.readString(candidate, StandardCharsets.UTF_8));
			return true;
		} catch (IOException | MyGoConfigException exception) {
			return false;
		}
	}

	private Attempt<T> tryRead(Path candidate) {
		if (!Files.isRegularFile(candidate)) {
			if (Files.notExists(candidate)) {
				return Attempt.missingAttempt();
			}
			return Attempt.failed("path is not a regular file");
		}
		try {
			return Attempt.success(
					adapter.decode(Files.readString(candidate, StandardCharsets.UTF_8))
			);
		} catch (IOException | MyGoConfigException exception) {
			String message = exception.getMessage();
			return Attempt.failed(
					exception.getClass().getSimpleName()
							+ (message == null || message.isBlank() ? "" : ": " + message)
			);
		}
	}

	private static void writeForced(Path file, byte[] content) throws IOException {
		try (FileChannel channel = FileChannel.open(
				file,
				StandardOpenOption.WRITE,
				StandardOpenOption.TRUNCATE_EXISTING
		)) {
			ByteBuffer buffer = ByteBuffer.wrap(content);
			while (buffer.hasRemaining()) {
				channel.write(buffer);
			}
			channel.force(true);
		}
	}

	private static void forceExistingFile(Path file) throws IOException {
		try (FileChannel channel = FileChannel.open(file, StandardOpenOption.WRITE)) {
			channel.force(true);
		}
	}

	private static void moveReplacing(Path source, Path target) throws IOException {
		try {
			Files.move(
					source,
					target,
					StandardCopyOption.ATOMIC_MOVE,
					StandardCopyOption.REPLACE_EXISTING
			);
		} catch (AtomicMoveNotSupportedException exception) {
			Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private static void deleteTemporary(Path temporary) {
		if (temporary == null) {
			return;
		}
		try {
			Files.deleteIfExists(temporary);
		} catch (IOException ignored) {
			// Best effort only; the primary and backup decisions are already complete.
		}
	}

	private interface Adapter<T> {
		String encode(T value);

		DecodedConfig<T> decode(String json) throws MyGoConfigException;
	}

	private record Attempt<T>(
			DecodedConfig<T> decoded,
			boolean missing,
			String failure
	) {
		private static <T> Attempt<T> success(DecodedConfig<T> decoded) {
			return new Attempt<>(Objects.requireNonNull(decoded, "decoded"), false, "");
		}

		private static <T> Attempt<T> missingAttempt() {
			return new Attempt<>(null, true, "");
		}

		private static <T> Attempt<T> failed(String failure) {
			return new Attempt<>(null, false, Objects.requireNonNull(failure, "failure"));
		}
	}
}
