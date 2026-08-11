package dev.reasonix.mygo.client.feedback;

/** Pure render predicate kept separate from Minecraft HUD extraction. */
public final class ActionFeedbackVisibility {
	private ActionFeedbackVisibility() {
	}

	public static boolean shouldRender(Conditions conditions) {
		return conditions.fullMarkerCapability()
				&& conditions.authorityReady()
				&& conditions.appearanceEnabled()
				&& conditions.markerEnabled()
				&& conditions.playerAvailable()
				&& conditions.gameModeAvailable()
				&& conditions.firstPerson()
				&& !conditions.spectator()
				&& !conditions.hudHidden()
				&& !conditions.debugHudVisible();
	}

	public record Conditions(
			boolean fullMarkerCapability,
			boolean authorityReady,
			boolean appearanceEnabled,
			boolean markerEnabled,
			boolean playerAvailable,
			boolean gameModeAvailable,
			boolean firstPerson,
			boolean spectator,
			boolean hudHidden,
			boolean debugHudVisible
	) {
	}
}
