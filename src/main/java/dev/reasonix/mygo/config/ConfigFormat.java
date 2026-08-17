package dev.reasonix.mygo.config;

/**
 * Shared on-disk configuration format identifiers.
 */
public final class ConfigFormat {
	/** The format written by this build. */
	public static final int CURRENT_VERSION = 3;

	/** A pre-versioned document using the version-one field layout. */
	static final int LEGACY_UNVERSIONED = 0;

	private ConfigFormat() {
	}

	static void requireCurrent(int formatVersion) {
		if (formatVersion != CURRENT_VERSION) {
			throw new IllegalArgumentException(
					"formatVersion must be " + CURRENT_VERSION + ", got " + formatVersion
			);
		}
	}
}
