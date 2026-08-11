package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.accuracy.Direction3;
import dev.reasonix.mygo.accuracy.SpreadSample;
import dev.reasonix.mygo.aim.AimPoint3;
import dev.reasonix.mygo.aim.AimRay;
import dev.reasonix.mygo.aim.AimViewBasis;
import dev.reasonix.mygo.aim.HiddenAimResolver;
import dev.reasonix.mygo.aim.MinecraftHiddenRaycaster;
import dev.reasonix.mygo.aim.ResolvedAimOffset;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.ActionSequenceDecision;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeStatus;
import dev.reasonix.mygo.protocol.AimToken;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.SnapshotLookup;
import dev.reasonix.mygo.protocol.payload.AimProbeC2S;
import dev.reasonix.mygo.protocol.payload.AimProbeResultS2C;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Server half of the F3-only stage-6 diagnostic. It reconstructs a hidden ray
 * but never touches, cancels, retries, or authorizes the original action.
 */
public final class MyGoServerAimProbeRuntime {
	private static final long ERROR_LOG_INTERVAL_NANOS = 10_000_000_000L;
	private static boolean registered;
	private static long nextErrorLogNanos;

	private MyGoServerAimProbeRuntime() {
	}

	public static synchronized void register() {
		if (registered) {
			return;
		}
		ServerPlayNetworking.registerGlobalReceiver(
				AimProbeC2S.TYPE,
				MyGoServerAimProbeRuntime::receive
		);
		registered = true;
	}

	private static void receive(
			AimProbeC2S request,
			ServerPlayNetworking.Context context
	) {
		ServerPlayer player = context.player();
		try {
			ConnectionSession connection = context.packetContext().get(
					MyGoProtocol.SESSION_KEY
			);
			ServerAccuracySession accuracy = context.packetContext().get(
					MyGoProtocol.ACCURACY_SESSION_KEY
			);
			if (!eligible(connection, accuracy)
					|| !ServerPlayNetworking.canSend(player, AimProbeResultS2C.TYPE)) {
				return;
			}

			ServerAimProbeSession probes = context.packetContext().get(
					MyGoProtocol.AIM_PROBE_SESSION_KEY
			);
			if (probes == null) {
				probes = new ServerAimProbeSession();
				context.packetContext().set(MyGoProtocol.AIM_PROBE_SESSION_KEY, probes);
			}

			ActionSequenceDecision sequence = probes.observe(request.probeId());
			if (sequence == ActionSequenceDecision.REJECT_GAP) {
				probes.resynchronizeAt(request.probeId());
				sequence = probes.observe(request.probeId());
				MyGo.LOGGER.debug(
						"Resynchronized MyGO read-only aim probe sequence at {} for {}",
						request.probeId(),
						player.getGameProfile().name()
				);
			}
			if (sequence == ActionSequenceDecision.REPLAY_CACHED) {
				AimProbeResultS2C replay = probes.cached(request.probeId())
						.map(AimProbeResultS2C::asReplay)
						.orElseGet(() -> AimProbeResultS2C.rejected(
								request,
								AimProbeStatus.SEQUENCE_STALE
						));
				send(player, replay);
				return;
			}
			if (sequence != ActionSequenceDecision.ACCEPT_NEW) {
				send(player, sequenceRejected(request, sequence));
				return;
			}

			AimProbeResultS2C result;
			try {
				result = resolve(player, accuracy, request);
			} catch (RuntimeException failure) {
				logFailure(player, request, failure);
				result = AimProbeResultS2C.rejected(
						request,
						AimProbeStatus.INTERNAL_ERROR
				);
			}
			probes.cache(result);
			send(player, result);
		} catch (RuntimeException failure) {
			logFailure(player, request, failure);
			try {
				send(player, AimProbeResultS2C.rejected(
						request,
						AimProbeStatus.INTERNAL_ERROR
				));
			} catch (RuntimeException ignored) {
				// The optional diagnostic must always fail open.
			}
		}
	}

	private static boolean eligible(
			ConnectionSession connection,
			ServerAccuracySession accuracy
	) {
		return connection != null
				&& connection.accepted()
				&& connection.mode() == RuntimeMode.FULL
				&& connection.supports(ActionCapability.HIDDEN_RAY_DIAGNOSTIC)
				&& accuracy != null;
	}

	private static AimProbeResultS2C resolve(
			ServerPlayer player,
			ServerAccuracySession accuracy,
			AimProbeC2S request
	) {
		if (request.configRevision() != accuracy.configRevision()) {
			return AimProbeResultS2C.rejected(request, AimProbeStatus.CONFIG_MISMATCH);
		}
		long serverTick = Integer.toUnsignedLong(
				player.level().getServer().getTickCount()
		);
		SnapshotLookup lookup = accuracy.findSnapshot(
				request.moveSeq(),
				serverTick,
				request.authorityEpoch()
		);
		if (lookup.status() != SnapshotLookup.Status.FOUND) {
			return AimProbeResultS2C.rejected(
					request,
					mapLookupStatus(lookup.status())
			);
		}
		if (player.getActiveItem().get(DataComponents.ATTACK_RANGE) != null) {
			return AimProbeResultS2C.rejected(
					request,
					AimProbeStatus.UNSUPPORTED_ATTACK_RANGE
			);
		}

		AccuracySnapshot snapshot = lookup.snapshot().orElseThrow();
		GameplayConfig gameplay = accuracy.gameplayConfig();
		AimToken token = new AimToken(
				accuracy.sessionSeed(),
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
		Vec3 eye = player.getEyePosition();
		AimRay ray = resolved.rayFrom(
				new AimPoint3(eye.x, eye.y, eye.z),
				basis
		);
		AimProbeHit hit = MinecraftHiddenRaycaster.raycast(
				player,
				ray,
				player.blockInteractionRange(),
				player.entityInteractionRange(),
				snapshot.computation().totalSlope(),
				gameplay.accuracy().maxMovementSlope(),
				gameplay.blockTarget()
		);
		SpreadSample offset = resolved.relativeOffset();
		Direction3 direction = ray.direction();
		return new AimProbeResultS2C(
				request.probeId(),
				request.moveSeq(),
				request.configRevision(),
				request.authorityEpoch(),
				request.actionKind(),
				AimProbeStatus.OK,
				false,
				offset.offsetX(),
				offset.offsetY(),
				direction.x(),
				direction.y(),
				direction.z(),
				hit
		);
	}

	private static boolean randomizationEnabled(
			GameplayConfig gameplay,
			ActionKind actionKind
	) {
		return switch (actionKind) {
			case PRIMARY_ACTION -> gameplay.leftClickRandomizationEnabled();
			case SECONDARY_USE -> gameplay.rightClickRandomizationEnabled();
			case RELEASE_USE, PROJECTILE_USE -> false;
		};
	}

	private static AimProbeStatus mapLookupStatus(SnapshotLookup.Status status) {
		return switch (status) {
			case MISSING -> AimProbeStatus.SNAPSHOT_MISSING;
			case EXPIRED -> AimProbeStatus.SNAPSHOT_EXPIRED;
			case CONFIG_MISMATCH -> AimProbeStatus.CONFIG_MISMATCH;
			case AUTHORITY_MISMATCH -> AimProbeStatus.AUTHORITY_MISMATCH;
			case FUTURE_TICK -> AimProbeStatus.FUTURE_TICK;
			case FOUND -> throw new IllegalArgumentException("FOUND is not a failure");
		};
	}

	private static AimProbeResultS2C sequenceRejected(
			AimProbeC2S request,
			ActionSequenceDecision decision
	) {
		AimProbeStatus status = switch (decision) {
			case REJECT_STALE, REPLAY_CACHED -> AimProbeStatus.SEQUENCE_STALE;
			case REJECT_GAP -> AimProbeStatus.SEQUENCE_GAP;
			case REJECT_EXHAUSTED -> AimProbeStatus.SEQUENCE_EXHAUSTED;
			case ACCEPT_NEW -> throw new IllegalArgumentException("accepted sequence is not rejected");
		};
		return AimProbeResultS2C.rejected(request, status);
	}

	private static void send(ServerPlayer player, AimProbeResultS2C result) {
		if (ServerPlayNetworking.canSend(player, AimProbeResultS2C.TYPE)) {
			ServerPlayNetworking.send(player, result);
		}
	}

	private static synchronized void logFailure(
			ServerPlayer player,
			AimProbeC2S request,
			RuntimeException failure
	) {
		long now = System.nanoTime();
		if (now < nextErrorLogNanos) {
			return;
		}
		nextErrorLogNanos = now + ERROR_LOG_INTERVAL_NANOS;
		MyGo.LOGGER.warn(
				"MyGO aim probe {} for {} failed open",
				request.probeId(),
				player.getGameProfile().name(),
				failure
		);
	}
}
