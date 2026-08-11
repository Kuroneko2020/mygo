package dev.reasonix.mygo.client;

import dev.reasonix.mygo.client.protocol.ClientCounterStopSoundState;
import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.config.ClientAppearanceConfig;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ProtocolCapabilities;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.payload.CounterStopSuccessS2C;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientCounterStopSoundControllerTest {
	private static final double EPSILON = 1.0e-6;

	@Test
	void acceptedEventPlaysOneScaledLocalUiClick() {
		RecordingSoundPlayer player = new RecordingSoundPlayer();
		ClientCounterStopSoundController controller = new ClientCounterStopSoundController(
				new ClientCounterStopSoundState(),
				player
		);
		CounterStopSuccessS2C event = new CounterStopSuccessS2C(3L, 4L, 0L);

		assertTrue(controller.accept(event, view(true, true, 0.50, RuntimeMode.FULL, true)));
		assertEquals(1, player.playCount);
		assertEquals(0.175, player.volume, EPSILON);
		assertEquals(1.80, player.pitch, EPSILON);
		assertFalse(controller.accept(event, view(true, true, 0.50, RuntimeMode.FULL, true)));
		assertEquals(1, player.playCount);
	}

	@Test
	void appearanceAndSoundPreferencesGatePlaybackAfterConsumingTheEvent() {
		assertPreferenceMuted(view(false, true, 1.0, RuntimeMode.FULL, true));
		assertPreferenceMuted(view(true, false, 1.0, RuntimeMode.FULL, true));
		assertPreferenceMuted(view(true, true, 0.0, RuntimeMode.FULL, true));
	}

	@Test
	void nonFullOrMissingCapabilityCannotPlay() {
		assertRejected(view(true, true, 1.0, RuntimeMode.VISUAL_ONLY, true));
		assertRejected(view(true, true, 1.0, RuntimeMode.DISABLED, true));
		assertRejected(view(true, true, 1.0, RuntimeMode.FULL, false));
	}

	private static void assertPreferenceMuted(ClientRuntimeState.View mutedView) {
		RecordingSoundPlayer player = new RecordingSoundPlayer();
		ClientCounterStopSoundController controller = new ClientCounterStopSoundController(
				new ClientCounterStopSoundState(),
				player
		);
		CounterStopSuccessS2C event = new CounterStopSuccessS2C(3L, 4L, 0L);

		assertFalse(controller.accept(event, mutedView));
		assertEquals(0, player.playCount);
		assertFalse(controller.accept(
				event,
				view(true, true, 1.0, RuntimeMode.FULL, true)
		));
		assertEquals(0, player.playCount);
	}

	private static void assertRejected(ClientRuntimeState.View rejectedView) {
		RecordingSoundPlayer player = new RecordingSoundPlayer();
		ClientCounterStopSoundController controller = new ClientCounterStopSoundController(
				new ClientCounterStopSoundState(),
				player
		);
		assertFalse(controller.accept(
				new CounterStopSuccessS2C(3L, 4L, 0L),
				rejectedView
		));
		assertEquals(0, player.playCount);
	}

	private static ClientRuntimeState.View view(
			boolean appearanceEnabled,
			boolean soundEnabled,
			double volume,
			RuntimeMode mode,
			boolean capability
	) {
		ClientAppearanceConfig defaults = ClientAppearanceConfig.defaults();
		ClientAppearanceConfig appearance = new ClientAppearanceConfig(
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
				defaults.actionMarkerEnabled(),
				defaults.actionMarkerDurationSeconds(),
				defaults.acceptedMarkerColor(),
				defaults.rejectedMarkerColor(),
				soundEnabled,
				volume
		);
		ClientRuntimeState.Snapshot snapshot = new ClientRuntimeState.Snapshot(
				mode,
				GameplayConfig.defaults(),
				capability
						? ProtocolCapabilities.of(ActionCapability.COUNTER_STOP_SOUND)
						: ProtocolCapabilities.NONE,
				3L,
				4L,
				99L,
				true
		);
		return new ClientRuntimeState.View(appearance, snapshot);
	}

	private static final class RecordingSoundPlayer
			implements ClientCounterStopSoundController.SoundPlayer {
		private int playCount;
		private float volume;
		private float pitch;

		@Override
		public void play(float volume, float pitch) {
			playCount++;
			this.volume = volume;
			this.pitch = pitch;
		}
	}
}
