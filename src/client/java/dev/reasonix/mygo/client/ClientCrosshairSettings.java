package dev.reasonix.mygo.client;

import dev.reasonix.mygo.config.ClientAppearanceConfig;

record ClientCrosshairSettings(
		boolean masterEnabled,
		boolean spreadEnabled,
		boolean centerPointEnabled
) {
	static ClientCrosshairSettings defaults() {
		return new ClientCrosshairSettings(true, true, false);
	}

	static ClientCrosshairSettings from(ClientAppearanceConfig config) {
		return new ClientCrosshairSettings(
				config.appearanceEnabled(),
				config.vanillaCrosshairDynamicSpreadEnabled(),
				config.centerDotEnabled()
		);
	}
}
