package dev.reasonix.mygo.client.feedback;

import org.junit.jupiter.api.Test;

import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActionFeedbackVisibilityTest {
	@Test
	void rendersOnlyInEligibleFirstPersonHudState() {
		ActionFeedbackVisibility.Conditions eligible = eligible();
		assertTrue(ActionFeedbackVisibility.shouldRender(eligible));

		assertHidden(eligible, value -> copy(value, false, null, null, null, null, null, null, null, null, null));
		assertHidden(eligible, value -> copy(value, null, false, null, null, null, null, null, null, null, null));
		assertHidden(eligible, value -> copy(value, null, null, false, null, null, null, null, null, null, null));
		assertHidden(eligible, value -> copy(value, null, null, null, false, null, null, null, null, null, null));
		assertHidden(eligible, value -> copy(value, null, null, null, null, false, null, null, null, null, null));
		assertHidden(eligible, value -> copy(value, null, null, null, null, null, false, null, null, null, null));
		assertHidden(eligible, value -> copy(value, null, null, null, null, null, null, false, null, null, null));
		assertHidden(eligible, value -> copy(value, null, null, null, null, null, null, null, true, null, null));
		assertHidden(eligible, value -> copy(value, null, null, null, null, null, null, null, null, true, null));
		assertHidden(eligible, value -> copy(value, null, null, null, null, null, null, null, null, null, true));
	}

	private static void assertHidden(
			ActionFeedbackVisibility.Conditions eligible,
			UnaryOperator<ActionFeedbackVisibility.Conditions> mutation
	) {
		assertFalse(ActionFeedbackVisibility.shouldRender(mutation.apply(eligible)));
	}

	private static ActionFeedbackVisibility.Conditions eligible() {
		return new ActionFeedbackVisibility.Conditions(
				true,
				true,
				true,
				true,
				true,
				true,
				true,
				false,
				false,
				false
		);
	}

	private static ActionFeedbackVisibility.Conditions copy(
			ActionFeedbackVisibility.Conditions source,
			Boolean fullMarkerCapability,
			Boolean authorityReady,
			Boolean appearanceEnabled,
			Boolean markerEnabled,
			Boolean playerAvailable,
			Boolean gameModeAvailable,
			Boolean firstPerson,
			Boolean spectator,
			Boolean hudHidden,
			Boolean debugCrosshair
	) {
		return new ActionFeedbackVisibility.Conditions(
				fullMarkerCapability == null ? source.fullMarkerCapability() : fullMarkerCapability,
				authorityReady == null ? source.authorityReady() : authorityReady,
				appearanceEnabled == null ? source.appearanceEnabled() : appearanceEnabled,
				markerEnabled == null ? source.markerEnabled() : markerEnabled,
				playerAvailable == null ? source.playerAvailable() : playerAvailable,
				gameModeAvailable == null ? source.gameModeAvailable() : gameModeAvailable,
				firstPerson == null ? source.firstPerson() : firstPerson,
				spectator == null ? source.spectator() : spectator,
				hudHidden == null ? source.hudHidden() : hudHidden,
				debugCrosshair == null ? source.debugHudVisible() : debugCrosshair
		);
	}
}
