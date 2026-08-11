package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.aim.AimPoint3;
import dev.reasonix.mygo.aim.AimRay;
import dev.reasonix.mygo.aim.AimViewBasis;
import dev.reasonix.mygo.aim.HiddenAimResolver;
import dev.reasonix.mygo.aim.MinecraftHiddenRaycaster;
import dev.reasonix.mygo.aim.MinecraftRaycastResult;
import dev.reasonix.mygo.aim.ResolvedAimOffset;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.AimToken;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;
import java.util.Optional;

/** Shared action-time accuracy and ordinary hidden-ray adapter. */
public final class ServerHiddenAimResolver {
	private ServerHiddenAimResolver() {
	}

	public static Optional<ResolvedServerAim> resolve(
			ServerPlayer player,
			ServerAccuracySession accuracy,
			AimToken token,
			boolean randomizationEnabled
	) {
		ServerPlayer checkedPlayer = Objects.requireNonNull(player, "player");
		ServerAccuracySession checkedAccuracy = Objects.requireNonNull(
				accuracy,
				"accuracy"
		);
		AimToken checkedToken = Objects.requireNonNull(token, "token");
		AuthoritativeMovementSample sample =
				MyGoServerAccuracyRuntime.captureSample(checkedPlayer);
		ResolvedActionAccuracy actionAccuracy = checkedAccuracy.resolveActionAccuracy(
				checkedToken.moveSeq(),
				sample.serverTick(),
				checkedToken.authorityEpoch(),
				sample
		).orElse(null);
		if (actionAccuracy == null) {
			return Optional.empty();
		}

		AccuracySnapshot snapshot = actionAccuracy.identitySnapshot();
		double sampledSlope = actionAccuracy.step().computation().totalSlope();
		AimToken resolvedToken = new AimToken(
				checkedToken.sessionSeed(),
				checkedToken.actionId(),
				snapshot.moveSeq(),
				checkedToken.actionKind(),
				checkedToken.configRevision(),
				checkedToken.authorityEpoch()
		);
		GameplayConfig gameplay = checkedAccuracy.gameplayConfig();
		ResolvedAimOffset offset = HiddenAimResolver.resolve(
				resolvedToken,
				snapshot,
				sampledSlope,
				randomizationEnabled
		);
		AimViewBasis basis = AimViewBasis.fromMinecraftYawPitch(
				checkedPlayer.getYRot(),
				checkedPlayer.getXRot()
		);
		Vec3 eye = checkedPlayer.getEyePosition();
		AimRay ray = offset.rayFrom(
				new AimPoint3(eye.x, eye.y, eye.z),
				basis
		);
		MinecraftRaycastResult hit = MinecraftHiddenRaycaster.raycastDetailed(
				checkedPlayer,
				ray,
				checkedPlayer.blockInteractionRange(),
				checkedPlayer.entityInteractionRange(),
				sampledSlope,
				gameplay.accuracy().maxMovementSlope(),
				gameplay.blockTarget()
		);
		return Optional.of(new ResolvedServerAim(
				snapshot,
				sampledSlope,
				offset,
				ray,
				hit,
				actionAccuracy.source()
		));
	}
}
