package dev.reasonix.mygo.client;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.client.feedback.ClientActionFeedbackController;
import dev.reasonix.mygo.client.feedback.MarkerKind;
import dev.reasonix.mygo.client.mixin.MultiPlayerGameModeInvoker;
import dev.reasonix.mygo.client.protocol.ClientActionDispatcher;
import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.client.protocol.ClientSecondaryUseState;
import dev.reasonix.mygo.client.protocol.ClientSecondaryUseLog;
import dev.reasonix.mygo.client.protocol.ClientServerAccuracyState;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ActionExecutionHand;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.ActionSettlementOutcome;
import dev.reasonix.mygo.protocol.AimToken;
import dev.reasonix.mygo.protocol.SecondaryUsePolicy;
import dev.reasonix.mygo.protocol.payload.SecondaryUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.SecondaryUseResultS2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;

/** Routes supported whole right-clicks and consumes their authoritative settlements. */
public final class ClientSecondaryUseController {
	private static final long ERROR_LOG_INTERVAL_NANOS = 10_000_000_000L;

	private final ClientRuntimeState runtime;
	private final ClientServerAccuracyState serverAccuracy;
	private final ClientSecondaryUseState actions;
	private final ClientActionFeedbackController feedback;
	private final ClientActionDispatcher dispatcher;
	private long nextErrorLogNanos;

	ClientSecondaryUseController(
			ClientRuntimeState runtime,
			ClientServerAccuracyState serverAccuracy,
			ClientSecondaryUseState actions,
			ClientActionFeedbackController feedback,
			ClientActionDispatcher dispatcher
	) {
		this.runtime = runtime;
		this.serverAccuracy = serverAccuracy;
		this.actions = actions;
		this.feedback = feedback;
		this.dispatcher = dispatcher;
	}

	/**
	 * @return true when the vanilla hand loop must be cancelled, including a
	 * fail-closed supported click that could not be sent safely.
	 */
	boolean route() {
		Minecraft client = Minecraft.getInstance();
		ClientRuntimeState.Snapshot active = runtime.snapshot();
		if (client.player == null
				|| client.level == null
				|| client.gameMode == null
				|| !active.fullCapability(ActionCapability.SECONDARY_USE)
				|| !active.fullCapability(ActionCapability.ACTION_AUTHORITY_SYNC)
				|| !SecondaryUsePolicy.shouldTakeOver(client.player)) {
			return false;
		}
		if (!active.authorityReady()
				|| !ClientPlayNetworking.canSend(SecondaryUseAttemptC2S.TYPE)) {
			return true;
		}

		PendingClick click = new PendingClick(
				client.player.getYRot(),
				client.player.getXRot()
		);
		dispatcher.enqueue(() -> flushOne(Minecraft.getInstance(), click));
		return true;
	}

	private void flushOne(Minecraft client, PendingClick click) {
		AimToken token = null;
		SecondaryUseAttemptC2S request = null;
		boolean sentAndCommitted = false;
		try {
			ClientRuntimeState.Snapshot active = runtime.snapshot();
			if (client.player == null
					|| client.level == null
					|| client.gameMode == null
					|| !active.fullCapability(ActionCapability.SECONDARY_USE)
					|| !active.fullCapability(ActionCapability.ACTION_AUTHORITY_SYNC)
					|| !SecondaryUsePolicy.shouldTakeOver(client.player)) {
				return;
			}
			if (!active.authorityReady()
					|| !ClientPlayNetworking.canSend(SecondaryUseAttemptC2S.TYPE)) {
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
					ActionKind.SECONDARY_USE,
					snapshot.moveSeq()
			).orElse(null);
			if (token == null) {
				return;
			}
			request = new SecondaryUseAttemptC2S(
					token.sessionSeed(),
					token.actionId(),
					token.moveSeq(),
					token.configRevision(),
					token.authorityEpoch(),
					click.yaw(),
					click.pitch()
			);
			((MultiPlayerGameModeInvoker) client.gameMode).mygo$ensureHasSentCarriedItem();
			actions.remember(request);
			ClientPlayNetworking.send(request);
			runtime.commitReservedAction(token);
			sentAndCommitted = true;
			if (client.getDebugOverlay().showDebugScreen()) {
				ClientSecondaryUseLog.logSent(request, snapshot);
			}
		} catch (RuntimeException failure) {
			if (!sentAndCommitted && request != null) {
				actions.forget(request);
			}
			if (!sentAndCommitted && token != null) {
				runtime.cancelReservedAction(token);
			}
			logFailure("flush", failure);
		}
	}

	public void receive(SecondaryUseResultS2C result) {
		try {
			if (!actions.accept(result, runtime.snapshot())) {
				return;
			}
			Minecraft client = Minecraft.getInstance();
			if (client.getDebugOverlay().showDebugScreen()) {
				ClientSecondaryUseLog.logResult(result);
			}
			if (result.outcome() == ActionSettlementOutcome.AIM_ACCEPTED
					&& result.clientSwing()
					&& client.player != null) {
				client.player.swing(toMinecraftHand(result.hand()), false);
			}

			MarkerKind markerKind = markerKind(result.outcome());
			if (markerKind != null) {
				feedback.acceptAuthoritative(
						result.authorityEpoch(),
						result.actionId(),
						markerKind,
						result.offsetX(),
						result.offsetY()
				);
			}
		} catch (RuntimeException failure) {
			logFailure("settlement", failure);
		}
	}

	public void clearForAuthorityBoundary(long authorityEpoch) {
		// MyGoClientProtocol clears the shared dispatcher once for every action
		// kind before it clears each controller's result-owned state.
		actions.clearForAuthorityBoundary();
		feedback.clearForAuthorityBoundary(authorityEpoch);
	}

	public void resetForSession() {
		// The shared dispatcher is session-owned and is reset by the protocol.
		actions.resetForSession();
		feedback.resetForSession();
	}

	private static MarkerKind markerKind(ActionSettlementOutcome outcome) {
		return switch (outcome) {
			case AIM_ACCEPTED -> MarkerKind.ACCEPTED;
			case REJECTED_MISS, REJECTED_REGION, REJECTED_ACTION -> MarkerKind.REJECTED;
			case BYPASS, REJECTED_AUTHORITY, REJECTED_SNAPSHOT,
					REJECTED_SEQUENCE, INTERNAL_ERROR,
					REJECTED_PREDECESSOR_BUSY, REJECTED_PREDECESSOR_RETRY,
					REJECTED_PREDECESSOR_MISMATCH -> null;
		};
	}

	private static InteractionHand toMinecraftHand(ActionExecutionHand hand) {
		return switch (hand) {
			case MAIN_HAND -> InteractionHand.MAIN_HAND;
			case OFF_HAND -> InteractionHand.OFF_HAND;
			case NONE -> throw new IllegalArgumentException("accepted swing requires a hand");
		};
	}

	private void logFailure(String stage, RuntimeException failure) {
		long now = System.nanoTime();
		if (now < nextErrorLogNanos) {
			return;
		}
		nextErrorLogNanos = now + ERROR_LOG_INTERVAL_NANOS;
		MyGo.LOGGER.warn("MyGO secondary-use {} failed closed", stage, failure);
	}

	private record PendingClick(float yaw, float pitch) {
	}
}
