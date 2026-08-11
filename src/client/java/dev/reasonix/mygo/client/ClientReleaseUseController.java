package dev.reasonix.mygo.client;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.client.feedback.ClientActionFeedbackController;
import dev.reasonix.mygo.client.feedback.MarkerKind;
import dev.reasonix.mygo.client.protocol.ClientActionDispatcher;
import dev.reasonix.mygo.client.protocol.ClientReleaseUseLog;
import dev.reasonix.mygo.client.protocol.ClientReleaseUseState;
import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.client.protocol.ClientServerAccuracyState;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.AimToken;
import dev.reasonix.mygo.protocol.ReleaseUseOutcome;
import dev.reasonix.mygo.protocol.payload.ReleaseUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.ReleaseUseResultS2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Routes exact vanilla-bow release through the shared end-tick action FIFO. */
public final class ClientReleaseUseController {
	private static final long ERROR_LOG_INTERVAL_NANOS = 10_000_000_000L;

	private final ClientRuntimeState runtime;
	private final ClientServerAccuracyState serverAccuracy;
	private final ClientReleaseUseState actions;
	private final ClientActionFeedbackController feedback;
	private final ClientActionDispatcher dispatcher;
	private final Transport transport;
	private final BooleanSupplier debugEnabled;
	private long nextErrorLogNanos;

	ClientReleaseUseController(
			ClientRuntimeState runtime,
			ClientServerAccuracyState serverAccuracy,
			ClientReleaseUseState actions,
			ClientActionFeedbackController feedback,
			ClientActionDispatcher dispatcher
	) {
		this(
				runtime,
				serverAccuracy,
				actions,
				feedback,
				dispatcher,
				new FabricTransport(),
				() -> Minecraft.getInstance().getDebugOverlay().showDebugScreen()
		);
	}

	ClientReleaseUseController(
			ClientRuntimeState runtime,
			ClientServerAccuracyState serverAccuracy,
			ClientReleaseUseState actions,
			ClientActionFeedbackController feedback,
			ClientActionDispatcher dispatcher,
			Transport transport,
			BooleanSupplier debugEnabled
	) {
		this.runtime = Objects.requireNonNull(runtime, "runtime");
		this.serverAccuracy = Objects.requireNonNull(serverAccuracy, "serverAccuracy");
		this.actions = Objects.requireNonNull(actions, "actions");
		this.feedback = Objects.requireNonNull(feedback, "feedback");
		this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
		this.transport = Objects.requireNonNull(transport, "transport");
		this.debugEnabled = Objects.requireNonNull(debugEnabled, "debugEnabled");
	}

	/** @return true only when the caller must cancel the whole vanilla method. */
	public boolean route(Player player) {
		return route(new PlayerReleaseActor(Objects.requireNonNull(player, "player")));
	}

	boolean route(ReleaseActor actor) {
		ReleaseActor checkedActor = Objects.requireNonNull(actor, "actor");
		ClientRuntimeState.Snapshot active = runtime.snapshot();
		if (checkedActor.spectator()
				|| !ReleaseUsePolicy.shouldTakeOverShape(
						checkedActor.itemClass(),
						checkedActor.usingItem(),
						active.mode(),
						active.authorityReady(),
						active.fullCapability(ActionCapability.RELEASE_USE),
						active.fullCapability(ActionCapability.ACTION_AUTHORITY_SYNC)
				)) {
			return false;
		}
		if (!transport.canSend()) {
			return false;
		}

		PendingRelease release = new PendingRelease(
				checkedActor.yaw(),
				checkedActor.pitch()
		);
		if (!dispatcher.enqueue(() -> flushOne(release))) {
			return false;
		}
		checkedActor.releaseLocally();
		return true;
	}

	private void flushOne(PendingRelease release) {
		AimToken token = null;
		ReleaseUseAttemptC2S request = null;
		boolean sendReturned = false;
		try {
			ClientRuntimeState.Snapshot active = runtime.snapshot();
			if (!active.authorityReady()
					|| !active.fullCapability(ActionCapability.RELEASE_USE)
					|| !active.fullCapability(ActionCapability.ACTION_AUTHORITY_SYNC)
					|| !transport.canSend()) {
				return;
			}
			AccuracySnapshot snapshot = serverAccuracy.latest()
					.filter(value -> value.configRevision() == active.configRevision())
					.filter(value -> value.authorityEpoch() == active.authorityEpoch())
					.orElse(null);
			if (snapshot == null) {
				return;
			}

			token = runtime.reserveAction(
					ActionKind.RELEASE_USE,
					snapshot.moveSeq()
			).orElse(null);
			if (token == null) {
				return;
			}
			request = new ReleaseUseAttemptC2S(
					token.sessionSeed(), token.actionId(), token.moveSeq(),
					token.configRevision(), token.authorityEpoch(),
					release.yaw(), release.pitch()
			);
			actions.remember(request);
			transport.send(request);
			sendReturned = true;
			runtime.commitReservedAction(token);
			if (debugEnabled.getAsBoolean()) {
				ClientReleaseUseLog.logSent(request, snapshot);
			}
		} catch (RuntimeException failure) {
			if (!sendReturned) {
				if (request != null) {
					actions.forget(request);
				}
				if (token != null) {
					runtime.cancelReservedAction(token);
				}
			} else if (request != null) {
				runtime.invalidateCurrentActionAuthority(
						request.configRevision(), request.authorityEpoch()
				);
			}
			logFailure("flush", failure);
		}
	}

	public void receive(ReleaseUseResultS2C result) {
		try {
			if (!actions.accept(result, runtime.snapshot())) {
				return;
			}
			if (debugEnabled.getAsBoolean()) {
				ClientReleaseUseLog.logResult(result);
			}
			if (result.outcome() == ReleaseUseOutcome.FIRED) {
				feedback.acceptAuthoritative(
						result.authorityEpoch(), result.actionId(), MarkerKind.ACCEPTED,
						result.offsetX(), result.offsetY()
				);
			}
		} catch (RuntimeException failure) {
			logFailure("settlement", failure);
		}
	}

	public void clearForAuthorityBoundary(long authorityEpoch) {
		actions.clearForAuthorityBoundary();
		feedback.clearForAuthorityBoundary(authorityEpoch);
	}

	public void resetForSession() {
		actions.resetForSession();
		feedback.resetForSession();
	}

	private void logFailure(String stage, RuntimeException failure) {
		long now = System.nanoTime();
		if (now < nextErrorLogNanos) {
			return;
		}
		nextErrorLogNanos = now + ERROR_LOG_INTERVAL_NANOS;
		MyGo.LOGGER.warn("MyGO release-use {} failed closed", stage, failure);
	}

	interface ReleaseActor {
		Class<?> itemClass();

		boolean usingItem();

		boolean spectator();

		float yaw();

		float pitch();

		void releaseLocally();
	}

	interface Transport {
		boolean canSend();

		void send(ReleaseUseAttemptC2S request);
	}

	private record PendingRelease(float yaw, float pitch) {
		private PendingRelease {
			if (!Float.isFinite(yaw)) {
				throw new IllegalArgumentException("yaw must be finite");
			}
			if (!Float.isFinite(pitch) || pitch < -90.0F || pitch > 90.0F) {
				throw new IllegalArgumentException("pitch must be within [-90, 90]");
			}
		}
	}

	private record PlayerReleaseActor(Player player) implements ReleaseActor {
		private PlayerReleaseActor {
			Objects.requireNonNull(player, "player");
		}

		@Override
		public Class<?> itemClass() {
			return player.getUseItem().getItem().getClass();
		}

		@Override
		public boolean usingItem() {
			return player.isUsingItem();
		}

		@Override
		public boolean spectator() {
			return player.isSpectator();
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
		public void releaseLocally() {
			player.releaseUsingItem();
		}
	}

	private static final class FabricTransport implements Transport {
		@Override
		public boolean canSend() {
			return ClientPlayNetworking.canSend(ReleaseUseAttemptC2S.TYPE);
		}

		@Override
		public void send(ReleaseUseAttemptC2S request) {
			ClientPlayNetworking.send(request);
		}
	}
}
