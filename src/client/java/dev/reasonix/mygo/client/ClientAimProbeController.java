package dev.reasonix.mygo.client;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.accuracy.Direction3;
import dev.reasonix.mygo.accuracy.SpreadSample;
import dev.reasonix.mygo.aim.AimPoint3;
import dev.reasonix.mygo.aim.AimRay;
import dev.reasonix.mygo.aim.AimViewBasis;
import dev.reasonix.mygo.aim.HiddenAimResolver;
import dev.reasonix.mygo.aim.MinecraftHiddenRaycaster;
import dev.reasonix.mygo.aim.ResolvedAimOffset;
import dev.reasonix.mygo.client.protocol.ClientAimProbeState;
import dev.reasonix.mygo.client.protocol.ClientAimProbeLog;
import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.client.protocol.ClientServerAccuracyState;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeStatus;
import dev.reasonix.mygo.protocol.AimToken;
import dev.reasonix.mygo.protocol.payload.AimProbeC2S;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.phys.Vec3;

/** Observes eligible outer click boundaries only while F3 diagnostics are visible. */
final class ClientAimProbeController {
	private static final long ERROR_LOG_INTERVAL_NANOS = 10_000_000_000L;

	private final ClientRuntimeState runtime;
	private final ClientServerAccuracyState serverAccuracy;
	private final ClientAimProbeState probes;
	private long nextErrorLogNanos;

	ClientAimProbeController(
			ClientRuntimeState runtime,
			ClientServerAccuracyState serverAccuracy,
			ClientAimProbeState probes
	) {
		this.runtime = runtime;
		this.serverAccuracy = serverAccuracy;
		this.probes = probes;
	}

	void observe(ActionKind actionKind) {
		try {
			observeChecked(actionKind);
		} catch (RuntimeException failure) {
			logFailure(failure);
		}
	}

	private void observeChecked(ActionKind actionKind) {
		if (actionKind != ActionKind.PRIMARY_ACTION
				&& actionKind != ActionKind.SECONDARY_USE) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		ClientRuntimeState.Snapshot active = runtime.snapshot();
		if (!client.getDebugOverlay().showDebugScreen()
				|| !active.authorityReady()
				|| !active.fullCapability(ActionCapability.HIDDEN_RAY_DIAGNOSTIC)
				|| client.player == null
				|| client.level == null
				|| client.gameMode == null
				|| client.player.isSpectator()
				|| !ClientPlayNetworking.canSend(AimProbeC2S.TYPE)) {
			return;
		}

		AccuracySnapshot snapshot = serverAccuracy.latest()
				.filter(value -> value.configRevision() == active.configRevision())
				.filter(value -> value.authorityEpoch() == active.authorityEpoch())
				.orElse(null);
		if (snapshot == null) {
			return;
		}

		long probeId = probes.allocateProbeId();
		float yaw = client.player.getYRot();
		float pitch = client.player.getXRot();
		AimProbeC2S request = new AimProbeC2S(
				probeId,
				snapshot.moveSeq(),
				active.configRevision(),
				active.authorityEpoch(),
				actionKind,
				yaw,
				pitch
		);
		ClientAimProbeState.LocalPrediction local;
		try {
			local = predict(client, active, snapshot, request);
		} catch (RuntimeException failure) {
			logFailure(failure);
			local = ClientAimProbeState.LocalPrediction.rejected(
					request.probeId(),
					request.moveSeq(),
					request.configRevision(),
					request.authorityEpoch(),
					request.actionKind(),
					AimProbeStatus.INTERNAL_ERROR
			);
		}
		probes.remember(local);
		ClientPlayNetworking.send(request);
		ClientAimProbeLog.logSent(request, snapshot, local);
	}

	private static ClientAimProbeState.LocalPrediction predict(
			Minecraft client,
			ClientRuntimeState.Snapshot active,
			AccuracySnapshot snapshot,
			AimProbeC2S request
	) {
		if (client.player.getActiveItem().get(DataComponents.ATTACK_RANGE) != null) {
			return ClientAimProbeState.LocalPrediction.rejected(
					request.probeId(),
					request.moveSeq(),
					request.configRevision(),
					request.authorityEpoch(),
					request.actionKind(),
					AimProbeStatus.UNSUPPORTED_ATTACK_RANGE
			);
		}

		GameplayConfig gameplay = active.gameplayConfig();
		AimToken token = new AimToken(
				active.sessionSeed(),
				request.probeId(),
				request.moveSeq(),
				request.actionKind(),
				request.configRevision(),
				request.authorityEpoch()
		);
		ResolvedAimOffset resolved = HiddenAimResolver.resolve(
				token,
				snapshot,
				randomizationEnabled(gameplay, request.actionKind())
		);
		AimViewBasis basis = AimViewBasis.fromMinecraftYawPitch(
				request.yaw(),
				request.pitch()
		);
		Vec3 eye = client.player.getEyePosition();
		AimRay ray = resolved.rayFrom(
				new AimPoint3(eye.x, eye.y, eye.z),
				basis
		);
		AimProbeHit hit = MinecraftHiddenRaycaster.raycast(
				client.player,
				ray,
				client.player.blockInteractionRange(),
				client.player.entityInteractionRange(),
				snapshot.computation().totalSlope(),
				gameplay.accuracy().maxMovementSlope(),
				gameplay.blockTarget()
		);
		SpreadSample offset = resolved.relativeOffset();
		Direction3 direction = ray.direction();
		return new ClientAimProbeState.LocalPrediction(
				request.probeId(),
				request.moveSeq(),
				request.configRevision(),
				request.authorityEpoch(),
				request.actionKind(),
				AimProbeStatus.OK,
				offset,
				direction,
				hit
		);
	}

	private static boolean randomizationEnabled(
			GameplayConfig gameplay,
			ActionKind actionKind
	) {
		return actionKind == ActionKind.PRIMARY_ACTION
				? gameplay.leftClickRandomizationEnabled()
				: gameplay.rightClickRandomizationEnabled();
	}

	private void logFailure(RuntimeException failure) {
		long now = System.nanoTime();
		if (now < nextErrorLogNanos) {
			return;
		}
		nextErrorLogNanos = now + ERROR_LOG_INTERVAL_NANOS;
		MyGo.LOGGER.warn("MyGO client aim probe failed open", failure);
	}
}
