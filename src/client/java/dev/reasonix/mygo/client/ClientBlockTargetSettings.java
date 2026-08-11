package dev.reasonix.mygo.client;

import dev.reasonix.mygo.config.ClientAppearanceConfig;

record ClientBlockTargetSettings(
		boolean framePreviewEnabled,
		boolean showFullSizeFrame,
		int frameColor,
		float frameWidthMultiplier,
		boolean clickMarkerEnabled,
		double clickMarkerDurationSeconds,
		int acceptedMarkerColor,
		int rejectedMarkerColor
) {
	ClientBlockTargetSettings {
		if (!Float.isFinite(frameWidthMultiplier) || frameWidthMultiplier <= 0.0F) {
			throw new IllegalArgumentException(
					"frameWidthMultiplier must be finite and greater than zero"
			);
		}
		if (!Double.isFinite(clickMarkerDurationSeconds)
				|| clickMarkerDurationSeconds <= 0.0
				|| clickMarkerDurationSeconds
				> ClientAppearanceConfig.MAX_ACTION_MARKER_DURATION_SECONDS) {
			throw new IllegalArgumentException(
					"clickMarkerDurationSeconds must be finite, greater than zero, and at most "
							+ ClientAppearanceConfig.MAX_ACTION_MARKER_DURATION_SECONDS
			);
		}
	}

	static ClientBlockTargetSettings defaults() {
		return new ClientBlockTargetSettings(
				true,
				false,
				0xCC55FFFF,
				1.0F,
				true,
				ClientAppearanceConfig.DEFAULT_ACTION_MARKER_DURATION_SECONDS,
				0xEEFFFFFF,
				0xEEFF5555
		);
	}

	static ClientBlockTargetSettings from(ClientAppearanceConfig config) {
		return new ClientBlockTargetSettings(
				config.appearanceEnabled() && config.blockTargetFrameEnabled(),
				config.showFullSizeFrame(),
				config.frameColor(),
				config.frameWidthMultiplier(),
				config.appearanceEnabled() && config.actionMarkerEnabled(),
				config.actionMarkerDurationSeconds(),
				config.acceptedMarkerColor(),
				config.rejectedMarkerColor()
		);
	}

}
