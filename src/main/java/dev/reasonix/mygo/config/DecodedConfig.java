package dev.reasonix.mygo.config;

import java.util.Objects;

/**
 * A validated current configuration plus its source-format metadata.
 */
public record DecodedConfig<T>(
		T value,
		int sourceFormatVersion,
		boolean migrated
) {
	public DecodedConfig {
		Objects.requireNonNull(value, "value");
		if (sourceFormatVersion < ConfigFormat.LEGACY_UNVERSIONED
				|| sourceFormatVersion > ConfigFormat.CURRENT_VERSION) {
			throw new IllegalArgumentException("sourceFormatVersion is unsupported");
		}
		if (migrated != (sourceFormatVersion != ConfigFormat.CURRENT_VERSION)) {
			throw new IllegalArgumentException("migrated does not match sourceFormatVersion");
		}
	}
}
