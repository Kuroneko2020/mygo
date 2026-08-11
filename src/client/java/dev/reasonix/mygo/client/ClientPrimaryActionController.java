package dev.reasonix.mygo.client;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.accuracy.SpreadSample;
import dev.reasonix.mygo.aim.AimPoint3;
import dev.reasonix.mygo.aim.AimRay;
import dev.reasonix.mygo.aim.AimViewBasis;
import dev.reasonix.mygo.aim.HiddenAimResolver;
import dev.reasonix.mygo.aim.MinecraftHiddenRaycaster;
import dev.reasonix.mygo.aim.MinecraftRaycastResult;
import dev.reasonix.mygo.aim.ResolvedAimOffset;
import dev.reasonix.mygo.client.feedback.ClientActionFeedbackController;
import dev.reasonix.mygo.client.feedback.MarkerKind;
import dev.reasonix.mygo.client.mixin.MultiPlayerGameModeAccessor;
import dev.reasonix.mygo.client.mixin.MultiPlayerGameModeInvoker;
import dev.reasonix.mygo.client.protocol.ClientActionDispatcher;
import dev.reasonix.mygo.client.protocol.ClientPrimaryActionLog;
import dev.reasonix.mygo.client.protocol.ClientPrimaryActionState;
import dev.reasonix.mygo.client.protocol.ClientPrimaryMiningPipelineState;
import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.client.protocol.ClientServerAccuracyState;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ActionExecutionBranch;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.ActionSettlementOutcome;
import dev.reasonix.mygo.protocol.AimProbeFace;
import dev.reasonix.mygo.protocol.AimProbeHitKind;
import dev.reasonix.mygo.protocol.AimProbeRegionStatus;
import dev.reasonix.mygo.protocol.AimToken;
import dev.reasonix.mygo.protocol.PrimaryActionPhase;
import dev.reasonix.mygo.protocol.PrimaryActionPolicy;
import dev.reasonix.mygo.protocol.PrimaryMiningEndReason;
import dev.reasonix.mygo.protocol.PrimaryMiningLease;
import dev.reasonix.mygo.protocol.PrimaryMiningPhase;
import dev.reasonix.mygo.protocol.payload.PrimaryActionAttemptC2S;
import dev.reasonix.mygo.protocol.payload.PrimaryActionResultS2C;
import dev.reasonix.mygo.protocol.payload.PrimaryMiningEndedS2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/** Routes the atomic ordinary attack/mining bundle and owns local mining prediction. */
public final class ClientPrimaryActionController {
	private static final long ERROR_LOG_INTERVAL_NANOS = 10_000_000_000L;
	private static final int VANILLA_MISS_TICKS = 10;

	private final ClientRuntimeState runtime;
	private final ClientServerAccuracyState serverAccuracy;
	private final ClientPrimaryActionState actions;
	private final ClientActionFeedbackController feedback;
	private final ClientActionDispatcher dispatcher;
	private final ClientPrimaryMiningPipelineState miningPipeline =
			new ClientPrimaryMiningPipelineState();

	private QueuedAttempt queuedAttempt;
	private InFlightAttempt inFlightAttempt;
	private ActiveMiningRuntime activeMining;
	private PrimaryMiningLease cooldownTarget;
	private int retryDelayTicks;
	private long nextErrorLogNanos;

	ClientPrimaryActionController(
			ClientRuntimeState runtime,
			ClientServerAccuracyState serverAccuracy,
			ClientPrimaryActionState actions,
			ClientActionFeedbackController feedback,
			ClientActionDispatcher dispatcher
	) {
		this.runtime = runtime;
		this.serverAccuracy = serverAccuracy;
		this.actions = actions;
		this.feedback = feedback;
		this.dispatcher = dispatcher;
	}

	/** Opens only next-tick pipeline gates; called once at START_CLIENT_TICK. */
	void advancePipelineTick() {
		miningPipeline.advanceClientTick();
	}

	/** Called after vanilla's common attack eligibility, before special-weapon BYPASS. */
	boolean routeInitialClick() {
		Minecraft client = Minecraft.getInstance();
		if (!routeEligible(client)) {
			try {
				if (queuedAttempt != null) {
					if (queuedAttempt.pipelined()) {
						miningPipeline.suppressUnreservedSuccessor(
								queuedAttempt.predecessor
						);
					}
					if (!primaryPolicySupported(client)) {
						queuedAttempt = null;
						return false;
					}
					queuedAttempt.released = true;
					return true;
				}
				if (inFlightAttempt != null) {
					inFlightAttempt.released = true;
					if (inFlightAttempt.pipelined()) {
						miningPipeline.cancelSuccessor(
								pipelineIdentity(inFlightAttempt.request)
						);
						abortInFlightPrediction(client, inFlightAttempt);
					}
					return primaryPolicySupported(client);
				}
				if (activeMining != null
						|| actions.miningPhase() != PrimaryMiningPhase.NONE
						|| ownsPipelineLifecycle()) {
					abortOwnedMining(client);
				}
			} catch (RuntimeException failure) {
				logFailure("initial-bypass-cleanup", failure);
				return true;
			}
			return false;
		}
		try {
			if (activeMining != null
					|| actions.miningPhase() != PrimaryMiningPhase.NONE
					|| ownsPipelineLifecycle()) {
				abortOwnedMining(client);
			}
			if (queuedAttempt == null && inFlightAttempt == null) {
				queueAttempt(client, PrimaryActionPhase.INITIAL_CLICK);
			}
			if (client.player != null) {
				client.player.swing(InteractionHand.MAIN_HAND);
			}
			if (client.gameMode != null && client.gameMode.hasMissTime()) {
				client.missTime = VANILLA_MISS_TICKS;
			}
		} catch (RuntimeException failure) {
			logFailure("initial-route", failure);
		}
		return true;
	}

	/**
	 * Owns vanilla continuation whenever the complete primary bundle is active
	 * or an already-routed lease still needs cleanup.
	 */
	boolean routeContinuation(boolean vanillaDown) {
		Minecraft client = Minecraft.getInstance();
		boolean ownsLifecycle = ownsLifecycle();
		if (!ownsLifecycle && !routeEligible(client)) {
			return false;
		}
		try {
			boolean held = physicalAttackHeld(client);
			if (queuedAttempt != null) {
				if (!held) {
					queuedAttempt.released = true;
					if (queuedAttempt.pipelined()) {
						miningPipeline.suppressUnreservedSuccessor(
								queuedAttempt.predecessor
						);
					}
				}
				return true;
			}
			if (inFlightAttempt != null) {
				if (inFlightAttempt.pipelined()) {
					continueInFlightPipeline(client, inFlightAttempt, held);
					return true;
				}
				if (!held) {
					inFlightAttempt.released = true;
				}
				return true;
			}

			if (activeMining != null) {
				continueOwnedMining(client, held);
				return true;
			}
			if (actions.miningPhase() != PrimaryMiningPhase.NONE) {
				return true;
			}
			PrimaryMiningLease predecessor = miningPipeline.predecessor().orElse(null);
			if (predecessor != null) {
				if (!vanillaDown || !held) {
					miningPipeline.suppressUnreservedSuccessor(predecessor);
					return true;
				}
				if (miningPipeline.dispatchReady()
						&& heldAttemptGate(client)
						&& routeEligible(client)) {
					boolean queued = queuePipelineAttempt(client, predecessor);
					if (queued && client.player != null) {
						client.player.swing(InteractionHand.MAIN_HAND);
					}
				}
				return true;
			}

			if (!vanillaDown || !held) {
				return false;
			}
			if (drainRetryDelay(client)) {
				return true;
			}
			if (client.gameMode != null && client.gameMode.isDestroying()) {
				client.gameMode.stopDestroyBlock();
			}
			if (heldAttemptGate(client) && routeEligible(client)) {
				boolean queued = queueAttempt(
						client,
						PrimaryActionPhase.HELD_MINING_ATTEMPT
				);
				if (client.player != null) {
					if (queued) {
						client.player.swing(InteractionHand.MAIN_HAND);
					}
				}
				return true;
			}
		} catch (RuntimeException failure) {
			logFailure("continuation", failure);
			abortOwnedMining(client);
		}
		return false;
	}

	private boolean queueAttempt(Minecraft client, PrimaryActionPhase phase) {
		if (queuedAttempt != null || inFlightAttempt != null) {
			return false;
		}
		ClientRuntimeState.Snapshot active = runtime.snapshot();
		if (!active.authorityReady()
				|| !ClientPlayNetworking.canSend(PrimaryActionAttemptC2S.TYPE)) {
			return false;
		}
		long clientTick = client.level == null ? 0L : client.level.getGameTime();
		QueuedAttempt candidate = new QueuedAttempt(
				phase,
				client.player.getYRot(),
				client.player.getXRot(),
				clientTick,
				client.player.getInventory().getSelectedSlot(),
				client.player.getMainHandItem().copy()
		);
		if (dispatcher.enqueue(() -> flushOne(candidate))) {
			queuedAttempt = candidate;
			return true;
		}
		return false;
	}

	private boolean queuePipelineAttempt(
			Minecraft client,
			PrimaryMiningLease predecessor
	) {
		if (queuedAttempt != null
				|| inFlightAttempt != null
				|| !miningPipeline.dispatchReady()
				|| !miningPipeline.predecessor()
						.filter(predecessor::equals)
						.isPresent()) {
			return false;
		}
		ClientRuntimeState.Snapshot active = runtime.snapshot();
		if (!active.authorityReady()
				|| !active.fullCapability(ActionCapability.MINING_PIPELINE)
				|| !ClientPlayNetworking.canSend(PrimaryActionAttemptC2S.TYPE)) {
			return false;
		}
		long clientTick = client.level == null ? 0L : client.level.getGameTime();
		QueuedAttempt candidate = new QueuedAttempt(
				PrimaryActionPhase.HELD_MINING_ATTEMPT,
				client.player.getYRot(),
				client.player.getXRot(),
				clientTick,
				client.player.getInventory().getSelectedSlot(),
				client.player.getMainHandItem().copy(),
				predecessor
		);
		if (dispatcher.enqueue(() -> flushPipeline(candidate))) {
			queuedAttempt = candidate;
			return true;
		}
		return false;
	}

	private void flushOne(QueuedAttempt input) {
		if (queuedAttempt != input) {
			return;
		}
		queuedAttempt = null;
		Minecraft client = Minecraft.getInstance();
		AimToken token = null;
		PrimaryActionAttemptC2S request = null;
		boolean sentAndCommitted = false;
		try {
			if (!routeEligible(client)
					|| !sameAttemptTool(client, input.selectedSlot, input.tool)
					|| inFlightAttempt != null
					|| actions.miningPhase() != PrimaryMiningPhase.NONE) {
				return;
			}
			ClientRuntimeState.Snapshot active = runtime.snapshot();
			if (!active.authorityReady()
					|| !ClientPlayNetworking.canSend(PrimaryActionAttemptC2S.TYPE)) {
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
					ActionKind.PRIMARY_ACTION,
					snapshot.moveSeq()
			).orElse(null);
			if (token == null) {
				return;
			}
			request = new PrimaryActionAttemptC2S(
					token.sessionSeed(),
					token.actionId(),
					token.moveSeq(),
					token.configRevision(),
					token.authorityEpoch(),
					input.phase,
					input.yaw,
					input.pitch
			);
			((MultiPlayerGameModeInvoker) client.gameMode).mygo$ensureHasSentCarriedItem();
			actions.remember(request);
			ClientPlayNetworking.send(request);
			runtime.commitReservedAction(token);
			sentAndCommitted = true;
			inFlightAttempt = new InFlightAttempt(
					request,
					input.clientTick,
					input.released,
					input.selectedSlot,
					input.tool.copy()
			);
			if (client.getDebugOverlay().showDebugScreen()) {
				ClientPrimaryActionLog.logSent(request, snapshot);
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

	private void flushPipeline(QueuedAttempt input) {
		if (queuedAttempt != input || !input.pipelined()) {
			return;
		}
		queuedAttempt = null;
		if (input.released) {
			miningPipeline.suppressUnreservedSuccessor(input.predecessor);
			return;
		}

		Minecraft client = Minecraft.getInstance();
		if (!routeEligible(client)
				|| !sameAttemptTool(client, input.selectedSlot, input.tool)
				|| !physicalAttackHeld(client)) {
			miningPipeline.suppressUnreservedSuccessor(input.predecessor);
			return;
		}
		PipelineDispatchPort port = new PipelineDispatchPort(client, input);
		PrimaryPipelineDispatchCoordinator.Result<
				AimToken,
				PrimaryActionAttemptC2S,
				PipelinePrediction
		> dispatched = PrimaryPipelineDispatchCoordinator.dispatch(port);
		if (dispatched.status() == PrimaryPipelineDispatchCoordinator.Status.NOT_SENT) {
			if (dispatched.token() != null
					&& dispatched.request() != null
					&& dispatched.failure() == null) {
				// The hidden ray was not an accepted BLOCK. Wait for old END,
				// then fall back to the ordinary non-predecessor path.
				miningPipeline.suppressUnreservedSuccessor(input.predecessor);
			}
			if (dispatched.failure() != null) {
				logFailure("pipeline-flush", dispatched.failure());
			}
			return;
		}

		PrimaryActionAttemptC2S request = dispatched.request();
		if (request == null) {
			return;
		}
		PipelinePrediction prediction = dispatched.prediction();
		inFlightAttempt = new InFlightAttempt(
				request,
				input.clientTick,
				input.released,
				input.selectedSlot,
				input.tool.copy(),
				input.predecessor,
				prediction
		);

		ClientPrimaryMiningPipelineState.ActionIdentity identity =
				pipelineIdentity(request);
		if (dispatched.status() == PrimaryPipelineDispatchCoordinator.Status.STARTED) {
			if (!miningPipeline.markSpeculativeStarted(identity)) {
				inFlightAttempt.released = true;
				inFlightAttempt.terminalOnly = true;
				miningPipeline.cancelSuccessor(identity);
				abortInFlightPrediction(client, inFlightAttempt);
				logFailure(
						"pipeline-start-state",
						new IllegalStateException(
								"started prediction was not the sent successor"
						)
				);
				return;
			}
			markSpeculativeCompletionIfFinished(client, inFlightAttempt);
		} else if (dispatched.status()
				== PrimaryPipelineDispatchCoordinator.Status.START_REJECTED
				|| dispatched.status()
				== PrimaryPipelineDispatchCoordinator.Status.SENT_UNSYNCED) {
			boolean unsynced = dispatched.status()
					== PrimaryPipelineDispatchCoordinator.Status.SENT_UNSYNCED;
			inFlightAttempt.released = true;
			inFlightAttempt.authorityUnsynced = unsynced;
			// Neither branch may continue the predicted target. START_REJECTED
			// already aborted it; SENT_UNSYNCED never issued raw START.
			inFlightAttempt.predictionAborted = true;
			miningPipeline.cancelSuccessor(identity);
		}
		if (client.getDebugOverlay().showDebugScreen() && port.snapshot != null) {
			ClientPrimaryActionLog.logSent(request, port.snapshot);
		}
		if (dispatched.failure() != null) {
			logFailure("pipeline-dispatch", dispatched.failure());
		}
	}

	private final class PipelineDispatchPort implements
			PrimaryPipelineDispatchCoordinator.Port<
					AimToken,
					PrimaryActionAttemptC2S,
					PipelinePrediction
			> {
		private final Minecraft client;
		private final QueuedAttempt input;
		private ClientRuntimeState.Snapshot active;
		private AccuracySnapshot snapshot;
		private PipelinePrediction prediction;

		private PipelineDispatchPort(Minecraft client, QueuedAttempt input) {
			this.client = client;
			this.input = input;
		}

		@Override
		public Optional<AimToken> reserve() {
			if (input.released
					|| !routeEligible(client)
					|| !sameAttemptTool(client, input.selectedSlot, input.tool)
					|| inFlightAttempt != null
					|| !miningPipeline.dispatchReady()
					|| !miningPipeline.predecessor()
							.filter(input.predecessor::equals)
							.isPresent()) {
				return Optional.empty();
			}
			active = runtime.snapshot();
			if (!active.authorityReady()
					|| !active.fullCapability(ActionCapability.MINING_PIPELINE)
					|| !ClientPlayNetworking.canSend(PrimaryActionAttemptC2S.TYPE)) {
				return Optional.empty();
			}
			snapshot = serverAccuracy.latest()
					.filter(value -> value.configRevision() == active.configRevision())
					.filter(value -> value.authorityEpoch() == active.authorityEpoch())
					.orElse(null);
			if (snapshot == null) {
				return Optional.empty();
			}
			return runtime.reserveAction(ActionKind.PRIMARY_ACTION, snapshot.moveSeq());
		}

		@Override
		public PrimaryActionAttemptC2S build(AimToken token) {
			return new PrimaryActionAttemptC2S(
					token.sessionSeed(),
					token.actionId(),
					input.predecessor.token().actionId(),
					token.moveSeq(),
					token.configRevision(),
					token.authorityEpoch(),
					PrimaryActionPhase.HELD_MINING_ATTEMPT,
					input.yaw,
					input.pitch
			);
		}

		@Override
		public Optional<PipelinePrediction> predict(
				AimToken token,
				PrimaryActionAttemptC2S request
		) {
			prediction = predictPipelineBlock(client, active, snapshot, token, request)
					.orElse(null);
			return Optional.ofNullable(prediction);
		}

		@Override
		public void synchronizeCarriedItem() {
			((MultiPlayerGameModeInvoker) client.gameMode).mygo$ensureHasSentCarriedItem();
		}

		@Override
		public void remember(PrimaryActionAttemptC2S request) {
			actions.remember(request);
			ClientPrimaryMiningPipelineState.ReserveResult reserved;
			try {
				reserved = miningPipeline.reserveSuccessor(
						pipelineIdentity(request),
						prediction.target()
				);
			} catch (RuntimeException failure) {
				actions.forget(request);
				throw failure;
			}
			if (reserved != ClientPrimaryMiningPipelineState.ReserveResult.RESERVED) {
				actions.forget(request);
				throw new IllegalStateException(
						"pipeline successor reservation was rejected: " + reserved
				);
			}
		}

		@Override
		public void send(PrimaryActionAttemptC2S request) {
			ClientPlayNetworking.send(request);
		}

		@Override
		public void markSent(PrimaryActionAttemptC2S request) {
			if (miningPipeline.markSent(pipelineIdentity(request))
					!= ClientPrimaryMiningPipelineState.SendResult.SENT) {
				throw new IllegalStateException(
						"sent pipeline identity was not the queued successor"
				);
			}
		}

		@Override
		public void commit(AimToken token) {
			runtime.commitReservedAction(token);
		}

		@Override
		public boolean start(PipelinePrediction predicted) {
			return client.gameMode.startDestroyBlock(
					predicted.position(),
					predicted.face()
			);
		}

		@Override
		public void abort(PipelinePrediction predicted) {
			abortPredictedMining(client, predicted);
		}

		@Override
		public void forget(PrimaryActionAttemptC2S request) {
			actions.forget(request);
			miningPipeline.forgetUnsentSuccessor(pipelineIdentity(request));
		}

		@Override
		public void cancelReservation(AimToken token) {
			runtime.cancelReservedAction(token);
		}

		@Override
		public void markUnsynced(PrimaryActionAttemptC2S request) {
			if (!runtime.invalidateCurrentActionAuthority(
					request.configRevision(),
					request.authorityEpoch()
			)) {
				throw new IllegalStateException(
						"could not invalidate the sent pipeline authority"
				);
			}
			miningPipeline.cancelSuccessor(pipelineIdentity(request));
		}
	}

	public void receive(PrimaryActionResultS2C result) {
		Minecraft client = Minecraft.getInstance();
		try {
			InFlightAttempt inFlight = inFlightAttempt;
			if (inFlight == null
					|| !result.matches(inFlight.request)) {
				return;
			}
			if (inFlight.pipelined()) {
				receivePipelineResult(client, inFlight, result);
				return;
			}
			if (!actions.accept(result, runtime.snapshot())) {
				return;
			}
			inFlightAttempt = null;
			if (client.getDebugOverlay().showDebugScreen()) {
				ClientPrimaryActionLog.logResult(result);
			}

			if (result.outcome() == ActionSettlementOutcome.AIM_ACCEPTED
					&& result.branch() == ActionExecutionBranch.BLOCK) {
				if (!sameAttemptTool(
						client,
						inFlight.selectedSlot,
						inFlight.tool
				)) {
					PrimaryMiningLease lease = actions.pendingMining().orElse(null);
					if (lease != null) {
						sendRawAbort(client, lease);
						actions.clearPending(lease);
					}
					return;
				}
				client.missTime = 0;
				showFeedback(result);
				startPermittedMining(client, inFlight);
				return;
			}
			boolean sameTool = sameAttemptTool(
					client,
					inFlight.selectedSlot,
					inFlight.tool
			);
			showFeedback(result);
			if (inFlight.request.phase() == PrimaryActionPhase.INITIAL_CLICK
					&& client.player != null
					&& sameTool) {
				client.player.resetAttackStrengthTicker();
			}
			if (result.outcome() == ActionSettlementOutcome.AIM_ACCEPTED) {
				if (sameTool) {
					client.missTime = 0;
				}
				return;
			}
			if (sameTool) {
				applyRemainingMissDelay(client, inFlight.clientTick);
			}
		} catch (RuntimeException failure) {
			logFailure("settlement", failure);
			abortOwnedMining(client);
		}
	}

	private void receivePipelineResult(
			Minecraft client,
			InFlightAttempt inFlight,
			PrimaryActionResultS2C result
	) {
		ClientPrimaryMiningPipelineState.ActionIdentity identity =
				pipelineIdentity(inFlight.request);
		if (inFlight.authorityUnsynced || inFlight.terminalOnly) {
			if (!actions.consumeUnsyncedTerminal(result, inFlight.request)) {
				return;
			}
			miningPipeline.acceptRejectedResult(identity);
			inFlightAttempt = null;
			logPipelineResult(client, result);
			return;
		}
		if (inFlight.released
				|| !physicalAttackHeld(client)
				|| !sameAttemptTool(client, inFlight.selectedSlot, inFlight.tool)
				|| (inFlight.prediction != null
						&& !miningPipeline.speculativeCompleted()
						&& !stillTargetsLockedBlock(client, inFlight.prediction.localLease()))) {
			inFlight.released = true;
			miningPipeline.cancelSuccessor(identity);
			abortInFlightPrediction(client, inFlight);
		}

		if (result.outcome() == ActionSettlementOutcome.AIM_ACCEPTED
				&& result.branch() == ActionExecutionBranch.BLOCK) {
			PrimaryMiningLease accepted = PrimaryMiningLease.from(inFlight.request, result);
			PipelinePrediction prediction = inFlight.prediction;
			ClientPrimaryMiningPipelineState.ResultDisposition disposition =
					miningPipeline.acceptBlockResult(identity, accepted);
			switch (disposition) {
				case IGNORED, BUSY_WAIT, TERMINAL_REJECTED -> {
					return;
				}
				case CANCELED_CONSUMED, FAIL_CLOSED -> {
					if (!actions.consumeWithoutPermit(result, runtime.snapshot())) {
						return;
					}
					inFlightAttempt = null;
					abortInFlightPrediction(client, inFlight);
					logPipelineResult(client, result);
					return;
				}
				case PREDICTION_MISMATCH -> {
					if (!actions.accept(result, runtime.snapshot())) {
						return;
					}
					inFlightAttempt = null;
					logPipelineResult(client, result);
					client.missTime = 0;
					showFeedback(result);
					boolean sameBlock = prediction != null
							&& prediction.target().sameBlock(accepted);
					abortInFlightPrediction(client, inFlight);
					if (sameBlock) {
						PrimaryMiningLease pending = actions.pendingMining().orElse(null);
						if (pending != null) {
							actions.clearPending(pending);
						}
						return;
					}
					startPermittedMining(client, inFlight);
					return;
				}
				case ACCEPTED_WITHOUT_SPECULATION -> {
					if (!actions.accept(result, runtime.snapshot())) {
						return;
					}
					inFlightAttempt = null;
					logPipelineResult(client, result);
					client.missTime = 0;
					showFeedback(result);
					startPermittedMining(client, inFlight);
					return;
				}
				case MATCHED_SPECULATION, MATCHED_COMPLETED_SPECULATION -> {
					if (!actions.accept(result, runtime.snapshot())) {
						return;
					}
					PrimaryMiningLease pending = actions.pendingMining().orElse(null);
					if (pending == null || !pending.equals(accepted)
							|| !actions.activatePending(pending)) {
						if (pending != null) {
							actions.clearPending(pending);
						}
						abortInFlightPrediction(client, inFlight);
						return;
					}
					inFlightAttempt = null;
					activeMining = new ActiveMiningRuntime(
							pending,
							inFlight.selectedSlot,
							inFlight.tool.copy()
					);
					if (disposition == ClientPrimaryMiningPipelineState.ResultDisposition
							.MATCHED_COMPLETED_SPECULATION
							|| client.gameMode == null
							|| !client.gameMode.isDestroying()) {
						activeMining.waitingForEnd = true;
					}
					logPipelineResult(client, result);
					client.missTime = 0;
					showFeedback(result);
					return;
				}
			}
		}

		ClientPrimaryMiningPipelineState.ResultDisposition disposition =
				result.outcome() == ActionSettlementOutcome.REJECTED_PREDECESSOR_BUSY
						? miningPipeline.acceptBusyResult(identity)
						: miningPipeline.acceptRejectedResult(identity);
		if (disposition == ClientPrimaryMiningPipelineState.ResultDisposition.IGNORED) {
			return;
		}
		if (!actions.accept(result, runtime.snapshot())
				&& !actions.consumeWithoutPermit(result, runtime.snapshot())) {
			return;
		}
		inFlightAttempt = null;
		abortInFlightPrediction(client, inFlight);
		logPipelineResult(client, result);

		if (disposition == ClientPrimaryMiningPipelineState.ResultDisposition.BUSY_WAIT
				|| disposition
				== ClientPrimaryMiningPipelineState.ResultDisposition.CANCELED_CONSUMED
				|| result.outcome()
				== ActionSettlementOutcome.REJECTED_PREDECESSOR_BUSY
				|| result.outcome() == ActionSettlementOutcome.REJECTED_PREDECESSOR_RETRY
				|| result.outcome()
				== ActionSettlementOutcome.REJECTED_PREDECESSOR_MISMATCH) {
			return;
		}
		showFeedback(result);
		if (sameAttemptTool(client, inFlight.selectedSlot, inFlight.tool)) {
			applyRemainingMissDelay(client, inFlight.clientTick);
		}
	}

	private static void logPipelineResult(
			Minecraft client,
			PrimaryActionResultS2C result
	) {
		if (client.getDebugOverlay().showDebugScreen()) {
			ClientPrimaryActionLog.logResult(result);
		}
	}

	private void startPermittedMining(
			Minecraft client,
			InFlightAttempt inFlight
	) {
		PrimaryMiningLease lease = actions.pendingMining().orElse(null);
		if (lease == null || client.player == null || client.gameMode == null) {
			return;
		}
		BlockPos position = blockPos(lease);
		Direction face = direction(lease.initialFace());
		int selectedSlot = client.player.getInventory().getSelectedSlot();
		ItemStack tool = client.player.getMainHandItem().copy();
		boolean started = client.gameMode.startDestroyBlock(position, face);
		if (!started || !actions.activatePending(lease)) {
			if (started && client.gameMode.isDestroying()) {
				client.gameMode.stopDestroyBlock();
			} else {
				sendRawAbort(client, lease);
			}
			actions.clearPending(lease);
			actions.clearActive(lease);
			applyRemainingMissDelay(client, inFlight.clientTick);
			return;
		}

		activeMining = new ActiveMiningRuntime(lease, selectedSlot, tool);
		if (!client.gameMode.isDestroying()) {
			activeMining.waitingForEnd = true;
			if (!armSuccessfulSurvivalCompletion(client, lease)) {
				activeMining.retryDelayTicks = vanillaDestroyDelay(client);
			}
		}
		if (inFlight.released || !physicalAttackHeld(client)) {
			if (miningPipeline.predecessor().filter(lease::equals).isPresent()) {
				miningPipeline.suppressUnreservedSuccessor(lease);
			}
			if (client.gameMode.isDestroying()) {
				client.gameMode.stopDestroyBlock();
				actions.clearActive(lease);
				activeMining = null;
			} else if (!client.level.getBlockState(position).isAir()) {
				sendRawAbort(client, lease);
				actions.clearActive(lease);
				activeMining = null;
			}
		}
	}

	public void receive(PrimaryMiningEndedS2C ended) {
		Minecraft client = Minecraft.getInstance();
		try {
			PrimaryMiningLease lease = actions.activeMining()
					.or(() -> actions.pendingMining())
					.orElse(null);
			if (lease == null || !actions.acceptEnd(ended, runtime.snapshot())) {
				return;
			}
			boolean pipelinePredecessor = miningPipeline.predecessor()
					.filter(lease::equals)
					.isPresent();
			ClientPrimaryMiningPipelineState.EndResult pipelineEnd = pipelinePredecessor
					? miningPipeline.acceptEnd(
							new ClientPrimaryMiningPipelineState.MiningEnd(
									lease,
									ended.reason(),
									ended.retryDelayTicks()
							)
					)
					: ClientPrimaryMiningPipelineState.EndResult.IGNORED_END;
			if (client.getDebugOverlay().showDebugScreen()) {
				ClientPrimaryActionLog.logMiningEnded(ended);
			}
			stopExactDestroyTarget(client, blockPos(lease));
			if (activeMining != null && activeMining.lease.equals(lease)) {
				activeMining = null;
			}

			if (pipelinePredecessor) {
				if (pipelineEnd
						== ClientPrimaryMiningPipelineState.EndResult.PREDECESSOR_FAILED) {
					cancelPipelineSuccessorAfterFailedEnd(client, lease);
					cooldownTarget = lease;
					retryDelayTicks = Math.max(
							ended.retryDelayTicks(),
							vanillaDestroyDelay(client)
					);
				} else {
					cooldownTarget = null;
					retryDelayTicks = 0;
				}
				return;
			}
			cooldownTarget = lease;
			retryDelayTicks = Math.max(
					ended.retryDelayTicks(),
					vanillaDestroyDelay(client)
			);
		} catch (RuntimeException failure) {
			logFailure("mining-end", failure);
		}
	}

	private void cancelPipelineSuccessorAfterFailedEnd(
			Minecraft client,
			PrimaryMiningLease predecessor
	) {
		if (queuedAttempt != null
				&& queuedAttempt.pipelined()
				&& predecessor.equals(queuedAttempt.predecessor)) {
			queuedAttempt = null;
		}
		if (inFlightAttempt != null
				&& inFlightAttempt.pipelined()
				&& predecessor.equals(inFlightAttempt.predecessor)) {
			inFlightAttempt.released = true;
			miningPipeline.cancelSuccessor(
					pipelineIdentity(inFlightAttempt.request)
			);
			abortInFlightPrediction(client, inFlightAttempt);
		}
	}

	private void continueOwnedMining(Minecraft client, boolean held) {
		ActiveMiningRuntime owned = activeMining;
		if (owned == null || client.player == null || client.gameMode == null) {
			return;
		}
		if (owned.waitingForEnd) {
			if (!sameTool(client, owned)) {
				abortOwnedMining(client);
				return;
			}
			if (miningPipeline.predecessor().filter(owned.lease::equals).isPresent()) {
				if (!held) {
					miningPipeline.suppressUnreservedSuccessor(owned.lease);
					return;
				}
				if (miningPipeline.dispatchReady()
						&& heldAttemptGate(client)
						&& routeEligible(client)) {
					boolean queued = queuePipelineAttempt(client, owned.lease);
					if (queued) {
						client.player.swing(InteractionHand.MAIN_HAND);
					}
				}
				return;
			}
			drainVanillaDestroyDelay(client, owned.lease);
			return;
		}
		if (!held) {
			abortOwnedMining(client);
			return;
		}
		if (!sameTool(client, owned) || !stillTargetsLockedBlock(client, owned.lease)) {
			abortOwnedMining(client);
			if (heldAttemptGate(client) && routeEligible(client)) {
				queueAttempt(client, PrimaryActionPhase.HELD_MINING_ATTEMPT);
			}
			return;
		}

		BlockPos position = blockPos(owned.lease);
		Direction face = direction(owned.lease.initialFace());
		boolean continued = client.gameMode.continueDestroyBlock(position, face);
		if (continued) {
			client.level.addBreakingBlockEffect(position, face);
			client.player.swing(InteractionHand.MAIN_HAND);
		}
		if (!continued) {
			sendRawAbort(client, owned.lease);
			actions.clearActive(owned.lease);
			activeMining = null;
			if (heldAttemptGate(client) && routeEligible(client)) {
				queueAttempt(client, PrimaryActionPhase.HELD_MINING_ATTEMPT);
			}
		} else if (!client.gameMode.isDestroying()) {
			owned.waitingForEnd = true;
			if (!armSuccessfulSurvivalCompletion(client, owned.lease)) {
				owned.retryDelayTicks = vanillaDestroyDelay(client);
			}
		}
	}

	private void abortOwnedMining(Minecraft client) {
		PrimaryMiningLease pipelinePredecessor =
				miningPipeline.predecessor().orElse(null);
		boolean completedPredecessorStillAwaitingEnd = pipelinePredecessor != null
				&& activeMining != null
				&& activeMining.waitingForEnd
				&& pipelinePredecessor.equals(activeMining.lease);
		cancelPipelineLifecycle(client);
		if (completedPredecessorStillAwaitingEnd) {
			return;
		}
		PrimaryMiningLease lease = activeMining == null
				? actions.pendingMining().orElse(null)
				: activeMining.lease;
		if (lease == null) {
			return;
		}
		if (!stopExactDestroyTarget(client, blockPos(lease))) {
			sendRawAbort(client, lease);
		}
		actions.clearActive(lease);
		actions.clearPending(lease);
		activeMining = null;
	}

	private void cancelPipelineLifecycle(Minecraft client) {
		PrimaryMiningLease predecessor = miningPipeline.predecessor().orElse(null);
		if (predecessor == null) {
			return;
		}
		if (queuedAttempt != null && queuedAttempt.pipelined()) {
			queuedAttempt = null;
			miningPipeline.suppressUnreservedSuccessor(predecessor);
		}
		if (inFlightAttempt != null && inFlightAttempt.pipelined()) {
			inFlightAttempt.released = true;
			miningPipeline.cancelSuccessor(
					pipelineIdentity(inFlightAttempt.request)
			);
			abortInFlightPrediction(client, inFlightAttempt);
		} else {
			miningPipeline.suppressUnreservedSuccessor(predecessor);
		}
	}

	private boolean stillTargetsLockedBlock(
			Minecraft client,
			PrimaryMiningLease lease
	) {
		BlockPos position = blockPos(lease);
		if (client.level == null
				|| client.player == null
				|| client.level.getBlockState(position).isAir()) {
			return false;
		}
		ResolvedAimOffset offset = new ResolvedAimOffset(
				lease.token(),
				lease.sampledSlope(),
				new SpreadSample(lease.offsetX(), lease.offsetY())
		);
		AimViewBasis basis = AimViewBasis.fromMinecraftYawPitch(
				client.player.getYRot(),
				client.player.getXRot()
		);
		Vec3 eye = client.player.getEyePosition();
		AimRay ray = offset.rayFrom(
				new AimPoint3(eye.x, eye.y, eye.z),
				basis
		);
		ClientRuntimeState.Snapshot active = runtime.snapshot();
		MinecraftRaycastResult hit = MinecraftHiddenRaycaster.raycastDetailed(
				client.player,
				ray,
				client.player.blockInteractionRange(),
				client.player.entityInteractionRange(),
				lease.sampledSlope(),
				active.gameplayConfig().accuracy().maxMovementSlope(),
				active.gameplayConfig().blockTarget()
		);
		return hit instanceof MinecraftRaycastResult.BlockHit blockHit
				&& blockHit.fingerprint().kind() == AimProbeHitKind.BLOCK
				&& blockHit.fingerprint().regionStatus()
						!= AimProbeRegionStatus.OUTSIDE
				&& blockHit.rawHit().getBlockPos().equals(position);
	}

	private Optional<PipelinePrediction> predictPipelineBlock(
			Minecraft client,
			ClientRuntimeState.Snapshot active,
			AccuracySnapshot snapshot,
			AimToken token,
			PrimaryActionAttemptC2S request
	) {
		ResolvedAimOffset resolved = HiddenAimResolver.resolve(
				token,
				snapshot,
				active.gameplayConfig().leftClickRandomizationEnabled()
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
		MinecraftRaycastResult raycast = MinecraftHiddenRaycaster.raycastDetailed(
				client.player,
				ray,
				client.player.blockInteractionRange(),
				client.player.entityInteractionRange(),
				snapshot.computation().totalSlope(),
				active.gameplayConfig().accuracy().maxMovementSlope(),
				active.gameplayConfig().blockTarget()
		);
		if (!(raycast instanceof MinecraftRaycastResult.BlockHit blockHit)
				|| blockHit.fingerprint().kind() != AimProbeHitKind.BLOCK
				|| blockHit.fingerprint().regionStatus()
				!= AimProbeRegionStatus.ACCEPTED) {
			return Optional.empty();
		}
		BlockPos position = blockHit.rawHit().getBlockPos();
		if (client.level.getBlockState(position).isAir()) {
			return Optional.empty();
		}
		SpreadSample offset = resolved.relativeOffset();
		return Optional.of(new PipelinePrediction(new PrimaryMiningLease(
				token,
				position.getX(),
				position.getY(),
				position.getZ(),
				blockHit.fingerprint().face(),
				resolved.sampledSlope(),
				offset.offsetX(),
				offset.offsetY()
		)));
	}

	private void continueInFlightPipeline(
			Minecraft client,
			InFlightAttempt inFlight,
			boolean held
	) {
		PipelinePrediction prediction = inFlight.prediction;
		ClientPrimaryMiningPipelineState.ActionIdentity identity =
				pipelineIdentity(inFlight.request);
		if (inFlight.released
				|| !held
				|| !sameAttemptTool(client, inFlight.selectedSlot, inFlight.tool)
				|| (prediction != null
						&& !miningPipeline.speculativeCompleted()
						&& !stillTargetsLockedBlock(client, prediction.localLease()))) {
			inFlight.released = true;
			miningPipeline.cancelSuccessor(identity);
			if (prediction != null) {
				abortInFlightPrediction(client, inFlight);
			}
			return;
		}
		if (prediction == null || miningPipeline.speculativeCompleted()) {
			return;
		}

		boolean continued = client.gameMode.continueDestroyBlock(
				prediction.position(),
				prediction.face()
		);
		if (continued) {
			client.level.addBreakingBlockEffect(
					prediction.position(),
					prediction.face()
			);
			client.player.swing(InteractionHand.MAIN_HAND);
		}
		if (!continued) {
			inFlight.released = true;
			miningPipeline.cancelSuccessor(identity);
			abortInFlightPrediction(client, inFlight);
			return;
		}
		markSpeculativeCompletionIfFinished(client, inFlight);
	}

	private void markSpeculativeCompletionIfFinished(
			Minecraft client,
			InFlightAttempt inFlight
	) {
		PipelinePrediction prediction = inFlight.prediction;
		if (prediction == null
				|| client.player == null
				|| client.level == null
				|| client.gameMode == null
				|| client.player.getAbilities().instabuild
				|| client.gameMode.isDestroying()
				|| !client.level.getBlockState(prediction.position()).isAir()) {
			return;
		}
		if (miningPipeline.markSpeculativeCompleted(
				pipelineIdentity(inFlight.request)
		)) {
			clearVanillaDestroyDelay(client);
		}
	}

	private boolean armSuccessfulSurvivalCompletion(
			Minecraft client,
			PrimaryMiningLease lease
	) {
		if (client.player == null
				|| client.level == null
				|| client.gameMode == null
				|| client.player.getAbilities().instabuild
				|| !client.level.getBlockState(blockPos(lease)).isAir()) {
			return false;
		}
		ClientPrimaryMiningPipelineState.ArmResult armed =
				miningPipeline.armCompletion(
						lease,
						ClientPrimaryMiningPipelineState.CompletionCause.SURVIVAL_SUCCESS
				);
		if (armed != ClientPrimaryMiningPipelineState.ArmResult.ARMED) {
			return false;
		}
		clearVanillaDestroyDelay(client);
		return true;
	}

	private static ClientPrimaryMiningPipelineState.ActionIdentity pipelineIdentity(
			PrimaryActionAttemptC2S request
	) {
		return new ClientPrimaryMiningPipelineState.ActionIdentity(
				request.sessionSeed(),
				request.actionId(),
				request.moveSeq(),
				request.configRevision(),
				request.authorityEpoch()
		);
	}

	private static void clearVanillaDestroyDelay(Minecraft client) {
		if (client.gameMode != null) {
			((MultiPlayerGameModeAccessor) client.gameMode).mygo$setDestroyDelay(0);
		}
	}

	private static boolean stopExactDestroyTarget(Minecraft client, BlockPos expected) {
		if (client.gameMode == null || !client.gameMode.isDestroying()) {
			return false;
		}
		BlockPos current = ((MultiPlayerGameModeAccessor) client.gameMode)
				.mygo$getDestroyBlockPos();
		if (!expected.equals(current)) {
			return false;
		}
		client.gameMode.stopDestroyBlock();
		return true;
	}

	private static void abortPredictedMining(
			Minecraft client,
			PipelinePrediction prediction
	) {
		if (!stopExactDestroyTarget(client, prediction.position())) {
			sendRawAbort(client, prediction.position());
		}
	}

	private static void abortInFlightPrediction(
			Minecraft client,
			InFlightAttempt inFlight
	) {
		if (inFlight.prediction == null || inFlight.predictionAborted) {
			return;
		}
		inFlight.predictionAborted = true;
		abortPredictedMining(client, inFlight.prediction);
	}

	private boolean drainRetryDelay(Minecraft client) {
		if (retryDelayTicks <= 0 && vanillaDestroyDelay(client) <= 0) {
			cooldownTarget = null;
			return false;
		}
		if (cooldownTarget != null) {
			drainVanillaDestroyDelay(client, cooldownTarget);
		}
		if (retryDelayTicks > 0) {
			retryDelayTicks--;
		}
		return true;
	}

	private void drainVanillaDestroyDelay(
			Minecraft client,
			PrimaryMiningLease lease
	) {
		if (client.gameMode != null && vanillaDestroyDelay(client) > 0) {
			client.gameMode.continueDestroyBlock(
					blockPos(lease),
					direction(lease.initialFace())
			);
		}
	}

	private static int vanillaDestroyDelay(Minecraft client) {
		return client.gameMode == null
				? 0
				: ((MultiPlayerGameModeAccessor) client.gameMode).mygo$getDestroyDelay();
	}

	private static boolean sameTool(Minecraft client, ActiveMiningRuntime active) {
		return sameAttemptTool(client, active.selectedSlot, active.tool);
	}

	private static boolean sameAttemptTool(
			Minecraft client,
			int selectedSlot,
			ItemStack tool
	) {
		return client.player != null
				&& client.player.getInventory().getSelectedSlot() == selectedSlot
				&& ItemStack.isSameItemSameComponents(
						client.player.getMainHandItem(),
						tool
				);
	}

	private boolean routeEligible(Minecraft client) {
		ClientRuntimeState.Snapshot active = runtime.snapshot();
		return client.player != null
				&& client.level != null
				&& client.gameMode != null
				&& active.fullCapability(ActionCapability.PRIMARY_ATTACK)
				&& active.fullCapability(ActionCapability.MINING)
				&& active.fullCapability(ActionCapability.ACTION_AUTHORITY_SYNC)
				&& primaryPolicySupported(client);
	}

	private static boolean primaryPolicySupported(Minecraft client) {
		return client.player != null
				&& PrimaryActionPolicy.shouldTakeOver(client.player);
	}

	private boolean ownsLifecycle() {
		return queuedAttempt != null
				|| inFlightAttempt != null
				|| activeMining != null
				|| actions.miningPhase() != PrimaryMiningPhase.NONE
				|| ownsPipelineLifecycle();
	}

	private boolean ownsPipelineLifecycle() {
		return miningPipeline.predecessor().isPresent()
				|| (queuedAttempt != null && queuedAttempt.pipelined())
				|| (inFlightAttempt != null && inFlightAttempt.pipelined());
	}

	private static boolean physicalAttackHeld(Minecraft client) {
		return client.player != null
				&& client.gui.screen() == null
				&& client.mouseHandler.isMouseGrabbed()
				&& client.options.keyAttack.isDown();
	}

	private static boolean heldAttemptGate(Minecraft client) {
		if (client.level == null
				|| !(client.hitResult instanceof BlockHitResult blockHit)
				|| client.hitResult.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		return !client.level.getBlockState(blockHit.getBlockPos()).isAir();
	}

	private static BlockPos blockPos(PrimaryMiningLease lease) {
		return new BlockPos(lease.blockX(), lease.blockY(), lease.blockZ());
	}

	private static Direction direction(AimProbeFace face) {
		return switch (face) {
			case DOWN -> Direction.DOWN;
			case UP -> Direction.UP;
			case NORTH -> Direction.NORTH;
			case SOUTH -> Direction.SOUTH;
			case WEST -> Direction.WEST;
			case EAST -> Direction.EAST;
			case NONE -> throw new IllegalArgumentException("mining lease requires a face");
		};
	}

	private static void sendRawAbort(Minecraft client, PrimaryMiningLease lease) {
		sendRawAbort(client, blockPos(lease));
	}

	private static void sendRawAbort(Minecraft client, BlockPos position) {
		if (client.getConnection() != null) {
			client.getConnection().send(new ServerboundPlayerActionPacket(
					ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,
					position,
					Direction.DOWN
			));
		}
	}

	private void applyRemainingMissDelay(Minecraft client, long clientTick) {
		if (client.gameMode == null || !client.gameMode.hasMissTime()) {
			client.missTime = 0;
			return;
		}
		long now = client.level == null ? clientTick : client.level.getGameTime();
		long elapsed = Math.max(0L, now - clientTick);
		client.missTime = (int) Math.max(0L, VANILLA_MISS_TICKS - elapsed);
	}

	private void showFeedback(PrimaryActionResultS2C result) {
		MarkerKind kind = switch (result.outcome()) {
			case AIM_ACCEPTED -> MarkerKind.ACCEPTED;
			case REJECTED_MISS, REJECTED_REGION, REJECTED_ACTION -> MarkerKind.REJECTED;
			case BYPASS, REJECTED_AUTHORITY, REJECTED_SNAPSHOT,
					REJECTED_SEQUENCE, INTERNAL_ERROR,
					REJECTED_PREDECESSOR_BUSY, REJECTED_PREDECESSOR_RETRY,
					REJECTED_PREDECESSOR_MISMATCH -> null;
		};
		if (kind != null) {
			feedback.acceptAuthoritative(
					result.authorityEpoch(),
					result.actionId(),
					kind,
					result.offsetX(),
					result.offsetY()
			);
		}
	}

	public void clearForAuthorityBoundary(long authorityEpoch) {
		clearLocalMiningPrediction();
		queuedAttempt = null;
		inFlightAttempt = null;
		activeMining = null;
		cooldownTarget = null;
		retryDelayTicks = 0;
		miningPipeline.clearForAuthorityBoundary();
		actions.clearForAuthorityBoundary();
		feedback.clearForAuthorityBoundary(authorityEpoch);
	}

	public void resetForSession() {
		clearLocalMiningPrediction();
		queuedAttempt = null;
		inFlightAttempt = null;
		activeMining = null;
		cooldownTarget = null;
		retryDelayTicks = 0;
		miningPipeline.resetForSession();
		actions.resetForSession();
		feedback.resetForSession();
	}

	private void clearLocalMiningPrediction() {
		Minecraft client = Minecraft.getInstance();
		if (inFlightAttempt != null
				&& inFlightAttempt.pipelined()
				&& inFlightAttempt.prediction != null) {
			stopExactDestroyTarget(client, inFlightAttempt.prediction.position());
			return;
		}
		PrimaryMiningLease owned = activeMining == null
				? actions.pendingMining().orElse(null)
				: activeMining.lease;
		if (owned != null) {
			stopExactDestroyTarget(client, blockPos(owned));
		}
	}

	private void logFailure(String stage, RuntimeException failure) {
		long now = System.nanoTime();
		if (now < nextErrorLogNanos) {
			return;
		}
		nextErrorLogNanos = now + ERROR_LOG_INTERVAL_NANOS;
		MyGo.LOGGER.warn("MyGO primary-action {} failed closed", stage, failure);
	}

	private static final class QueuedAttempt {
		private final PrimaryActionPhase phase;
		private final float yaw;
		private final float pitch;
		private final long clientTick;
		private final int selectedSlot;
		private final ItemStack tool;
		private final PrimaryMiningLease predecessor;
		private boolean released;

		private QueuedAttempt(
				PrimaryActionPhase phase,
				float yaw,
				float pitch,
				long clientTick,
				int selectedSlot,
				ItemStack tool
		) {
			this(phase, yaw, pitch, clientTick, selectedSlot, tool, null);
		}

		private QueuedAttempt(
				PrimaryActionPhase phase,
				float yaw,
				float pitch,
				long clientTick,
				int selectedSlot,
				ItemStack tool,
				PrimaryMiningLease predecessor
		) {
			this.phase = phase;
			this.yaw = yaw;
			this.pitch = pitch;
			this.clientTick = clientTick;
			this.selectedSlot = selectedSlot;
			this.tool = tool;
			this.predecessor = predecessor;
		}

		private boolean pipelined() {
			return predecessor != null;
		}
	}

	private static final class InFlightAttempt {
		private final PrimaryActionAttemptC2S request;
		private final long clientTick;
		private final int selectedSlot;
		private final ItemStack tool;
		private final PrimaryMiningLease predecessor;
		private final PipelinePrediction prediction;
		private boolean released;
		private boolean predictionAborted;
		private boolean authorityUnsynced;
		private boolean terminalOnly;

		private InFlightAttempt(
				PrimaryActionAttemptC2S request,
				long clientTick,
				boolean released,
				int selectedSlot,
				ItemStack tool
		) {
			this(request, clientTick, released, selectedSlot, tool, null, null);
		}

		private InFlightAttempt(
				PrimaryActionAttemptC2S request,
				long clientTick,
				boolean released,
				int selectedSlot,
				ItemStack tool,
				PrimaryMiningLease predecessor,
				PipelinePrediction prediction
		) {
			this.request = request;
			this.clientTick = clientTick;
			this.released = released;
			this.selectedSlot = selectedSlot;
			this.tool = tool;
			this.predecessor = predecessor;
			this.prediction = prediction;
		}

		private boolean pipelined() {
			return predecessor != null;
		}
	}

	private record PipelinePrediction(PrimaryMiningLease localLease) {
		private PipelinePrediction {
			if (localLease == null) {
				throw new IllegalArgumentException("localLease must not be null");
			}
		}

		private BlockPos position() {
			return blockPos(localLease);
		}

		private Direction face() {
			return direction(localLease.initialFace());
		}

		private ClientPrimaryMiningPipelineState.MiningTarget target() {
			return ClientPrimaryMiningPipelineState.MiningTarget.from(localLease);
		}
	}

	private static final class ActiveMiningRuntime {
		private final PrimaryMiningLease lease;
		private final int selectedSlot;
		private final ItemStack tool;
		private boolean waitingForEnd;
		private int retryDelayTicks;

		private ActiveMiningRuntime(
				PrimaryMiningLease lease,
				int selectedSlot,
				ItemStack tool
		) {
			this.lease = lease;
			this.selectedSlot = selectedSlot;
			this.tool = tool;
		}
	}
}
