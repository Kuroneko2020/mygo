package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.accuracy.Direction3;
import dev.reasonix.mygo.accuracy.SpreadSample;
import dev.reasonix.mygo.aim.AimActionContext;
import dev.reasonix.mygo.aim.ResolvedAimOffset;
import dev.reasonix.mygo.protocol.ActionAdmission;
import dev.reasonix.mygo.protocol.ActionAdmissionStatus;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.AimToken;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.ReleaseUseItemClassifier;
import dev.reasonix.mygo.protocol.ReleaseUseKind;
import dev.reasonix.mygo.protocol.ReleaseUseOutcome;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.payload.ReleaseUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.ReleaseUseResultS2C;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.fabricmc.fabric.api.networking.v1.context.PacketContextProvider;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import java.util.Objects;

/** Executes one replay-safe, server-authoritative vanilla release. */
public final class MyGoServerReleaseUseRuntime {
	private static final long ERROR_LOG_INTERVAL_NANOS = 10_000_000_000L;
	private static final PacketContext.Key<ServerReleaseUseSession> SESSION_KEY =
			PacketContext.key(MyGo.id("server_release_use_session"));

	private static volatile boolean registered;
	private static long nextErrorLogNanos;
	private static final FailureReporter IGNORE_FAILURE = (stage, failure) -> {
	};

	private MyGoServerReleaseUseRuntime() {
	}

	public static synchronized void register() {
		if (registered) {
			return;
		}
		ServerPlayNetworking.registerGlobalReceiver(
				ReleaseUseAttemptC2S.TYPE,
				MyGoServerReleaseUseRuntime::receive
		);
		registered = true;
	}

	public static boolean shouldSuppressRawRelease(
			ServerGamePacketListenerImpl listener,
			ServerboundPlayerActionPacket packet
	) {
		Objects.requireNonNull(listener, "listener");
		Objects.requireNonNull(packet, "packet");
		ConnectionSession connection = packetContext(listener).get(
				MyGoProtocol.SESSION_KEY
		);
		ReleaseUseKind kind = ReleaseUseItemClassifier.classify(listener.getPlayer());
		return shouldSuppressRawReleaseShape(
				authoritativeRouteNegotiated(connection),
				connection != null && connection.supports(ActionCapability.TRIDENT_RELEASE),
				packet.getAction(),
				kind
		);
	}

	static boolean shouldSuppressRawReleaseShape(
			boolean negotiated,
			boolean tridentReleaseCapability,
			ServerboundPlayerActionPacket.Action action,
			ReleaseUseKind kind
	) {
		if (!negotiated
				|| action != ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM) {
			return false;
		}
		return switch (Objects.requireNonNull(kind, "kind")) {
			case BOW -> true;
			case TRIDENT_THROW -> tridentReleaseCapability;
			case BYPASS -> false;
		};
	}

	static boolean authoritativeRouteNegotiated(ConnectionSession connection) {
		return connection != null
				&& connection.accepted()
				&& connection.mode() == RuntimeMode.FULL
				&& connection.supports(ActionCapability.RELEASE_USE)
				&& connection.supports(ActionCapability.ACTION_AUTHORITY_SYNC);
	}

	static ReleaseUseResultS2C execute(
			ConnectionSession connection,
			ServerAccuracySession accuracy,
			ServerReleaseUseSession actions,
			ReleaseUseAttemptC2S request,
			ReleaseActor actor
	) {
		return execute(
				connection,
				accuracy,
				actions,
				request,
				actor,
				IGNORE_FAILURE
		);
	}

	static boolean supportsReleaseKind(ConnectionSession connection, ReleaseUseKind kind) {
		if (!authoritativeRouteNegotiated(connection)) return false;
		return switch (Objects.requireNonNull(kind, "kind")) {
			case BOW -> true;
			case TRIDENT_THROW -> connection.supports(ActionCapability.TRIDENT_RELEASE);
			case BYPASS -> false;
		};
	}

	static ReleaseUseResultS2C execute(
			ConnectionSession connection,
			ServerAccuracySession accuracy,
			ServerReleaseUseSession actions,
			ReleaseUseAttemptC2S request,
			ReleaseActor actor,
			FailureReporter failureReporter
	) {
		Objects.requireNonNull(connection, "connection");
		Objects.requireNonNull(accuracy, "accuracy");
		Objects.requireNonNull(actions, "actions");
		Objects.requireNonNull(request, "request");
		Objects.requireNonNull(actor, "actor");
		Objects.requireNonNull(failureReporter, "failureReporter");
		if (!authoritativeRouteNegotiated(connection)) {
			return ReleaseUseResultS2C.technical(
					request, ReleaseUseOutcome.REJECTED_ACTION,
					accuracy.nextExpectedActionId()
			);
		}

		AimToken candidate = new AimToken(
				request.sessionSeed(), request.actionId(), request.moveSeq(),
				ActionKind.RELEASE_USE, request.configRevision(),
				request.authorityEpoch()
		);
		ActionAdmission admission = accuracy.admitAction(candidate);
		if (admission.status() == ActionAdmissionStatus.REPLAY_CACHED) {
			return actions.cached(request)
					.map(ReleaseUseResultS2C::asReplay)
					.orElseGet(() -> ReleaseUseResultS2C.technical(
							request, ReleaseUseOutcome.REJECTED_ACTION,
							accuracy.nextExpectedActionId()
					));
		}
		if (admission.status() != ActionAdmissionStatus.ACCEPT_NEW) {
			return ReleaseUseResultS2C.technical(
					request, ReleaseUseOutcome.REJECTED_ACTION,
					accuracy.nextExpectedActionId()
			);
		}

		ReleaseUseResultS2C result;
		ReleaseExecutionStage executionStage = ReleaseExecutionStage.STATE_CHECK;
		try {
			ReleaseUseKind kind = actor.releaseKind();
			if (kind == ReleaseUseKind.BYPASS) {
				result = ReleaseUseResultS2C.technical(
						request, ReleaseUseOutcome.REJECTED_STATE,
						accuracy.nextExpectedActionId()
				);
			} else if (!supportsReleaseKind(connection, kind)) {
				result = ReleaseUseResultS2C.technical(
						request, ReleaseUseOutcome.REJECTED_ACTION,
						accuracy.nextExpectedActionId()
				);
			} else {
				executionStage = ReleaseExecutionStage.AIM_RESOLUTION;
				ServerReleaseAimResolver.Resolution resolution =
						ServerReleaseAimResolver.resolve(
								accuracy,
								admission.token().orElseThrow(),
								actor.movementSample(),
								actor.yaw(),
								actor.pitch(),
								accuracy.gameplayConfig().rightClickRandomizationEnabled()
						).orElse(null);
				if (resolution == null) {
					result = ReleaseUseResultS2C.technical(
							request, ReleaseUseOutcome.REJECTED_STATE,
							accuracy.nextExpectedActionId()
					);
				} else {
					int projectileCount;
					executionStage = ReleaseExecutionStage.CONTEXT_OPEN;
					try (AimActionContext.Scope scope = AimActionContext.open(
							actor.ownerIdentity(), resolution.aimOffset(),
							resolution.authoritativeView()
					)) {
						executionStage = ReleaseExecutionStage.VANILLA_RELEASE;
						actor.releaseUsingItem();
						executionStage = ReleaseExecutionStage.SCOPE_COUNT;
						projectileCount = scope.projectileRotationCount();
						executionStage = ReleaseExecutionStage.SCOPE_CLOSE;
					}
					executionStage = ReleaseExecutionStage.RESULT_BUILD;
					result = resolvedResult(
							request, accuracy, resolution, projectileCount
					);
				}
			}
		} catch (RuntimeException failure) {
			try {
				failureReporter.report(executionStage, failure);
			} catch (RuntimeException ignored) {
				// Diagnostics must never replace the deterministic terminal result.
			}
			try {
				actor.stopUsingItem();
			} catch (RuntimeException ignored) {
				// The terminal result must remain deterministic even if cleanup fails.
			}
			result = ReleaseUseResultS2C.technical(
					request, ReleaseUseOutcome.INTERNAL_ERROR,
					accuracy.nextExpectedActionId()
			);
		}
		actions.cache(request, result);
		return result;
	}

	private static ReleaseUseResultS2C resolvedResult(
			ReleaseUseAttemptC2S request,
			ServerAccuracySession accuracy,
			ServerReleaseAimResolver.Resolution resolution,
			int projectileCount
	) {
		ResolvedAimOffset resolved = resolution.aimOffset();
		SpreadSample offset = resolved.relativeOffset();
		Direction3 direction = resolved.directionFor(resolution.authoritativeView());
		ReleaseUseOutcome outcome = projectileCount > 0
				? ReleaseUseOutcome.FIRED
				: ReleaseUseOutcome.NOT_FIRED;
		return new ReleaseUseResultS2C(
				request.actionId(), request.moveSeq(), request.configRevision(),
				request.authorityEpoch(), outcome, false,
				accuracy.nextExpectedActionId(), projectileCount,
				resolved.sampledSlope(), offset.offsetX(), offset.offsetY(),
				direction.x(), direction.y(), direction.z()
		);
	}

	private static void receive(
			ReleaseUseAttemptC2S request,
			ServerPlayNetworking.Context context
	) {
		ServerPlayer player = context.player();
		ConnectionSession connection = context.packetContext().get(
				MyGoProtocol.SESSION_KEY
		);
		ServerAccuracySession accuracy = context.packetContext().get(
				MyGoProtocol.ACCURACY_SESSION_KEY
		);
		if (!authoritativeRouteNegotiated(connection)
				|| accuracy == null
				|| !ServerPlayNetworking.canSend(player, ReleaseUseResultS2C.TYPE)) {
			return;
		}
		ServerReleaseUseSession actions = context.packetContext().get(SESSION_KEY);
		if (actions == null) {
			actions = new ServerReleaseUseSession();
			context.packetContext().set(SESSION_KEY, actions);
		}
		ReleaseUseResultS2C result;
		try {
			ServerPlayerReleaseActor actor = new ServerPlayerReleaseActor(player);
			result = execute(
					connection,
					accuracy,
					actions,
					request,
					actor,
					(stage, failure) -> logFailure(
							player,
							request,
							stage.name(),
							failure
					)
			);
		} catch (RuntimeException failure) {
			logFailure(player, request, "RECEIVER", failure);
			return;
		}
		ServerPlayNetworking.send(player, result);
	}

	public static void clear(ServerGamePacketListenerImpl listener) {
		packetContext(listener).set(SESSION_KEY, null);
	}

	private static PacketContext packetContext(ServerGamePacketListenerImpl listener) {
		return ((PacketContextProvider) listener).getPacketContext();
	}

	private static synchronized void logFailure(
			ServerPlayer player,
			ReleaseUseAttemptC2S request,
			String stage,
			RuntimeException failure
	) {
		long now = System.nanoTime();
		if (now < nextErrorLogNanos) {
			return;
		}
		nextErrorLogNanos = now + ERROR_LOG_INTERVAL_NANOS;
		MyGo.LOGGER.warn(
				"MyGO release use {} for {} failed closed at {}",
				request.actionId(), player.getGameProfile().name(), stage, failure
		);
	}

	enum ReleaseExecutionStage {
		STATE_CHECK,
		AIM_RESOLUTION,
		CONTEXT_OPEN,
		VANILLA_RELEASE,
		SCOPE_COUNT,
		SCOPE_CLOSE,
		RESULT_BUILD
	}

	@FunctionalInterface
	interface FailureReporter {
		void report(ReleaseExecutionStage stage, RuntimeException failure);
	}

	interface ReleaseActor {
		Object ownerIdentity();

		ReleaseUseKind releaseKind();

		float yaw();

		float pitch();

		AuthoritativeMovementSample movementSample();

		void releaseUsingItem();

		void stopUsingItem();
	}

	private record ServerPlayerReleaseActor(ServerPlayer player) implements ReleaseActor {
		private ServerPlayerReleaseActor {
			Objects.requireNonNull(player, "player");
		}

		@Override
		public Object ownerIdentity() {
			return player;
		}

		@Override
		public ReleaseUseKind releaseKind() {
			return ReleaseUseItemClassifier.classify(player);
		}

		@Override
		public float yaw() {
			return player.getYRot();
		}

		@Override
		public float pitch() {
			return player.getXRot();
		}

		@Override
		public AuthoritativeMovementSample movementSample() {
			return MyGoServerAccuracyRuntime.captureSample(player);
		}

		@Override
		public void releaseUsingItem() {
			player.releaseUsingItem();
		}

		@Override
		public void stopUsingItem() {
			player.stopUsingItem();
		}
	}
}
