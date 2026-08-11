package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.config.ClientAppearanceConfig;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.AimToken;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.ProtocolCapabilities;
import dev.reasonix.mygo.protocol.RuntimeMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientRuntimeStateTest {
	@Test
	void fallbackAppearanceChangesPublishOneCoherentView() {
		ClientRuntimeState state = new ClientRuntimeState(appearance(true));
		ClientRuntimeState.View visible = state.view();
		assertTrue(visible.appearance().appearanceEnabled());
		assertEquals(RuntimeMode.VISUAL_ONLY, visible.snapshot().mode());

		state.applyAppearance(appearance(false));
		ClientRuntimeState.View disabled = state.view();
		assertFalse(disabled.appearance().appearanceEnabled());
		assertEquals(RuntimeMode.DISABLED, disabled.snapshot().mode());
		assertEquals(0L, disabled.snapshot().configRevision());
		assertEquals(0L, disabled.snapshot().sessionSeed());
	}

	@Test
	void hidingAppearanceCannotDisableNegotiatedFullGameplay() {
		ClientRuntimeState state = new ClientRuntimeState(appearance(false));
		ConnectionSession session = acceptedSession(GameplayConfig.defaults());

		state.activate(session);
		ClientRuntimeState.View hidden = state.view();
		assertFalse(hidden.appearance().appearanceEnabled());
		assertEquals(RuntimeMode.FULL, hidden.snapshot().mode());
		assertSame(session.gameplayConfig(), hidden.snapshot().gameplayConfig());
		assertEquals(session.sessionSeed(), hidden.snapshot().sessionSeed());
		assertEquals(session.configRevision(), hidden.snapshot().configRevision());
		assertEquals(session.authorityEpoch(), hidden.snapshot().authorityEpoch());
		assertTrue(hidden.snapshot().authorityReady());
		assertEquals(MyGoProtocol.INITIAL_ACTION_ID, state.nextActionId());
		assertEquals(
				session.negotiatedCapabilities(),
				hidden.snapshot().capabilities()
		);

		state.applyAppearance(appearance(true));
		assertEquals(RuntimeMode.FULL, state.view().snapshot().mode());
	}

	@Test
	void disabledServerGameplayTracksVisualOnlyAndDisabledAppearanceModes() {
		ClientRuntimeState state = new ClientRuntimeState(appearance(true));
		state.activate(acceptedSession(GameplayConfig.safeDisabledDefaults()));
		assertEquals(RuntimeMode.VISUAL_ONLY, state.view().snapshot().mode());

		state.applyAppearance(appearance(false));
		assertEquals(RuntimeMode.DISABLED, state.view().snapshot().mode());

		state.resetToFallback();
		ClientRuntimeState.View reset = state.view();
		assertFalse(reset.appearance().appearanceEnabled());
		assertEquals(RuntimeMode.DISABLED, reset.snapshot().mode());
		assertEquals(0L, reset.snapshot().authorityEpoch());
		assertFalse(reset.snapshot().authorityReady());
		assertEquals(MyGoProtocol.INITIAL_ACTION_ID, state.nextActionId());
		assertEquals(ProtocolCapabilities.NONE, reset.snapshot().capabilities());
	}

	@Test
	void snapshotFallbackFailsClosedUntilMatchingSeedArrives() {
		ClientRuntimeState state = new ClientRuntimeState(appearance(true));
		state.activate(acceptedSession(GameplayConfig.defaults()));

		AimToken first = state.allocateAction(ActionKind.SECONDARY_USE, 20L).orElseThrow();
		assertEquals(0L, first.actionId());
		assertEquals(1234L, first.sessionSeed());
		assertEquals(1L, state.nextActionId());

		assertFalse(state.markActionAuthorityUnsynced(8L, 4L));
		assertEquals(3L, state.snapshot().authorityEpoch());
		assertFalse(state.markActionAuthorityUnsynced(7L, 3L));
		assertTrue(state.markActionAuthorityUnsynced(7L, 4L));
		assertEquals(4L, state.snapshot().authorityEpoch());
		assertEquals(1234L, state.snapshot().sessionSeed());
		assertFalse(state.snapshot().authorityReady());
		assertEquals(0L, state.nextActionId());
		assertTrue(state.allocateAction(ActionKind.SECONDARY_USE, 21L).isEmpty());

		assertFalse(state.applyActionAuthority(8L, 4L, 5678L, 0L));
		assertFalse(state.applyActionAuthority(7L, 4L, 1234L, 0L));
		assertTrue(state.applyActionAuthority(7L, 4L, 5678L, 0L));
		assertTrue(state.snapshot().authorityReady());
		assertEquals(5678L, state.snapshot().sessionSeed());
		AimToken replacement = state.allocateAction(
				ActionKind.PRIMARY_ACTION,
				22L
		).orElseThrow();
		assertEquals(0L, replacement.actionId());
		assertEquals(4L, replacement.authorityEpoch());
		assertEquals(5678L, replacement.sessionSeed());
		assertEquals(7L, replacement.configRevision());
		assertEquals(22L, replacement.moveSeq());

		assertFalse(state.applyActionAuthority(7L, 4L, 5678L, 0L));
		assertEquals(1L, state.nextActionId());
		assertFalse(state.applyActionAuthority(7L, 5L, 5678L, 0L));
		assertTrue(state.applyActionAuthority(7L, 5L, 9012L, 0L));
		assertEquals(0L, state.nextActionId());
		assertEquals(5L, state.snapshot().authorityEpoch());
		assertEquals(9012L, state.snapshot().sessionSeed());
		assertEquals(RuntimeMode.FULL, state.snapshot().mode());
		assertThrows(
				IllegalArgumentException.class,
				() -> state.applyActionAuthority(7L, 6L, 3456L, 1L)
		);
	}

	@Test
	void unsentReservationCanBeCancelledWithoutCreatingASequenceGap() {
		ClientRuntimeState state = new ClientRuntimeState(appearance(true));
		state.activate(acceptedSession(GameplayConfig.defaults()));

		AimToken firstAttempt = state.reserveAction(
				ActionKind.SECONDARY_USE,
				20L
		).orElseThrow();
		assertEquals(0L, firstAttempt.actionId());
		assertEquals(0L, state.nextActionId());
		assertTrue(state.cancelReservedAction(firstAttempt));
		assertEquals(0L, state.nextActionId());

		AimToken retry = state.reserveAction(
				ActionKind.SECONDARY_USE,
				21L
		).orElseThrow();
		assertEquals(0L, retry.actionId());
		state.commitReservedAction(retry);
		assertEquals(1L, state.nextActionId());
		assertFalse(state.cancelReservedAction(retry));
	}

	@Test
	void sentButUncommittedActionInvalidatesTheExactCurrentAuthority() {
		ClientRuntimeState state = new ClientRuntimeState(appearance(true));
		state.activate(acceptedSession(GameplayConfig.defaults()));
		AimToken sent = state.reserveAction(
				ActionKind.PRIMARY_ACTION,
				20L
		).orElseThrow();

		assertFalse(state.invalidateCurrentActionAuthority(
				sent.configRevision() + 1L,
				sent.authorityEpoch()
		));
		assertFalse(state.invalidateCurrentActionAuthority(
				sent.configRevision(),
				sent.authorityEpoch() + 1L
		));
		assertTrue(state.invalidateCurrentActionAuthority(
				sent.configRevision(),
				sent.authorityEpoch()
		));
		assertFalse(state.invalidateCurrentActionAuthority(
				sent.configRevision(),
				sent.authorityEpoch()
		));
		assertFalse(state.snapshot().authorityReady());
		assertEquals(sent.authorityEpoch(), state.snapshot().authorityEpoch());
		assertEquals(MyGoProtocol.INITIAL_ACTION_ID, state.nextActionId());
		assertTrue(state.reserveAction(ActionKind.PRIMARY_ACTION, 21L).isEmpty());
		assertFalse(state.applyActionAuthority(
				sent.configRevision(),
				sent.authorityEpoch(),
				sent.sessionSeed(),
				MyGoProtocol.INITIAL_ACTION_ID
		));

		assertTrue(state.applyActionAuthority(
				sent.configRevision(),
				sent.authorityEpoch() + 1L,
				5678L,
				MyGoProtocol.INITIAL_ACTION_ID
		));
		assertTrue(state.snapshot().authorityReady());
		assertEquals(0L, state.reserveAction(
				ActionKind.PRIMARY_ACTION,
				22L
		).orElseThrow().actionId());
	}

	private static ConnectionSession acceptedSession(GameplayConfig gameplay) {
		return new ConnectionSession(
				ConnectionSession.State.ACCEPTED,
				gameplay.gameplayEnabled()
						? RuntimeMode.FULL
						: RuntimeMode.VISUAL_ONLY,
				MyGoProtocol.PROTOCOL_MAJOR,
				MyGoProtocol.PROTOCOL_MINOR,
				ProtocolCapabilities.PREVIEW_ONLY,
				1234L,
				7L,
				3L,
				gameplay
		);
	}

	private static ClientAppearanceConfig appearance(boolean enabled) {
		ClientAppearanceConfig defaults = ClientAppearanceConfig.defaults();
		return new ClientAppearanceConfig(
				defaults.formatVersion(),
				enabled,
				defaults.csCrosshairEnabled(),
				defaults.csCrosshair(),
				defaults.vanillaCrosshairDynamicSpreadEnabled(),
				defaults.centerDotEnabled(),
				defaults.blockTargetFrameEnabled(),
				defaults.showFullSizeFrame(),
				defaults.frameColor(),
				defaults.frameWidthMultiplier(),
				defaults.actionMarkerEnabled(),
				defaults.actionMarkerDurationSeconds(),
				defaults.acceptedMarkerColor(),
				defaults.rejectedMarkerColor(),
				defaults.counterStopSoundEnabled(),
				defaults.counterStopSoundVolume()
		);
	}
}
