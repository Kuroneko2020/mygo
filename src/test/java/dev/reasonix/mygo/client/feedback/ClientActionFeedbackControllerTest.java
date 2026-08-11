package dev.reasonix.mygo.client.feedback;

import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.config.ClientAppearanceConfig;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.ProtocolCapabilities;
import dev.reasonix.mygo.protocol.RuntimeMode;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientActionFeedbackControllerTest {
	private static final long REVISION = 7L;
	private static final long EPOCH = 3L;

	@Test
	void acceptsOnlyCurrentReadyFullMarkerAuthorityAndUsesAppearanceLifetime() {
		ClientRuntimeState runtime = runtime(ProtocolCapabilities.STAGE7_SECONDARY_USE);
		ClientActionFeedbackState feedback = new ClientActionFeedbackState();
		feedback.clearForAuthorityBoundary(EPOCH);
		AtomicLong now = new AtomicLong(1_000_000_000L);
		ClientActionFeedbackController controller = new ClientActionFeedbackController(
				runtime,
				feedback,
				now::get
		);

		assertTrue(controller.acceptAuthoritative(
				EPOCH,
				0L,
				MarkerKind.ACCEPTED,
				0.1,
				-0.2
		));
		assertFalse(controller.acceptAuthoritative(
				EPOCH,
				0L,
				MarkerKind.REJECTED,
				0.0,
				0.0
		));
		assertEquals(1, feedback.snapshot(1_119_999_999L).size());
		assertTrue(feedback.snapshot(1_120_000_000L).isEmpty());

		assertFalse(controller.acceptAuthoritative(
				EPOCH + 1L,
				1L,
				MarkerKind.ACCEPTED,
				0.0,
				0.0
		));
		assertTrue(runtime.markActionAuthorityUnsynced(REVISION, EPOCH + 1L));
		controller.clearForAuthorityBoundary(EPOCH + 1L);
		assertFalse(controller.acceptAuthoritative(
				EPOCH + 1L,
				0L,
				MarkerKind.ACCEPTED,
				0.0,
				0.0
		));
	}

	@Test
	void appearanceAndCapabilityGatesFailClosed() {
		ClientRuntimeState missingCapability = runtime(ProtocolCapabilities.PREVIEW_ONLY);
		ClientActionFeedbackState feedback = new ClientActionFeedbackState();
		feedback.clearForAuthorityBoundary(EPOCH);
		ClientActionFeedbackController controller = new ClientActionFeedbackController(
				missingCapability,
				feedback,
				() -> 0L
		);
		assertFalse(controller.acceptAuthoritative(
				EPOCH,
				0L,
				MarkerKind.ACCEPTED,
				0.0,
				0.0
		));

		ClientRuntimeState hidden = runtime(ProtocolCapabilities.STAGE7_SECONDARY_USE);
		hidden.applyAppearance(appearance(false, true));
		ClientActionFeedbackState hiddenFeedback = new ClientActionFeedbackState();
		hiddenFeedback.clearForAuthorityBoundary(EPOCH);
		ClientActionFeedbackController hiddenController = new ClientActionFeedbackController(
				hidden,
				hiddenFeedback,
				() -> 0L
		);
		assertFalse(hiddenController.acceptAuthoritative(
				EPOCH,
				0L,
				MarkerKind.ACCEPTED,
				0.0,
				0.0
		));

		hidden.applyAppearance(appearance(true, false));
		assertFalse(hiddenController.acceptAuthoritative(
				EPOCH,
				0L,
				MarkerKind.ACCEPTED,
				0.0,
				0.0
		));
	}

	@Test
	void validAuthorityPulsesWhenMarkerDisplayIsDisabledButInvalidAuthorityDoesNeither() {
		ClientRuntimeState runtime = runtime(ProtocolCapabilities.STAGE7_SECONDARY_USE);
		runtime.applyAppearance(appearance(true, false));
		ClientActionFeedbackState feedback = new ClientActionFeedbackState();
		feedback.clearForAuthorityBoundary(EPOCH);
		ClientCrosshairPulseState pulse = new ClientCrosshairPulseState();
		pulse.clearForAuthorityBoundary(EPOCH);
		AtomicLong now = new AtomicLong(1_000_000_000L);
		ClientActionFeedbackController controller = new ClientActionFeedbackController(
				runtime,
				feedback,
				pulse,
				now::get
		);

		assertFalse(controller.acceptAuthoritative(
				EPOCH,
				0L,
				MarkerKind.ACCEPTED,
				0.0,
				0.0
		));
		assertEquals(6.0, pulse.pulsePixels(now.get()));
		assertEquals(0, feedback.markerCount());

		ClientActionFeedbackState invalidFeedback = new ClientActionFeedbackState();
		invalidFeedback.clearForAuthorityBoundary(EPOCH);
		ClientCrosshairPulseState invalidPulse = new ClientCrosshairPulseState();
		invalidPulse.clearForAuthorityBoundary(EPOCH);
		ClientActionFeedbackController invalidController = new ClientActionFeedbackController(
				runtime,
				invalidFeedback,
				invalidPulse,
				now::get
		);
		assertFalse(invalidController.acceptAuthoritative(
				EPOCH + 1L,
				0L,
				MarkerKind.ACCEPTED,
				0.0,
				0.0
		));
		assertEquals(0.0, invalidPulse.pulsePixels(now.get()));
		assertEquals(0, invalidFeedback.markerCount());
	}

	private static ClientRuntimeState runtime(ProtocolCapabilities capabilities) {
		ClientRuntimeState runtime = new ClientRuntimeState(appearance(true, true));
		runtime.activate(new ConnectionSession(
				ConnectionSession.State.ACCEPTED,
				RuntimeMode.FULL,
				MyGoProtocol.PROTOCOL_MAJOR,
				MyGoProtocol.PROTOCOL_MINOR,
				capabilities,
				1234L,
				REVISION,
				EPOCH,
				GameplayConfig.defaults()
		));
		return runtime;
	}

	private static ClientAppearanceConfig appearance(
			boolean appearanceEnabled,
			boolean markerEnabled
	) {
		ClientAppearanceConfig defaults = ClientAppearanceConfig.defaults();
		return new ClientAppearanceConfig(
				defaults.formatVersion(),
				appearanceEnabled,
				defaults.csCrosshairEnabled(),
				defaults.csCrosshair(),
				defaults.vanillaCrosshairDynamicSpreadEnabled(),
				defaults.centerDotEnabled(),
				defaults.blockTargetFrameEnabled(),
				defaults.showFullSizeFrame(),
				defaults.frameColor(),
				defaults.frameWidthMultiplier(),
				markerEnabled,
				defaults.actionMarkerDurationSeconds(),
				defaults.acceptedMarkerColor(),
				defaults.rejectedMarkerColor(),
				defaults.counterStopSoundEnabled(),
				defaults.counterStopSoundVolume()
		);
	}
}
