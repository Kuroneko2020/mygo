package dev.reasonix.mygo.client;

import dev.reasonix.mygo.client.protocol.ClientCounterStopSoundState;
import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.config.ClientAppearanceConfig;
import dev.reasonix.mygo.protocol.payload.CounterStopSuccessS2C;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

import java.util.Objects;

/** Applies client preferences after accepting one authoritative success event. */
public final class ClientCounterStopSoundController {
	public static final float BASE_VOLUME = 0.35F;
	public static final float PITCH = 1.80F;

	private final ClientCounterStopSoundState state;
	private final SoundPlayer soundPlayer;

	public ClientCounterStopSoundController(
			ClientCounterStopSoundState state,
			SoundPlayer soundPlayer
	) {
		this.state = Objects.requireNonNull(state, "state");
		this.soundPlayer = Objects.requireNonNull(soundPlayer, "soundPlayer");
	}

	public static ClientCounterStopSoundController minecraft(
			ClientCounterStopSoundState state
	) {
		return new ClientCounterStopSoundController(
				state,
				(volume, pitch) -> Minecraft.getInstance().getSoundManager().play(
						SimpleSoundInstance.forUI(
								SoundEvents.UI_BUTTON_CLICK.value(),
								pitch,
								volume
						)
				)
		);
	}

	/** Returns true only when the accepted event produced one local sound. */
	public boolean accept(
			CounterStopSuccessS2C event,
			ClientRuntimeState.View runtime
	) {
		Objects.requireNonNull(event, "event");
		Objects.requireNonNull(runtime, "runtime");
		if (!state.accept(event, runtime.snapshot())) {
			return false;
		}

		ClientAppearanceConfig appearance = runtime.appearance();
		if (!appearance.appearanceEnabled()
				|| !appearance.counterStopSoundEnabled()
				|| appearance.counterStopSoundVolume() <= 0.0) {
			return false;
		}
		soundPlayer.play(
				(float) (BASE_VOLUME * appearance.counterStopSoundVolume()),
				PITCH
		);
		return true;
	}

	@FunctionalInterface
	public interface SoundPlayer {
		void play(float volume, float pitch);
	}
}
