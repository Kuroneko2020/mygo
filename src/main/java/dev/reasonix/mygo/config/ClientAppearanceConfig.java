package dev.reasonix.mygo.config;

import java.util.Objects;

/**
 * Immutable client-owned presentation preferences.
 *
 * <p>Nothing in this record can enable gameplay, alter an authoritative ray,
 * or override server-owned accuracy and block-target parameters.</p>
 */
public record ClientAppearanceConfig(
		int formatVersion,
		boolean appearanceEnabled,
		boolean csCrosshairEnabled,
		CsCrosshairConfig csCrosshair,
		boolean vanillaCrosshairDynamicSpreadEnabled,
		boolean centerDotEnabled,
		boolean blockTargetFrameEnabled,
		boolean showFullSizeFrame,
		int frameColor,
		float frameWidthMultiplier,
		boolean actionMarkerEnabled,
		double actionMarkerDurationSeconds,
		int acceptedMarkerColor,
		int rejectedMarkerColor,
		boolean counterStopSoundEnabled,
		double counterStopSoundVolume
) {
	public static final double DEFAULT_ACTION_MARKER_DURATION_SECONDS = 0.12;
	public static final double MAX_ACTION_MARKER_DURATION_SECONDS = 2.0;

	public ClientAppearanceConfig {
		ConfigFormat.requireCurrent(formatVersion);
		Objects.requireNonNull(csCrosshair, "csCrosshair");
		if (!Float.isFinite(frameWidthMultiplier) || frameWidthMultiplier <= 0.0F) {
			throw new IllegalArgumentException(
					"frameWidthMultiplier must be finite and greater than zero"
			);
		}
		if (!Double.isFinite(actionMarkerDurationSeconds)
				|| actionMarkerDurationSeconds <= 0.0
				|| actionMarkerDurationSeconds > MAX_ACTION_MARKER_DURATION_SECONDS) {
			throw new IllegalArgumentException(
					"actionMarkerDurationSeconds must be finite, greater than zero, and at most "
							+ MAX_ACTION_MARKER_DURATION_SECONDS
			);
		}
		if (!Double.isFinite(counterStopSoundVolume)
				|| counterStopSoundVolume < 0.0
				|| counterStopSoundVolume > 1.0) {
			throw new IllegalArgumentException(
					"counterStopSoundVolume must be finite and between 0 and 1"
			);
		}
	}

	public static ClientAppearanceConfig defaults() {
		return new ClientAppearanceConfig(
				ConfigFormat.CURRENT_VERSION,
				true,
				false,
				CsCrosshairConfig.defaults(),
				true,
				false,
				true,
				false,
				0xCC55FFFF,
				1.0F,
				true,
				DEFAULT_ACTION_MARKER_DURATION_SECONDS,
				0xEEFFFFFF,
				0xEEFF5555,
				true,
				1.0
		);
	}
}
