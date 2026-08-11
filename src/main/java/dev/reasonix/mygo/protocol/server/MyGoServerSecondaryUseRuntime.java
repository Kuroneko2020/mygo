package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.accuracy.Direction3;
import dev.reasonix.mygo.accuracy.SpreadSample;
import dev.reasonix.mygo.aim.AimRay;
import dev.reasonix.mygo.aim.MinecraftRaycastResult;
import dev.reasonix.mygo.aim.ResolvedAimOffset;
import dev.reasonix.mygo.protocol.ActionAdmission;
import dev.reasonix.mygo.protocol.ActionAdmissionStatus;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ActionExecutionBranch;
import dev.reasonix.mygo.protocol.ActionExecutionHand;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.ActionSettlementOutcome;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeHitKind;
import dev.reasonix.mygo.protocol.AimProbeRegionStatus;
import dev.reasonix.mygo.protocol.AimToken;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.SecondaryUsePolicy;
import dev.reasonix.mygo.protocol.payload.SecondaryUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.SecondaryUseResultS2C;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.fabricmc.fabric.api.networking.v1.context.PacketContextProvider;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** Executes the first conservative authoritative secondary-use slice. */
public final class MyGoServerSecondaryUseRuntime {
	private static final long ERROR_LOG_INTERVAL_NANOS = 10_000_000_000L;
	private static final double HIT_LOCATION_LIMIT = 1.0000001;
	private static final PacketContext.Key<ServerSecondaryUseSession> SESSION_KEY =
			PacketContext.key(MyGo.id("server_secondary_use_session"));

	private static volatile boolean registered;
	private static long nextErrorLogNanos;

	private MyGoServerSecondaryUseRuntime() {
	}

	/** Registers the authoritative whole-click receiver during common initialization. */
	public static synchronized void register() {
		if (registered) {
			return;
		}
		ServerPlayNetworking.registerGlobalReceiver(
				SecondaryUseAttemptC2S.TYPE,
				MyGoServerSecondaryUseRuntime::receive
		);
		registered = true;
	}

	/**
	 * Protects the authoritative route from a parallel vanilla right-click.
	 * Unsupported items deliberately fail open so their vanilla behavior stays
	 * available through the shared BYPASS policy.
	 */
	public static boolean shouldSuppressVanilla(
			ServerGamePacketListenerImpl listener
	) {
		PacketContext context = packetContext(listener);
		ConnectionSession connection = context.get(MyGoProtocol.SESSION_KEY);
		ServerPlayer player = listener.getPlayer();
		return authoritativeRouteNegotiated(connection)
				&& ordinaryRaySupported(player);
	}

	static boolean authoritativeRouteNegotiated(ConnectionSession connection) {
		return connection != null
				&& connection.accepted()
				&& connection.mode() == RuntimeMode.FULL
				&& connection.supports(ActionCapability.SECONDARY_USE)
				&& connection.supports(ActionCapability.ACTION_AUTHORITY_SYNC);
	}

	static boolean eligible(
			ConnectionSession connection,
			ServerAccuracySession accuracy
	) {
		return authoritativeRouteNegotiated(connection) && accuracy != null;
	}

	private static void receive(
			SecondaryUseAttemptC2S request,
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
				|| !ServerPlayNetworking.canSend(
						player,
						SecondaryUseResultS2C.TYPE
				)) {
			return;
		}

		ServerSecondaryUseSession actions = context.packetContext().get(
				SESSION_KEY
		);
		if (actions == null) {
			actions = new ServerSecondaryUseSession();
			context.packetContext().set(SESSION_KEY, actions);
		}

		AimToken candidate = new AimToken(
				request.sessionSeed(),
				request.actionId(),
				request.moveSeq(),
				ActionKind.SECONDARY_USE,
				request.configRevision(),
				request.authorityEpoch()
		);
		ActionAdmission admission = accuracy.admitAction(candidate);
		if (admission.status() == ActionAdmissionStatus.REPLAY_CACHED) {
			SecondaryUseResultS2C replay = actions.cached(request)
					.map(SecondaryUseResultS2C::asReplay)
					.orElseGet(() -> SecondaryUseResultS2C.technical(
							request,
							ActionSettlementOutcome.REJECTED_SEQUENCE,
							accuracy.nextExpectedActionId()
					));
			send(player, replay);
			return;
		}
		if (admission.status() != ActionAdmissionStatus.ACCEPT_NEW) {
			send(player, SecondaryUseResultS2C.technical(
					request,
					admissionOutcome(admission.status()),
					accuracy.nextExpectedActionId()
			));
			return;
		}

		SecondaryUseResultS2C result;
		try {
			result = resolve(
					player,
					accuracy,
					admission.token().orElseThrow(),
					request
			);
		} catch (RuntimeException failure) {
			logFailure(player, request, failure);
			result = SecondaryUseResultS2C.technical(
					request,
					ActionSettlementOutcome.INTERNAL_ERROR,
					accuracy.nextExpectedActionId()
			);
		}
		actions.cache(result);
		send(player, result);
	}

	static ActionSettlementOutcome admissionOutcome(
			ActionAdmissionStatus status
	) {
		return switch (status) {
			case REJECT_AUTHORITY -> ActionSettlementOutcome.REJECTED_AUTHORITY;
			case REJECT_STALE, REJECT_GAP, REJECT_EXHAUSTED,
					REPLAY_CACHED -> ActionSettlementOutcome.REJECTED_SEQUENCE;
			case ACCEPT_NEW -> throw new IllegalArgumentException(
					"accepted admission has no rejection outcome"
			);
		};
	}

	private static SecondaryUseResultS2C resolve(
			ServerPlayer player,
			ServerAccuracySession accuracy,
			AimToken token,
			SecondaryUseAttemptC2S request
	) {
		if (!ordinaryRaySupported(player)) {
			return SecondaryUseResultS2C.technical(
					request,
					ActionSettlementOutcome.BYPASS,
					accuracy.nextExpectedActionId()
			);
		}

		ResolvedServerAim serverAim = ServerHiddenAimResolver.resolve(
				player,
				accuracy,
				token,
				accuracy.gameplayConfig().rightClickRandomizationEnabled()
		).orElse(null);
		if (serverAim == null) {
			return SecondaryUseResultS2C.technical(
					request,
					ActionSettlementOutcome.REJECTED_SNAPSHOT,
					accuracy.nextExpectedActionId()
			);
		}

		ResolvedAimOffset resolved = serverAim.aimOffset();
		AimRay ray = serverAim.ray();
		MinecraftRaycastResult hit = serverAim.hit();

		AimProbeHit fingerprint = hit.fingerprint();
		if (hit instanceof MinecraftRaycastResult.Miss) {
			return resolvedResult(
					request,
					accuracy,
					resolved,
					ray,
					fingerprint,
					Execution.rejected(ActionSettlementOutcome.REJECTED_MISS)
			);
		}
		if (fingerprint.kind() == AimProbeHitKind.BLOCK
				&& fingerprint.regionStatus() == AimProbeRegionStatus.OUTSIDE) {
			return resolvedResult(
					request,
					accuracy,
					resolved,
					ray,
					fingerprint,
					Execution.rejected(ActionSettlementOutcome.REJECTED_REGION)
			);
		}

		Execution execution = execute(player, hit);
		return resolvedResult(
				request,
				accuracy,
				resolved,
				ray,
				fingerprint,
				execution
		);
	}

	private static Execution execute(
			ServerPlayer player,
			MinecraftRaycastResult hit
	) {
		if (hit instanceof MinecraftRaycastResult.EntityHit entityHit
				&& !player.level().getWorldBorder().isWithinBounds(
						entityHit.rawHit().getEntity().blockPosition()
				)) {
			return Execution.rejected(ActionSettlementOutcome.REJECTED_ACTION);
		}
		player.resetLastActionTime();
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack stack = player.getItemInHand(hand);
			if (!stack.isItemEnabled(player.level().enabledFeatures())) {
				return Execution.rejected(ActionSettlementOutcome.REJECTED_ACTION);
			}

			if (hit instanceof MinecraftRaycastResult.EntityHit entityHit) {
				InteractionResult result = interactEntity(
						player,
						hand,
						stack,
						entityHit.rawHit()
				);
				if (result instanceof InteractionResult.Success success) {
					return accepted(player, hand, ActionExecutionBranch.ENTITY, success);
				}
			} else if (hit instanceof MinecraftRaycastResult.BlockHit blockHit) {
				InteractionResult result = interactBlock(
						player,
						hand,
						stack,
						blockHit.rawHit()
				);
				if (result instanceof InteractionResult.Success success) {
					return accepted(player, hand, ActionExecutionBranch.BLOCK, success);
				}
				if (result instanceof InteractionResult.Fail) {
					return Execution.rejected(
							ActionSettlementOutcome.REJECTED_ACTION
					);
				}
			}

			if (!stack.isEmpty()) {
				InteractionResult result = player.gameMode.useItem(
						player,
						player.level(),
						stack,
						hand
				);
				if (result instanceof InteractionResult.Success success) {
					return accepted(player, hand, ActionExecutionBranch.ITEM, success);
				}
			}
		}
		return Execution.rejected(ActionSettlementOutcome.REJECTED_ACTION);
	}

	private static InteractionResult interactEntity(
			ServerPlayer player,
			InteractionHand hand,
			ItemStack stack,
			EntityHitResult hit
	) {
		ServerLevel level = player.level();
		Entity entity = hit.getEntity();
		if (entity.isRemoved()
				|| !level.getWorldBorder().isWithinBounds(entity.blockPosition())
				|| !player.isWithinEntityInteractionRange(entity, 0.0)) {
			return InteractionResult.FAIL;
		}

		InteractionResult callbackResult = UseEntityCallback.EVENT.invoker().interact(
				player,
				level,
				hand,
				entity,
				hit
		);
		if (callbackResult != InteractionResult.PASS) {
			return callbackResult;
		}

		ItemStack usedStack = stack.copy();
		Vec3 relativeLocation = hit.getLocation().subtract(
				entity.getX(),
				entity.getY(),
				entity.getZ()
		);
		InteractionResult result = player.interactOn(
				entity,
				hand,
				relativeLocation
		);
		if (result instanceof InteractionResult.Success success) {
			CriteriaTriggers.PLAYER_INTERACTED_WITH_ENTITY.trigger(
					player,
					success.wasItemInteraction() ? usedStack : ItemStack.EMPTY,
					entity
			);
		}
		return result;
	}

	private static InteractionResult interactBlock(
			ServerPlayer player,
			InteractionHand hand,
			ItemStack stack,
			BlockHitResult hit
	) {
		ServerLevel level = player.level();
		BlockPos position = hit.getBlockPos();
		if (hit.isWorldBorderHit()
				|| !level.getWorldBorder().isWithinBounds(position)
				|| !player.isWithinBlockInteractionRange(position, 1.0)) {
			return InteractionResult.FAIL;
		}

		Vec3 fromCenter = hit.getLocation().subtract(Vec3.atCenterOf(position));
		if (Math.abs(fromCenter.x()) >= HIT_LOCATION_LIMIT
				|| Math.abs(fromCenter.y()) >= HIT_LOCATION_LIMIT
				|| Math.abs(fromCenter.z()) >= HIT_LOCATION_LIMIT) {
			return InteractionResult.FAIL;
		}

		Direction direction = hit.getDirection();
		InteractionResult result = InteractionResult.FAIL;
		try {
			int maxY = level.getMaxY();
			int minY = level.getMinY();
			if (position.getY() > maxY) {
				player.sendBuildLimitMessage(true, maxY);
			} else if (position.getY() < minY) {
				player.sendBuildLimitMessage(false, minY);
			} else if (level.getServer().isUnderSpawnProtection(
					level,
					position,
					player
			)) {
				player.sendSpawnProtectionMessage(position);
			} else if (!level.mayInteract(player, position)) {
				player.sendBuildLimitMessage(true, maxY);
			} else {
				result = player.gameMode.useItemOn(
						player,
						level,
						stack,
						hand,
						hit
				);
				if (result.consumesAction()) {
					CriteriaTriggers.ANY_BLOCK_USE.trigger(
							player,
							position,
							stack
					);
				}
			}
			return result;
		} finally {
			player.connection.send(new ClientboundBlockUpdatePacket(level, position));
			player.connection.send(new ClientboundBlockUpdatePacket(
					level,
					position.relative(direction)
			));
		}
	}

	private static Execution accepted(
			ServerPlayer player,
			InteractionHand hand,
			ActionExecutionBranch branch,
			InteractionResult.Success success
	) {
		if (success.swingSource() == InteractionResult.SwingSource.SERVER) {
			player.swing(hand, true);
		} else if (success.swingSource() == InteractionResult.SwingSource.CLIENT) {
			// The custom client settlement animates the local player without
			// sending a vanilla swing packet; broadcast to other viewers here.
			player.swing(hand, false);
		}
		return new Execution(
				ActionSettlementOutcome.AIM_ACCEPTED,
				toExecutionHand(hand),
				branch,
				success.swingSource() == InteractionResult.SwingSource.CLIENT
		);
	}

	private static SecondaryUseResultS2C resolvedResult(
			SecondaryUseAttemptC2S request,
			ServerAccuracySession accuracy,
			ResolvedAimOffset resolved,
			AimRay ray,
			AimProbeHit hit,
			Execution execution
	) {
		SpreadSample offset = resolved.relativeOffset();
		Direction3 direction = ray.direction();
		return new SecondaryUseResultS2C(
				request.actionId(),
				request.moveSeq(),
				request.configRevision(),
				request.authorityEpoch(),
				execution.outcome(),
				false,
				accuracy.nextExpectedActionId(),
				execution.hand(),
				execution.branch(),
				execution.clientSwing(),
				offset.offsetX(),
				offset.offsetY(),
				direction.x(),
				direction.y(),
				direction.z(),
				hit
		);
	}

	private static boolean ordinaryRaySupported(ServerPlayer player) {
		return SecondaryUsePolicy.shouldTakeOver(player);
	}

	private static ActionExecutionHand toExecutionHand(InteractionHand hand) {
		return switch (hand) {
			case MAIN_HAND -> ActionExecutionHand.MAIN_HAND;
			case OFF_HAND -> ActionExecutionHand.OFF_HAND;
		};
	}

	private static void send(
			ServerPlayer player,
			SecondaryUseResultS2C result
	) {
		if (ServerPlayNetworking.canSend(player, SecondaryUseResultS2C.TYPE)) {
			ServerPlayNetworking.send(player, result);
		}
	}

	private static PacketContext packetContext(
			ServerGamePacketListenerImpl listener
	) {
		return ((PacketContextProvider) listener).getPacketContext();
	}

	private static synchronized void logFailure(
			ServerPlayer player,
			SecondaryUseAttemptC2S request,
			RuntimeException failure
	) {
		long now = System.nanoTime();
		if (now < nextErrorLogNanos) {
			return;
		}
		nextErrorLogNanos = now + ERROR_LOG_INTERVAL_NANOS;
		MyGo.LOGGER.warn(
				"MyGO secondary use {} for {} failed closed",
				request.actionId(),
				player.getGameProfile().name(),
				failure
		);
	}

	private record Execution(
			ActionSettlementOutcome outcome,
			ActionExecutionHand hand,
			ActionExecutionBranch branch,
			boolean clientSwing
	) {
		private static Execution rejected(ActionSettlementOutcome outcome) {
			return new Execution(
					outcome,
					ActionExecutionHand.NONE,
					ActionExecutionBranch.NONE,
					false
			);
		}
	}
}
