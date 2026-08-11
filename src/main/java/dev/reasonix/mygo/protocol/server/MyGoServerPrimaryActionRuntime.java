package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.accuracy.Direction3;
import dev.reasonix.mygo.accuracy.SpreadSample;
import dev.reasonix.mygo.aim.AimPoint3;
import dev.reasonix.mygo.aim.AimRay;
import dev.reasonix.mygo.aim.AimViewBasis;
import dev.reasonix.mygo.aim.MinecraftHiddenRaycaster;
import dev.reasonix.mygo.aim.MinecraftRaycastResult;
import dev.reasonix.mygo.aim.ResolvedAimOffset;
import dev.reasonix.mygo.mixin.ServerPlayerGameModeAccessor;
import dev.reasonix.mygo.protocol.ActionAdmission;
import dev.reasonix.mygo.protocol.ActionAdmissionStatus;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ActionExecutionBranch;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.ActionSettlementOutcome;
import dev.reasonix.mygo.protocol.AimProbeFace;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeHitKind;
import dev.reasonix.mygo.protocol.AimProbeRegionStatus;
import dev.reasonix.mygo.protocol.AimToken;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.PrimaryActionPhase;
import dev.reasonix.mygo.protocol.PrimaryActionPolicy;
import dev.reasonix.mygo.protocol.PrimaryMiningEndReason;
import dev.reasonix.mygo.protocol.PrimaryMiningLease;
import dev.reasonix.mygo.protocol.PrimaryMiningPhase;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.payload.PrimaryActionAttemptC2S;
import dev.reasonix.mygo.protocol.payload.PrimaryActionResultS2C;
import dev.reasonix.mygo.protocol.payload.PrimaryMiningEndedS2C;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.fabricmc.fabric.api.networking.v1.context.PacketContextProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;

/** Authoritative ordinary primary attack and vanilla-mining permit runtime. */
public final class MyGoServerPrimaryActionRuntime {
	private static final long ERROR_LOG_INTERVAL_NANOS = 10_000_000_000L;
	private static final long PENDING_START_TIMEOUT_TICKS = 40L;
	private static final int RETRY_NEXT_TICK = 1;
	private static final PacketContext.Key<RuntimeSession> SESSION_KEY =
			PacketContext.key(MyGo.id("server_primary_action_runtime"));

	private static volatile boolean registered;
	private static long nextErrorLogNanos;

	private MyGoServerPrimaryActionRuntime() {
	}

	/** Installs the dormant stage-8 receiver and lifecycle hooks. */
	public static synchronized void register() {
		if (registered) {
			return;
		}
		ServerPlayNetworking.registerGlobalReceiver(
				PrimaryActionAttemptC2S.TYPE,
				MyGoServerPrimaryActionRuntime::receive
		);
		ServerTickEvents.END_SERVER_TICK.register(
				MyGoServerPrimaryActionRuntime::endServerTick
		);
		ServerPlayConnectionEvents.DISCONNECT.register(
				(listener, server) -> clearForDisconnect(listener)
		);
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register(
				(player, origin, destination) -> invalidateForAuthorityBoundary(
						player.connection
				)
		);
		ServerPlayerEvents.AFTER_RESPAWN.register(
				(oldPlayer, newPlayer, alive) -> invalidateForAuthorityBoundary(
						newPlayer.connection
				)
		);
		registered = true;
	}

	/** Cancels the duplicate vanilla entity attack while the whole-click route owns it. */
	public static boolean shouldSuppressVanillaAttack(
			ServerGamePacketListenerImpl listener
	) {
		Objects.requireNonNull(listener, "listener");
		ConnectionSession connection = packetContext(listener).get(
				MyGoProtocol.SESSION_KEY
		);
		RuntimeSession runtime = packetContext(listener).get(SESSION_KEY);
		boolean ownsActiveMining = runtime != null
				&& runtime.actions.activeMining().isPresent();
		return ownsRawAttackRoute(
				authoritativeRouteNegotiated(connection),
				ownsActiveMining,
				PrimaryActionPolicy.shouldTakeOver(listener.getPlayer())
		);
	}

	/**
	 * Guards raw START/STOP/ABORT and the special-weapon STAB action. Denied
	 * mining packets are acknowledged and corrected here; STAB is only canceled,
	 * matching vanilla's no-ack path.
	 */
	public static boolean shouldSuppressRawMining(
			ServerGamePacketListenerImpl listener,
			ServerboundPlayerActionPacket packet
	) {
		Objects.requireNonNull(listener, "listener");
		Objects.requireNonNull(packet, "packet");
		try {
			return shouldSuppressRawMiningChecked(listener, packet);
		} catch (RuntimeException failure) {
			ServerPlayer player = listener.getPlayer();
			logFailure(player, "raw-guard", failure);
			RuntimeSession runtime = packetContext(listener).get(SESSION_KEY);
			if (runtime != null) {
				try {
					endCurrentMining(
							player, runtime,
							PrimaryMiningEndReason.INTERNAL_ERROR,
							RETRY_NEXT_TICK, true
					);
				} catch (RuntimeException cleanupFailure) {
					logFailure(player, "raw-guard-cleanup", cleanupFailure);
					runtime.clear();
				}
			}
			if (isMiningAction(packet.getAction())) {
				acknowledgeDenied(listener, packet);
			}
			return true;
		}
	}

	private static boolean shouldSuppressRawMiningChecked(
			ServerGamePacketListenerImpl listener,
			ServerboundPlayerActionPacket packet
	) {
		ServerboundPlayerActionPacket.Action action = packet.getAction();
		if (!isMiningAction(action)
				&& action != ServerboundPlayerActionPacket.Action.STAB) {
			return false;
		}
		PacketContext context = packetContext(listener);
		ConnectionSession connection = context.get(MyGoProtocol.SESSION_KEY);
		if (!authoritativeRouteNegotiated(connection)) {
			return false;
		}

		RuntimeSession runtime = context.get(SESSION_KEY);
		if (action == ServerboundPlayerActionPacket.Action.STAB) {
			boolean ownsActiveMining = runtime != null
					&& runtime.actions.activeMining().isPresent();
			return ownsRawAttackRoute(
					true,
					ownsActiveMining,
					PrimaryActionPolicy.shouldTakeOver(listener.getPlayer())
			);
		}
		boolean ownsMining = runtime != null
				&& runtime.actions.miningPhase() != PrimaryMiningPhase.NONE;
		if (!ownsRawMiningRoute(
				true,
				ownsMining,
				PrimaryActionPolicy.shouldTakeOver(listener.getPlayer())
		)) {
			return false;
		}
		VanillaMiningView vanilla = vanillaMiningView(listener.getPlayer());
		RawMiningDisposition disposition = !ownsMining
				? unownedRawMiningDisposition(
						vanilla,
						packet.getAction(),
						packet.getPos()
				)
				: rawMiningDisposition(
						runtime.actions,
						vanilla,
						packet.getAction(),
						packet.getPos(),
						packet.getDirection()
				);
		if (disposition == RawMiningDisposition.CANCEL_DELAYED) {
			PrimaryMiningLease lease = runtime == null
					? null
					: runtime.actions.activeMining().orElse(null);
			if (lease != null) {
				endMining(
						listener.getPlayer(), runtime, lease,
						PrimaryMiningEndReason.CLIENT_ABORTED,
						0, true
				);
			} else {
				cancelDelayedDestroy(listener.getPlayer(), packet.getPos());
			}
			acknowledgeDenied(listener, packet);
			return true;
		}
		if (disposition == RawMiningDisposition.ALLOW) {
			PrimaryMiningLease lease = packet.getAction()
					== ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK
					? runtime.actions.pendingMining().orElse(null)
					: runtime.actions.activeMining().orElse(null);
			PrimaryMiningEndReason invalid = lease == null
					? PrimaryMiningEndReason.INTERNAL_ERROR
					: switch (packet.getAction()) {
						case START_DESTROY_BLOCK -> validatePending(
								listener.getPlayer(), runtime, lease, false
						);
						case STOP_DESTROY_BLOCK -> validateActive(
								listener.getPlayer(), runtime, lease
						);
						default -> null;
					};
			if (invalid != null) {
				endMining(
						listener.getPlayer(), runtime, lease, invalid,
						RETRY_NEXT_TICK,
						packet.getAction()
								== ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK
				);
				disposition = RawMiningDisposition.DENY;
			}
		}
		if (disposition != RawMiningDisposition.DENY) {
			return false;
		}
		acknowledgeDenied(listener, packet);
		return true;
	}

	/** Reconciles the one raw packet that the guard allowed vanilla to execute. */
	public static void afterRawMining(
			ServerGamePacketListenerImpl listener,
			ServerboundPlayerActionPacket packet
	) {
		Objects.requireNonNull(listener, "listener");
		Objects.requireNonNull(packet, "packet");
		if (!isMiningAction(packet.getAction())) {
			return;
		}
		PacketContext context = packetContext(listener);
		RuntimeSession runtime = context.get(SESSION_KEY);
		if (runtime == null) {
			return;
		}
		ServerPlayer player = listener.getPlayer();
		try {
			switch (packet.getAction()) {
				case START_DESTROY_BLOCK -> reconcileStart(player, runtime, packet);
				case STOP_DESTROY_BLOCK -> reconcileStop(player, runtime, packet);
				case ABORT_DESTROY_BLOCK -> reconcileAbort(player, runtime, packet);
				default -> {
				}
			}
		} catch (RuntimeException failure) {
			logFailure(player, "raw-" + packet.getAction(), failure);
			endCurrentMining(player, runtime, PrimaryMiningEndReason.INTERNAL_ERROR,
					RETRY_NEXT_TICK, true);
		}
	}

	/** Explicit teleport/correction boundary hook used by the server mixin. */
	public static void invalidateForAuthorityBoundary(
			ServerGamePacketListenerImpl listener
	) {
		Objects.requireNonNull(listener, "listener");
		RuntimeSession runtime = packetContext(listener).get(SESSION_KEY);
		if (runtime == null) {
			return;
		}
		endCurrentMining(
				listener.getPlayer(),
				runtime,
				PrimaryMiningEndReason.AUTHORITY_BOUNDARY,
				0,
				true
		);
		runtime.clear();
	}

	static boolean authoritativeRouteNegotiated(ConnectionSession connection) {
		return connection != null
				&& connection.accepted()
				&& connection.mode() == RuntimeMode.FULL
				&& connection.supports(ActionCapability.PRIMARY_ATTACK)
				&& connection.supports(ActionCapability.MINING)
				&& connection.supports(ActionCapability.MINING_PIPELINE)
				&& connection.supports(ActionCapability.ACTION_AUTHORITY_SYNC);
	}

	static boolean eligible(
			ConnectionSession connection,
			ServerAccuracySession accuracy
	) {
		return authoritativeRouteNegotiated(connection) && accuracy != null;
	}

	static boolean ownsRawMiningRoute(
			boolean routeNegotiated,
			boolean ownsMiningLease,
			boolean currentItemSupported
	) {
		return routeNegotiated && (ownsMiningLease || currentItemSupported);
	}

	static boolean ownsRawAttackRoute(
			boolean routeNegotiated,
			boolean ownsActiveMining,
			boolean currentItemSupported
	) {
		return routeNegotiated && (ownsActiveMining || currentItemSupported);
	}

	static ActionSettlementOutcome admissionOutcome(ActionAdmissionStatus status) {
		return switch (status) {
			case REJECT_AUTHORITY -> ActionSettlementOutcome.REJECTED_AUTHORITY;
			case REJECT_STALE, REJECT_GAP, REJECT_EXHAUSTED,
					REPLAY_CACHED -> ActionSettlementOutcome.REJECTED_SEQUENCE;
			case ACCEPT_NEW -> throw new IllegalArgumentException(
					"accepted admission has no rejection outcome"
			);
		};
	}

	/**
	 * Applies global action admission before consulting the optional mining
	 * predecessor. The hook is only invoked for a fresh predecessor-bound
	 * action, allowing the live adapter to settle an exact block that already
	 * became air before the predecessor gate runs.
	 */
	static AttemptRoute admitAttempt(
			ServerAccuracySession accuracy,
			ServerPrimaryActionSession actions,
			ServerMiningPredecessorState predecessors,
			PrimaryActionAttemptC2S request,
			long currentTick,
			Runnable beforePredecessorGate
	) {
		Objects.requireNonNull(accuracy, "accuracy");
		Objects.requireNonNull(actions, "actions");
		Objects.requireNonNull(predecessors, "predecessors");
		Objects.requireNonNull(request, "request");
		Objects.requireNonNull(beforePredecessorGate, "beforePredecessorGate");

		AimToken candidate = new AimToken(
				request.sessionSeed(),
				request.actionId(),
				request.moveSeq(),
				ActionKind.PRIMARY_ACTION,
				request.configRevision(),
				request.authorityEpoch()
		);
		ActionAdmission admission = accuracy.admitAction(candidate);
		if (admission.status() == ActionAdmissionStatus.REPLAY_CACHED) {
			PrimaryActionResultS2C replay = actions.cached(request)
					.map(PrimaryActionResultS2C::asReplay)
					.orElseGet(() -> PrimaryActionResultS2C.technical(
							request,
							ActionSettlementOutcome.REJECTED_SEQUENCE,
							accuracy.nextExpectedActionId()
					));
			return AttemptRoute.terminal(replay);
		}
		if (admission.status() != ActionAdmissionStatus.ACCEPT_NEW) {
			return AttemptRoute.terminal(PrimaryActionResultS2C.technical(
					request,
					admissionOutcome(admission.status()),
					accuracy.nextExpectedActionId()
			));
		}

		AimToken accepted = admission.token().orElseThrow();
		if (request.predecessorActionId()
				== PrimaryActionAttemptC2S.NO_PREDECESSOR) {
			return AttemptRoute.accepted(accepted);
		}

		beforePredecessorGate.run();
		MiningPredecessorAdmission predecessorAdmission = predecessors.admit(
				request.actionId(),
				request.predecessorActionId(),
				request.configRevision(),
				request.authorityEpoch(),
				currentTick
		);
		if (predecessorAdmission == MiningPredecessorAdmission.CLAIMED) {
			return AttemptRoute.accepted(accepted);
		}

		ActionSettlementOutcome outcome = switch (predecessorAdmission) {
			case REJECTED_BUSY -> ActionSettlementOutcome.REJECTED_PREDECESSOR_BUSY;
			case REJECTED_RETRY -> ActionSettlementOutcome.REJECTED_PREDECESSOR_RETRY;
			case REJECTED_MISMATCH, CLAIM_REPLAY ->
					ActionSettlementOutcome.REJECTED_PREDECESSOR_MISMATCH;
			case CLAIMED -> throw new IllegalStateException("claimed predecessor already returned");
		};
		PrimaryActionResultS2C result = PrimaryActionResultS2C.technical(
				request,
				outcome,
				accuracy.nextExpectedActionId()
		);
		actions.cacheTerminal(request, result);
		return AttemptRoute.terminal(result);
	}

	static RawMiningDisposition rawMiningDisposition(
			ServerPrimaryActionSession actions,
			VanillaMiningView vanilla,
			ServerboundPlayerActionPacket.Action action,
			BlockPos position,
			Direction direction
	) {
		Objects.requireNonNull(actions, "actions");
		Objects.requireNonNull(vanilla, "vanilla");
		Objects.requireNonNull(action, "action");
		Objects.requireNonNull(position, "position");
		Objects.requireNonNull(direction, "direction");
		return switch (action) {
			case START_DESTROY_BLOCK -> actions.pendingMining()
					.filter(lease -> matchesStart(lease, position, direction))
					.map(lease -> RawMiningDisposition.ALLOW)
					.orElse(RawMiningDisposition.DENY);
			case STOP_DESTROY_BLOCK -> actions.activeMining()
					.filter(lease -> matchesPosition(lease, position))
					.filter(lease -> vanilla.destroyingTarget(position))
					.map(lease -> RawMiningDisposition.ALLOW)
					.orElse(RawMiningDisposition.DENY);
			case ABORT_DESTROY_BLOCK -> {
				boolean pending = actions.pendingMining()
						.filter(lease -> matchesPosition(lease, position))
						.isPresent();
				boolean activeDestroying = actions.activeMining()
						.filter(lease -> matchesPosition(lease, position))
						.filter(lease -> vanilla.destroyingTarget(position))
						.isPresent();
				boolean activeDelayed = actions.activeMining()
						.filter(lease -> matchesPosition(lease, position))
						.filter(lease -> vanilla.delayedTarget(position))
						.isPresent();
				yield pending || activeDestroying
						? RawMiningDisposition.ALLOW
						: activeDelayed
								? RawMiningDisposition.CANCEL_DELAYED
								: RawMiningDisposition.DENY;
			}
			default -> RawMiningDisposition.PASS_THROUGH;
		};
	}

	static RawMiningDisposition unownedRawMiningDisposition(
			VanillaMiningView vanilla,
			ServerboundPlayerActionPacket.Action action,
			BlockPos position
	) {
		Objects.requireNonNull(vanilla, "vanilla");
		Objects.requireNonNull(action, "action");
		Objects.requireNonNull(position, "position");
		return switch (action) {
			case START_DESTROY_BLOCK -> RawMiningDisposition.DENY;
			case STOP_DESTROY_BLOCK -> vanilla.destroyingTarget(position)
					? RawMiningDisposition.PASS_THROUGH
					: RawMiningDisposition.DENY;
			case ABORT_DESTROY_BLOCK -> vanilla.destroyingTarget(position)
					? RawMiningDisposition.PASS_THROUGH
					: vanilla.delayedTarget(position)
							? RawMiningDisposition.CANCEL_DELAYED
							: RawMiningDisposition.DENY;
			default -> RawMiningDisposition.PASS_THROUGH;
		};
	}

	static boolean matchesLockedBlockFingerprint(
			PrimaryMiningLease lease,
			AimProbeHit fingerprint
	) {
		Objects.requireNonNull(lease, "lease");
		Objects.requireNonNull(fingerprint, "fingerprint");
		return fingerprint.kind() == AimProbeHitKind.BLOCK
				&& fingerprint.blockX() == lease.blockX()
				&& fingerprint.blockY() == lease.blockY()
				&& fingerprint.blockZ() == lease.blockZ()
				&& fingerprint.regionStatus() != AimProbeRegionStatus.OUTSIDE;
	}

	static boolean shouldCancelVanillaForEnd(
			PrimaryMiningEndReason reason,
			boolean currentBlockIsAir
	) {
		Objects.requireNonNull(reason, "reason");
		return reason != PrimaryMiningEndReason.BROKEN || !currentBlockIsAir;
	}

	private static void receive(
			PrimaryActionAttemptC2S request,
			ServerPlayNetworking.Context context
	) {
		ServerPlayer player = context.player();
		ConnectionSession connection = context.packetContext().get(
				MyGoProtocol.SESSION_KEY
		);
		ServerAccuracySession accuracy = context.packetContext().get(
				MyGoProtocol.ACCURACY_SESSION_KEY
		);
		if (!eligible(connection, accuracy)
				|| !ServerPlayNetworking.canSend(player, PrimaryActionResultS2C.TYPE)
				|| !ServerPlayNetworking.canSend(player, PrimaryMiningEndedS2C.TYPE)) {
			return;
		}

		RuntimeSession runtime = context.packetContext().get(SESSION_KEY);
		if (runtime == null) {
			runtime = new RuntimeSession();
			context.packetContext().set(SESSION_KEY, runtime);
		}

		RuntimeSession routeRuntime = runtime;
		AttemptRoute route = admitAttempt(
				accuracy,
				runtime.actions,
				runtime.predecessors,
				request,
				currentServerTick(player),
				() -> endExactAirPredecessorBeforeGate(
						player, routeRuntime, request
				)
		);
		if (route.terminalResult() != null) {
			sendResult(player, route.terminalResult());
			return;
		}

		PrimaryActionResultS2C result;
		try {
			boolean miningBusy = runtime.actions.miningPhase()
					!= PrimaryMiningPhase.NONE;
			result = resolve(
					player,
					accuracy,
					route.acceptedToken(),
					request,
					miningBusy
			);
			if (result.outcome() == ActionSettlementOutcome.AIM_ACCEPTED
					&& result.branch() == ActionExecutionBranch.BLOCK) {
				PrimaryMiningLease lease = runtime.actions.rememberPending(
						request,
						result
				);
				runtime.installPending(player, lease);
			} else {
				runtime.actions.cacheTerminal(request, result);
			}
		} catch (RuntimeException failure) {
			logFailure(player, "attempt-" + request.actionId(), failure);
			result = PrimaryActionResultS2C.technical(
					request,
					ActionSettlementOutcome.INTERNAL_ERROR,
					accuracy.nextExpectedActionId()
			);
			if (runtime.actions.cached(request).isEmpty()) {
				runtime.actions.cacheTerminal(request, result);
			}
		}
		sendResult(player, result);
	}

	private static void endExactAirPredecessorBeforeGate(
			ServerPlayer player,
			RuntimeSession runtime,
			PrimaryActionAttemptC2S request
	) {
		PrimaryMiningLease active = runtime.actions.activeMining().orElse(null);
		if (active == null) {
			return;
		}
		BlockPos position = blockPos(active);
		if (!shouldEndBeforePredecessorGate(
				active,
				request,
				player.level().getBlockState(position).isAir()
		)) {
			return;
		}
		endMining(
				player,
				runtime,
				active,
				PrimaryMiningEndReason.BROKEN,
				0,
				false
		);
	}

	static boolean shouldEndBeforePredecessorGate(
			PrimaryMiningLease lease,
			PrimaryActionAttemptC2S request,
			boolean currentBlockIsAir
	) {
		return currentBlockIsAir && matchesPredecessor(lease, request);
	}

	static boolean matchesPredecessor(
			PrimaryMiningLease lease,
			PrimaryActionAttemptC2S request
	) {
		Objects.requireNonNull(lease, "lease");
		Objects.requireNonNull(request, "request");
		AimToken token = lease.token();
		return request.predecessorActionId() != PrimaryActionAttemptC2S.NO_PREDECESSOR
				&& token.sessionSeed() == request.sessionSeed()
				&& token.actionId() == request.predecessorActionId()
				&& token.configRevision() == request.configRevision()
				&& token.authorityEpoch() == request.authorityEpoch();
	}

	private static PrimaryActionResultS2C resolve(
			ServerPlayer player,
			ServerAccuracySession accuracy,
			AimToken token,
			PrimaryActionAttemptC2S request,
			boolean miningBusy
	) {
		if (!PrimaryActionPolicy.shouldTakeOver(player)) {
			return PrimaryActionResultS2C.technical(
					request,
					ActionSettlementOutcome.BYPASS,
					accuracy.nextExpectedActionId()
			);
		}

		ResolvedServerAim serverAim = ServerHiddenAimResolver.resolve(
				player,
				accuracy,
				token,
				accuracy.gameplayConfig().leftClickRandomizationEnabled()
		).orElse(null);
		if (serverAim == null) {
			return PrimaryActionResultS2C.technical(
					request,
					ActionSettlementOutcome.REJECTED_SNAPSHOT,
					accuracy.nextExpectedActionId()
			);
		}

		MinecraftRaycastResult hit = serverAim.hit();
		AimProbeHit fingerprint = hit.fingerprint();
		if (miningBusy) {
			// REJECTED_ACTION is a resolved-aim wire outcome, so retain the
			// read-only ray diagnostics while refusing every execution branch.
			return resolvedResult(
					request, accuracy, serverAim, fingerprint,
					ActionSettlementOutcome.REJECTED_ACTION,
					ActionExecutionBranch.NONE
			);
		}
		if (hit instanceof MinecraftRaycastResult.Miss) {
			return resolvedResult(
					request, accuracy, serverAim, fingerprint,
					ActionSettlementOutcome.REJECTED_MISS,
					ActionExecutionBranch.NONE
			);
		}
		if (fingerprint.kind() == AimProbeHitKind.BLOCK
				&& fingerprint.regionStatus() == AimProbeRegionStatus.OUTSIDE) {
			return resolvedResult(
					request, accuracy, serverAim, fingerprint,
					ActionSettlementOutcome.REJECTED_REGION,
					ActionExecutionBranch.NONE
			);
		}

		if (hit instanceof MinecraftRaycastResult.EntityHit entityHit) {
			if (request.phase() != PrimaryActionPhase.INITIAL_CLICK
					|| !executeEntityAttack(player, entityHit.rawHit().getEntity())) {
				return resolvedResult(
						request, accuracy, serverAim, fingerprint,
						ActionSettlementOutcome.REJECTED_ACTION,
						ActionExecutionBranch.NONE
				);
			}
			return resolvedResult(
					request, accuracy, serverAim, fingerprint,
					ActionSettlementOutcome.AIM_ACCEPTED,
					ActionExecutionBranch.ENTITY
			);
		}

		if (fingerprint.kind() != AimProbeHitKind.BLOCK) {
			return resolvedResult(
					request, accuracy, serverAim, fingerprint,
					ActionSettlementOutcome.REJECTED_ACTION,
					ActionExecutionBranch.NONE
			);
		}
		player.resetLastActionTime();
		return resolvedResult(
				request, accuracy, serverAim, fingerprint,
				ActionSettlementOutcome.AIM_ACCEPTED,
				ActionExecutionBranch.BLOCK
		);
	}

	private static boolean executeEntityAttack(ServerPlayer player, Entity target) {
		if (player.isSpectator()
				|| target.isRemoved()
				|| !player.level().getWorldBorder().isWithinBounds(target.blockPosition())) {
			return false;
		}
		ItemStack weapon = player.getMainHandItem();
		AABB bounds = target.getBoundingBox();
		if (!player.isWithinAttackRange(weapon, bounds, 3.0)
				|| weapon.has(DataComponents.PIERCING_WEAPON)
				|| target instanceof ItemEntity
				|| target instanceof ExperienceOrb
				|| target == player
				|| target instanceof AbstractArrow arrow && !arrow.isAttackable()
				|| !weapon.isItemEnabled(player.level().enabledFeatures())
				|| player.cannotAttackWithItem(weapon, 5)) {
			return false;
		}
		player.resetLastActionTime();
		player.attack(target);
		return true;
	}

	private static PrimaryActionResultS2C resolvedResult(
			PrimaryActionAttemptC2S request,
			ServerAccuracySession accuracy,
			ResolvedServerAim serverAim,
			AimProbeHit hit,
			ActionSettlementOutcome outcome,
			ActionExecutionBranch branch
	) {
		SpreadSample offset = serverAim.aimOffset().relativeOffset();
		Direction3 direction = serverAim.ray().direction();
		return new PrimaryActionResultS2C(
				request.actionId(),
				request.moveSeq(),
				request.configRevision(),
				request.authorityEpoch(),
				outcome,
				false,
				accuracy.nextExpectedActionId(),
				branch,
				serverAim.sampledSlope(),
				offset.offsetX(),
				offset.offsetY(),
				direction.x(),
				direction.y(),
				direction.z(),
				hit
		);
	}

	private static void reconcileStart(
			ServerPlayer player,
			RuntimeSession runtime,
			ServerboundPlayerActionPacket packet
	) {
		PrimaryMiningLease lease = runtime.actions.pendingMining().orElse(null);
		if (lease == null || !matchesStart(lease, packet.getPos(), packet.getDirection())) {
			return;
		}
		PendingGuard pending = runtime.pending;
		if (pending == null || !pending.lease.equals(lease)) {
			endMining(
					player, runtime, lease,
					PrimaryMiningEndReason.INTERNAL_ERROR,
					RETRY_NEXT_TICK, true
			);
			return;
		}
		Block currentBlock = player.level().getBlockState(packet.getPos()).getBlock();
		if (currentBlock != pending.initialBlock) {
			endMining(
					player,
					runtime,
					lease,
					PrimaryMiningEndReason.BROKEN,
					0,
					shouldCancelVanillaForEnd(
							PrimaryMiningEndReason.BROKEN,
							player.level().getBlockState(packet.getPos()).isAir()
					)
			);
			return;
		}
		PrimaryMiningEndReason invalid = validatePending(player, runtime, lease, false);
		if (invalid != null) {
			endMining(
					player, runtime, lease, invalid,
					invalid == PrimaryMiningEndReason.BROKEN
							? 0 : RETRY_NEXT_TICK,
					shouldCancelVanillaForEnd(
							invalid,
							player.level().getBlockState(packet.getPos()).isAir()
					)
			);
			return;
		}
		VanillaMiningView vanilla = vanillaMiningView(player);
		if (!vanilla.destroyingTarget(packet.getPos())) {
			endMining(
					player, runtime, lease,
					PrimaryMiningEndReason.START_REJECTED,
					RETRY_NEXT_TICK, false
			);
			return;
		}
		if (!runtime.actions.activate(lease)) {
			endMining(
					player, runtime, lease,
					PrimaryMiningEndReason.INTERNAL_ERROR,
					RETRY_NEXT_TICK, true
			);
			return;
		}
		runtime.activatePending(player, lease);
	}

	private static void reconcileStop(
			ServerPlayer player,
			RuntimeSession runtime,
			ServerboundPlayerActionPacket packet
	) {
		PrimaryMiningLease lease = runtime.actions.activeMining().orElse(null);
		if (lease == null || !matchesPosition(lease, packet.getPos())) {
			return;
		}
		ActiveGuard active = runtime.active;
		if (active == null) {
			endMining(
					player, runtime, lease,
					PrimaryMiningEndReason.INTERNAL_ERROR,
					RETRY_NEXT_TICK, true
			);
			return;
		}
		if (player.level().getBlockState(packet.getPos()).getBlock()
				!= active.initialBlock) {
			endMining(
					player,
					runtime,
					lease,
					PrimaryMiningEndReason.BROKEN,
					0,
					shouldCancelVanillaForEnd(
							PrimaryMiningEndReason.BROKEN,
							player.level().getBlockState(packet.getPos()).isAir()
					)
			);
			return;
		}
		VanillaMiningView vanilla = vanillaMiningView(player);
		if (!vanilla.destroyingTarget(packet.getPos())
				&& !vanilla.delayedTarget(packet.getPos())) {
			endMining(
					player, runtime, lease,
					PrimaryMiningEndReason.TARGET_LOST,
					RETRY_NEXT_TICK, false
			);
		}
	}

	private static void reconcileAbort(
			ServerPlayer player,
			RuntimeSession runtime,
			ServerboundPlayerActionPacket packet
	) {
		PrimaryMiningLease lease = runtime.actions.pendingMining()
				.filter(value -> matchesPosition(value, packet.getPos()))
				.or(() -> runtime.actions.activeMining()
						.filter(value -> matchesPosition(value, packet.getPos())))
				.orElse(null);
		if (lease != null) {
			endMining(
					player, runtime, lease,
					PrimaryMiningEndReason.CLIENT_ABORTED,
					0, false
			);
		}
	}

	private static void endServerTick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			validatePlayer(player);
		}
	}

	private static void validatePlayer(ServerPlayer player) {
		RuntimeSession runtime = packetContext(player.connection).get(SESSION_KEY);
		if (runtime == null) {
			return;
		}
		try {
			validatePlayerChecked(player, runtime);
		} catch (RuntimeException failure) {
			logFailure(player, "end-tick", failure);
			try {
				endCurrentMining(
						player, runtime,
						PrimaryMiningEndReason.INTERNAL_ERROR,
						RETRY_NEXT_TICK, true
				);
			} catch (RuntimeException cleanupFailure) {
				logFailure(player, "end-tick-cleanup", cleanupFailure);
				runtime.clear();
			}
		}
	}

	private static void validatePlayerChecked(
			ServerPlayer player,
			RuntimeSession runtime
	) {
		PrimaryMiningLease pending = runtime.actions.pendingMining().orElse(null);
		if (pending != null) {
			PrimaryMiningEndReason invalid = validatePending(player, runtime, pending, true);
			if (invalid != null) {
				endMining(
						player, runtime, pending, invalid,
						invalid == PrimaryMiningEndReason.BROKEN
								? 0 : RETRY_NEXT_TICK,
						false
				);
			}
			return;
		}

		PrimaryMiningLease active = runtime.actions.activeMining().orElse(null);
		if (active == null) {
			return;
		}
		PrimaryMiningEndReason invalid = validateActive(player, runtime, active);
		if (invalid != null) {
			boolean cancelVanilla = shouldCancelVanillaForEnd(
					invalid,
					player.level().getBlockState(blockPos(active)).isAir()
			);
			endMining(
					player,
					runtime,
					active,
					invalid,
					invalid == PrimaryMiningEndReason.BROKEN ? 0 : RETRY_NEXT_TICK,
					cancelVanilla
			);
		}
	}

	private static PrimaryMiningEndReason validatePending(
			ServerPlayer player,
			RuntimeSession runtime,
			PrimaryMiningLease lease,
			boolean checkTimeout
	) {
		PendingGuard pending = runtime.pending;
		if (pending == null || !pending.lease.equals(lease)) {
			return PrimaryMiningEndReason.INTERNAL_ERROR;
		}
		PrimaryMiningEndReason common = validateCommon(
				player, lease, pending.levelId, pending.selectedSlot,
				pending.tool, pending.initialBlock
		);
		if (common != null) {
			return common;
		}
		if (checkTimeout
				&& currentServerTick(player) - pending.createdTick
				> PENDING_START_TIMEOUT_TICKS) {
			return PrimaryMiningEndReason.START_REJECTED;
		}
		return stillTargetsLockedBlock(player, lease)
				? null
				: PrimaryMiningEndReason.TARGET_LOST;
	}

	private static PrimaryMiningEndReason validateActive(
			ServerPlayer player,
			RuntimeSession runtime,
			PrimaryMiningLease lease
	) {
		ActiveGuard active = runtime.active;
		if (active == null || !active.lease.equals(lease)) {
			return PrimaryMiningEndReason.INTERNAL_ERROR;
		}
		PrimaryMiningEndReason authority = validateAuthority(player, lease);
		if (authority != null) {
			return authority;
		}
		if (!active.levelId.equals(levelId(player))) {
			return PrimaryMiningEndReason.AUTHORITY_BOUNDARY;
		}
		Block currentBlock = player.level().getBlockState(blockPos(lease)).getBlock();
		if (currentBlock != active.initialBlock) {
			return PrimaryMiningEndReason.BROKEN;
		}

		VanillaMiningView vanilla = vanillaMiningView(player);
		if (!vanilla.destroyingTarget(blockPos(lease))
				&& !vanilla.delayedTarget(blockPos(lease))) {
			return PrimaryMiningEndReason.TARGET_LOST;
		}
		if (player.getInventory().getSelectedSlot() != active.selectedSlot
				|| !ItemStack.isSameItemSameComponents(
						player.getMainHandItem(), active.tool
				)) {
			return PrimaryMiningEndReason.TOOL_CHANGED;
		}
		if (!player.isWithinBlockInteractionRange(blockPos(lease), 1.0)) {
			return PrimaryMiningEndReason.OUT_OF_RANGE;
		}
		return stillTargetsLockedBlock(player, lease)
				? null
				: PrimaryMiningEndReason.TARGET_LOST;
	}

	private static PrimaryMiningEndReason validateCommon(
			ServerPlayer player,
			PrimaryMiningLease lease,
			String expectedLevel,
			int selectedSlot,
			ItemStack tool,
			Block initialBlock
	) {
		PrimaryMiningEndReason authority = validateAuthority(player, lease);
		if (authority != null) {
			return authority;
		}
		if (!expectedLevel.equals(levelId(player))) {
			return PrimaryMiningEndReason.AUTHORITY_BOUNDARY;
		}
		if (player.level().getBlockState(blockPos(lease)).getBlock() != initialBlock) {
			return PrimaryMiningEndReason.BROKEN;
		}
		if (player.getInventory().getSelectedSlot() != selectedSlot
				|| !ItemStack.isSameItemSameComponents(player.getMainHandItem(), tool)) {
			return PrimaryMiningEndReason.TOOL_CHANGED;
		}
		if (!player.isWithinBlockInteractionRange(blockPos(lease), 1.0)) {
			return PrimaryMiningEndReason.OUT_OF_RANGE;
		}
		return null;
	}

	private static PrimaryMiningEndReason validateAuthority(
			ServerPlayer player,
			PrimaryMiningLease lease
	) {
		PacketContext context = packetContext(player.connection);
		ConnectionSession connection = context.get(MyGoProtocol.SESSION_KEY);
		ServerAccuracySession accuracy = context.get(MyGoProtocol.ACCURACY_SESSION_KEY);
		return !eligible(connection, accuracy)
				|| lease.token().sessionSeed() != accuracy.sessionSeed()
				|| lease.token().configRevision() != accuracy.configRevision()
				|| lease.token().authorityEpoch() != accuracy.authorityEpoch()
				? PrimaryMiningEndReason.AUTHORITY_BOUNDARY
				: null;
	}

	private static boolean stillTargetsLockedBlock(
			ServerPlayer player,
			PrimaryMiningLease lease
	) {
		PacketContext context = packetContext(player.connection);
		ServerAccuracySession accuracy = context.get(MyGoProtocol.ACCURACY_SESSION_KEY);
		if (accuracy == null) {
			return false;
		}
		ResolvedAimOffset offset = new ResolvedAimOffset(
				lease.token(),
				lease.sampledSlope(),
				new SpreadSample(lease.offsetX(), lease.offsetY())
		);
		AimViewBasis basis = AimViewBasis.fromMinecraftYawPitch(
				player.getYRot(),
				player.getXRot()
		);
		Vec3 eye = player.getEyePosition();
		AimRay ray = offset.rayFrom(
				new AimPoint3(eye.x, eye.y, eye.z),
				basis
		);
		MinecraftRaycastResult hit = MinecraftHiddenRaycaster.raycastDetailed(
				player,
				ray,
				player.blockInteractionRange(),
				player.entityInteractionRange(),
				lease.sampledSlope(),
				accuracy.gameplayConfig().accuracy().maxMovementSlope(),
				accuracy.gameplayConfig().blockTarget()
		);
		return hit instanceof MinecraftRaycastResult.BlockHit blockHit
				&& matchesLockedBlockFingerprint(lease, blockHit.fingerprint());
	}

	private static void endCurrentMining(
			ServerPlayer player,
			RuntimeSession runtime,
			PrimaryMiningEndReason reason,
			int retryDelayTicks,
			boolean cancelVanilla
	) {
		PrimaryMiningLease lease = runtime.actions.activeMining()
				.or(() -> runtime.actions.pendingMining())
				.orElse(null);
		if (lease != null) {
			endMining(player, runtime, lease, reason, retryDelayTicks, cancelVanilla);
		}
	}

	private static void endMining(
			ServerPlayer player,
			RuntimeSession runtime,
			PrimaryMiningLease lease,
			PrimaryMiningEndReason reason,
			int retryDelayTicks,
			boolean cancelVanilla
	) {
		boolean ownsLease = runtime.actions.activeMining().filter(lease::equals).isPresent()
				|| runtime.actions.pendingMining().filter(lease::equals).isPresent();
		if (cancelVanilla && ownsLease) {
			cancelVanillaDestroy(player, lease);
		}
		PrimaryMiningEndedS2C ended = PrimaryMiningEndedS2C.from(
				lease,
				reason,
				retryDelayTicks
		);
		if (!runtime.actions.end(ended)) {
			return;
		}
		runtime.predecessors.recordEnd(
				lease.token().actionId(),
				lease.token().configRevision(),
				lease.token().authorityEpoch(),
				reason,
				currentServerTick(player),
				retryDelayTicks
		);
		runtime.clearLease(lease);
		if (ServerPlayNetworking.canSend(player, PrimaryMiningEndedS2C.TYPE)) {
			ServerPlayNetworking.send(player, ended);
		}
	}

	private static void cancelVanillaDestroy(
			ServerPlayer player,
			PrimaryMiningLease lease
	) {
		VanillaMiningView vanilla = vanillaMiningView(player);
		BlockPos position = blockPos(lease);
		if (vanilla.destroyingTarget(position)) {
			player.gameMode.handleBlockBreakAction(
					position,
					ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,
					direction(lease.initialFace()),
					player.level().getMaxY(),
					0
			);
		} else if (vanilla.delayedTarget(position)) {
			cancelDelayedDestroy(player, position);
		}
	}

	private static void cancelDelayedDestroy(
			ServerPlayer player,
			BlockPos position
	) {
		ServerPlayerGameModeAccessor accessor =
				(ServerPlayerGameModeAccessor) player.gameMode;
		if (accessor.mygo$hasDelayedDestroy()
				&& accessor.mygo$getDelayedDestroyPos().equals(position)) {
			accessor.mygo$setHasDelayedDestroy(false);
			player.level().destroyBlockProgress(player.getId(), position, -1);
		}
	}

	private static void acknowledgeDenied(
			ServerGamePacketListenerImpl listener,
			ServerboundPlayerActionPacket packet
	) {
		ServerPlayer player = listener.getPlayer();
		if (listener.hasClientLoaded()) {
			listener.ackBlockChangesUpTo(packet.getSequence());
		}
		player.connection.send(new ClientboundBlockUpdatePacket(
				player.level(),
				packet.getPos()
		));
		RuntimeSession runtime = packetContext(listener).get(SESSION_KEY);
		if (runtime == null) {
			return;
		}
		runtime.actions.activeMining()
				.or(() -> runtime.actions.pendingMining())
				.map(MyGoServerPrimaryActionRuntime::blockPos)
				.filter(position -> !position.equals(packet.getPos()))
				.ifPresent(position -> player.connection.send(
						new ClientboundBlockUpdatePacket(player.level(), position)
				));
	}

	private static void clearForDisconnect(ServerGamePacketListenerImpl listener) {
		PacketContext context = packetContext(listener);
		RuntimeSession runtime = context.get(SESSION_KEY);
		if (runtime != null) {
			runtime.clear();
		}
		context.set(SESSION_KEY, null);
	}

	private static void sendResult(
			ServerPlayer player,
			PrimaryActionResultS2C result
	) {
		if (ServerPlayNetworking.canSend(player, PrimaryActionResultS2C.TYPE)) {
			ServerPlayNetworking.send(player, result);
		}
	}

	private static boolean isMiningAction(ServerboundPlayerActionPacket.Action action) {
		return action == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK
				|| action == ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK
				|| action == ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK;
	}

	private static boolean matchesStart(
			PrimaryMiningLease lease,
			BlockPos position,
			Direction direction
	) {
		return matchesPosition(lease, position)
				&& direction(lease.initialFace()) == direction;
	}

	private static boolean matchesPosition(
			PrimaryMiningLease lease,
			BlockPos position
	) {
		return lease.blockX() == position.getX()
				&& lease.blockY() == position.getY()
				&& lease.blockZ() == position.getZ();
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

	private static VanillaMiningView vanillaMiningView(ServerPlayer player) {
		ServerPlayerGameModeAccessor accessor =
				(ServerPlayerGameModeAccessor) player.gameMode;
		return new VanillaMiningView(
				accessor.mygo$isDestroyingBlock(),
				accessor.mygo$getDestroyPos(),
				accessor.mygo$hasDelayedDestroy(),
				accessor.mygo$getDelayedDestroyPos()
		);
	}

	private static String levelId(ServerPlayer player) {
		return player.level().dimension().identifier().toString();
	}

	private static long currentServerTick(ServerPlayer player) {
		return Integer.toUnsignedLong(player.level().getServer().getTickCount());
	}

	private static PacketContext packetContext(ServerGamePacketListenerImpl listener) {
		return ((PacketContextProvider) listener).getPacketContext();
	}

	private static synchronized void logFailure(
			ServerPlayer player,
			String stage,
			RuntimeException failure
	) {
		long now = System.nanoTime();
		if (now < nextErrorLogNanos) {
			return;
		}
		nextErrorLogNanos = now + ERROR_LOG_INTERVAL_NANOS;
		MyGo.LOGGER.warn(
				"MyGO primary action {} for {} failed closed",
				stage,
				player.getGameProfile().name(),
				failure
		);
	}

	record AttemptRoute(
			AimToken acceptedToken,
			PrimaryActionResultS2C terminalResult
	) {
		AttemptRoute {
			if ((acceptedToken == null) == (terminalResult == null)) {
				throw new IllegalArgumentException(
						"attempt route requires exactly one accepted token or terminal result"
				);
			}
		}

		private static AttemptRoute accepted(AimToken token) {
			return new AttemptRoute(Objects.requireNonNull(token, "token"), null);
		}

		private static AttemptRoute terminal(PrimaryActionResultS2C result) {
			return new AttemptRoute(null, Objects.requireNonNull(result, "result"));
		}
	}

	enum RawMiningDisposition {
		PASS_THROUGH,
		ALLOW,
		CANCEL_DELAYED,
		DENY
	}

	record VanillaMiningView(
			boolean destroying,
			BlockPos destroyPosition,
			boolean delayed,
			BlockPos delayedPosition
	) {
		VanillaMiningView {
			Objects.requireNonNull(destroyPosition, "destroyPosition");
			Objects.requireNonNull(delayedPosition, "delayedPosition");
		}

		boolean destroyingTarget(BlockPos position) {
			return destroying && destroyPosition.equals(position);
		}

		boolean delayedTarget(BlockPos position) {
			return delayed && delayedPosition.equals(position);
		}
	}

	private static final class RuntimeSession {
		private final ServerPrimaryActionSession actions =
				new ServerPrimaryActionSession();
		private final ServerMiningPredecessorState predecessors =
				new ServerMiningPredecessorState();
		private PendingGuard pending;
		private ActiveGuard active;

		private void installPending(ServerPlayer player, PrimaryMiningLease lease) {
			if (pending != null || active != null) {
				throw new IllegalStateException("a primary mining runtime guard already exists");
			}
			BlockPos position = blockPos(lease);
			pending = new PendingGuard(
					lease,
					levelId(player),
					player.getInventory().getSelectedSlot(),
					player.getMainHandItem().copy(),
					player.level().getBlockState(position).getBlock(),
					currentServerTick(player)
			);
			predecessors.rememberMining(
					lease.token().actionId(),
					lease.token().configRevision(),
					lease.token().authorityEpoch()
			);
		}

		private void activatePending(
				ServerPlayer player,
				PrimaryMiningLease lease
		) {
			Objects.requireNonNull(player, "player");
			if (pending == null || !pending.lease.equals(lease) || active != null) {
				throw new IllegalStateException("pending runtime guard does not match START");
			}
			active = new ActiveGuard(
					pending.lease,
					pending.levelId,
					player.getInventory().getSelectedSlot(),
					player.getMainHandItem().copy(),
					pending.initialBlock
			);
			pending = null;
		}

		private void clearLease(PrimaryMiningLease lease) {
			if (pending != null && pending.lease.equals(lease)) {
				pending = null;
			}
			if (active != null && active.lease.equals(lease)) {
				active = null;
			}
		}

		private void clear() {
			actions.clear();
			predecessors.clear();
			pending = null;
			active = null;
		}
	}

	private record PendingGuard(
			PrimaryMiningLease lease,
			String levelId,
			int selectedSlot,
			ItemStack tool,
			Block initialBlock,
			long createdTick
	) {
		private PendingGuard {
			Objects.requireNonNull(lease, "lease");
			Objects.requireNonNull(levelId, "levelId");
			Objects.requireNonNull(tool, "tool");
			Objects.requireNonNull(initialBlock, "initialBlock");
		}
	}

	private record ActiveGuard(
			PrimaryMiningLease lease,
			String levelId,
			int selectedSlot,
			ItemStack tool,
			Block initialBlock
	) {
		private ActiveGuard {
			Objects.requireNonNull(lease, "lease");
			Objects.requireNonNull(levelId, "levelId");
			Objects.requireNonNull(tool, "tool");
			Objects.requireNonNull(initialBlock, "initialBlock");
		}
	}
}
