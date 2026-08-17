package dev.reasonix.mygo.client;

import dev.reasonix.mygo.config.ClientAppearanceConfig;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.client.protocol.ClientCounterStopSoundState;
import dev.reasonix.mygo.client.protocol.ClientActionDispatcher;
import dev.reasonix.mygo.client.protocol.ClientAimProbeState;
import dev.reasonix.mygo.client.protocol.ClientPrimaryActionState;
import dev.reasonix.mygo.client.protocol.ClientReleaseUseState;
import dev.reasonix.mygo.client.protocol.ClientSecondaryUseState;
import dev.reasonix.mygo.client.protocol.ClientServerAccuracyState;
import dev.reasonix.mygo.client.protocol.MyGoClientProtocol;
import dev.reasonix.mygo.client.feedback.ClientActionFeedbackController;
import dev.reasonix.mygo.client.feedback.ClientActionFeedbackState;
import dev.reasonix.mygo.client.feedback.ClientCrosshairPulseState;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.world.entity.player.Player;

public final class MyGoClient implements ClientModInitializer {
	private static ClientConfigManager configManager;
	private static ClientRuntimeState runtime;
	private static ClientAimProbeController aimProbeController;
	private static ClientSecondaryUseController secondaryUseController;
	private static ClientPrimaryActionController primaryActionController;
	private static ClientReleaseUseController releaseUseController;
	private static ClientActionDispatcher actionDispatcher;

	@Override
	public void onInitializeClient() {
		configManager = ClientConfigManager.initialize();
		ClientAppearanceConfig appearance = configManager.current();
		runtime = new ClientRuntimeState(appearance);
		ClientAccuracyController accuracy = new ClientAccuracyController(
				GameplayConfig.defaults().accuracy()
		);
		ClientServerAccuracyState serverAccuracy = new ClientServerAccuracyState();
		ClientCounterStopSoundState counterStopSounds = new ClientCounterStopSoundState();
		ClientCounterStopSoundController counterStopSoundController =
				ClientCounterStopSoundController.minecraft(counterStopSounds);
		ClientAimProbeState aimProbes = new ClientAimProbeState();
		ClientSecondaryUseState secondaryUses = new ClientSecondaryUseState();
		ClientPrimaryActionState primaryActions = new ClientPrimaryActionState();
		ClientReleaseUseState releaseUses = new ClientReleaseUseState();
		ClientActionFeedbackState actionFeedback = new ClientActionFeedbackState();
		ClientCrosshairPulseState crosshairPulse = new ClientCrosshairPulseState();
		actionDispatcher = new ClientActionDispatcher();
		ClientActionFeedbackController feedbackController =
				new ClientActionFeedbackController(runtime, actionFeedback, crosshairPulse);
		aimProbeController = new ClientAimProbeController(
				runtime,
				serverAccuracy,
				aimProbes
		);
		secondaryUseController = new ClientSecondaryUseController(
				runtime,
				serverAccuracy,
				secondaryUses,
				feedbackController,
				actionDispatcher
		);
		primaryActionController = new ClientPrimaryActionController(
				runtime,
				serverAccuracy,
				primaryActions,
				feedbackController,
				actionDispatcher
		);
		releaseUseController = new ClientReleaseUseController(
				runtime,
				serverAccuracy,
				releaseUses,
				feedbackController,
				actionDispatcher
		);

		MyGoClientProtocol.register(
				runtime,
				accuracy,
				serverAccuracy,
				counterStopSounds,
				counterStopSoundController,
				feedbackController,
				aimProbes,
				actionDispatcher,
				secondaryUseController,
				primaryActionController,
				releaseUseController
		);
		ClientTickEvents.END_CLIENT_TICK.register(accuracy::tick);
		ClientTickEvents.START_CLIENT_TICK.register(client -> {
			ClientPrimaryActionController controller = primaryActionController;
			if (controller != null) {
				controller.advancePipelineTick();
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(client -> actionDispatcher.flush());
		VanillaSpreadCrosshair.register(accuracy, runtime, crosshairPulse);
		BlockTargetFrame.register(accuracy, runtime);
		ActionFeedbackHud.register(actionFeedback, runtime);
		CalibrationHud.register(accuracy, runtime, serverAccuracy, aimProbes);
	}

	/** Called only by the non-cancelling client action-boundary diagnostic mixin. */
	public static void observeAimProbe(dev.reasonix.mygo.protocol.ActionKind actionKind) {
		ClientAimProbeController controller = aimProbeController;
		if (controller != null) {
			controller.observe(actionKind);
		}
	}

	/** Called by the cancellable secondary-use boundary mixin. */
	public static boolean routeSecondaryUse() {
		ClientSecondaryUseController controller = secondaryUseController;
		return controller != null && controller.route();
	}

	/** Called by the cancellable ordinary-primary boundary mixin. */
	public static boolean routePrimaryStart() {
		ClientPrimaryActionController controller = primaryActionController;
		return controller != null && controller.routeInitialClick();
	}

	/** Called by the cancellable primary continuation boundary mixin. */
	public static boolean routePrimaryContinue(boolean down) {
		ClientPrimaryActionController controller = primaryActionController;
		return controller != null && controller.routeContinuation(down);
	}

	/** Called by the cancellable supported-vanilla-release boundary mixin. */
	public static boolean routeReleaseUse(Player player) {
		ClientReleaseUseController controller = releaseUseController;
		return controller != null && controller.route(player);
	}

	static ClientConfigManager configManager() {
		if (configManager == null) {
			throw new IllegalStateException("MyGO client configuration is not initialized");
		}
		return configManager;
	}

	static ClientRuntimeState runtime() {
		if (runtime == null) {
			throw new IllegalStateException("MyGO client runtime is not initialized");
		}
		return runtime;
	}
}
