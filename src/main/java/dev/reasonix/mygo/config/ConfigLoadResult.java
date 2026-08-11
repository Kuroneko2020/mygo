package dev.reasonix.mygo.config;

import java.util.Objects;

/**
 * A non-throwing load decision, including the recovery path and a report fit
 * for logging or a future configuration screen.
 */
public record ConfigLoadResult<T>(
		T value,
		Source source,
		boolean requiresSave,
		String report
) {
	public ConfigLoadResult {
		Objects.requireNonNull(value, "value");
		Objects.requireNonNull(source, "source");
		Objects.requireNonNull(report, "report");
		if (report.isBlank()) {
			throw new IllegalArgumentException("report must not be blank");
		}
	}

	public enum Source {
		PRIMARY,
		MIGRATED_PRIMARY,
		RECOVERED_BACKUP,
		DEFAULTS_MISSING,
		DEFAULTS_INVALID
	}
}
