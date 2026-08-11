package dev.reasonix.mygo.client;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.config.ClientAppearanceConfig;
import dev.reasonix.mygo.config.ConfigLoadResult;
import dev.reasonix.mygo.config.MyGoConfigException;
import dev.reasonix.mygo.config.MyGoConfigFile;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;

final class ClientConfigManager {
	static final String CLIENT_FILE_NAME = "mygo-client.json";
	private final MyGoConfigFile<ClientAppearanceConfig> file;
	private ClientAppearanceConfig current;

	private ClientConfigManager(
			MyGoConfigFile<ClientAppearanceConfig> file,
			ClientAppearanceConfig current
	) {
		this.file = Objects.requireNonNull(file, "file");
		this.current = Objects.requireNonNull(current, "current");
	}

	static ClientConfigManager initialize() {
		MyGoConfigFile<ClientAppearanceConfig> file = MyGoConfigFile.clientAppearance(
				FabricLoader.getInstance().getConfigDir().resolve(CLIENT_FILE_NAME)
		);
		ConfigLoadResult<ClientAppearanceConfig> result = file.load();
		switch (result.source()) {
			case PRIMARY -> MyGo.LOGGER.info(
					"Loaded {}: {}",
					CLIENT_FILE_NAME,
					result.report()
			);
			case DEFAULTS_INVALID -> MyGo.LOGGER.error(
					"Using safe defaults for {} without overwriting invalid files: {}",
					CLIENT_FILE_NAME,
					result.report()
			);
			default -> MyGo.LOGGER.warn(
					"Loaded {} with recovery: {}",
					CLIENT_FILE_NAME,
					result.report()
			);
		}

		if (result.requiresSave()
				&& result.source() != ConfigLoadResult.Source.DEFAULTS_INVALID) {
			try {
				file.save(result.value());
			} catch (IOException | MyGoConfigException exception) {
				MyGo.LOGGER.error(
						"Failed to persist recovered/default client configuration at {}",
						file.path(),
						exception
				);
			}
		}
		return new ClientConfigManager(file, result.value());
	}

	synchronized ClientAppearanceConfig current() {
		return current;
	}

	synchronized void save(ClientAppearanceConfig replacement)
			throws IOException, MyGoConfigException {
		Objects.requireNonNull(replacement, "replacement");
		file.save(replacement);
		current = replacement;
	}

	Path path() {
		return file.path();
	}
}
