package dev.reasonix.mygo.config;

import dev.reasonix.mygo.accuracy.AccuracyProfile;
import dev.reasonix.mygo.target.BlockTargetProfile;

import java.util.Objects;

/**
 * Immutable, server-owned gameplay configuration.
 *
 * <p>Clients may receive a synchronized copy for prediction and display, but
 * they must never treat their local file as authoritative gameplay state.</p>
 */
public record GameplayConfig(
		int formatVersion,
		boolean gameplayEnabled,
		boolean leftClickRandomizationEnabled,
		boolean rightClickRandomizationEnabled,
		AccuracyProfile accuracy,
		BlockTargetProfile blockTarget
) {
	/** Vanilla 26.2 ground-speed reference measured for the current prototype. */
	public static final double DEFAULT_REFERENCE_SPEED = 0.28062;
	/** Vanilla 26.2 upward jump reference measured for the current prototype. */
	public static final double DEFAULT_JUMP_VERTICAL_REFERENCE = 0.42;

	public GameplayConfig {
		ConfigFormat.requireCurrent(formatVersion);
		Objects.requireNonNull(accuracy, "accuracy");
		Objects.requireNonNull(blockTarget, "blockTarget");
	}

	public static GameplayConfig defaults() {
		return defaults(DEFAULT_REFERENCE_SPEED, DEFAULT_JUMP_VERTICAL_REFERENCE);
	}

	public static GameplayConfig defaults(
			double referenceSpeed,
			double jumpVerticalReference
	) {
		return new GameplayConfig(
				ConfigFormat.CURRENT_VERSION,
				true,
				true,
				true,
				AccuracyProfile.csStyle(referenceSpeed, jumpVerticalReference),
				BlockTargetProfile.defaults()
		);
	}

	/** Fail-closed value used only when both the primary and backup are invalid. */
	public static GameplayConfig safeDisabledDefaults() {
		GameplayConfig defaults = defaults();
		return new GameplayConfig(
				defaults.formatVersion(),
				false,
				defaults.leftClickRandomizationEnabled(),
				defaults.rightClickRandomizationEnabled(),
				defaults.accuracy(),
				defaults.blockTarget()
		);
	}
}
