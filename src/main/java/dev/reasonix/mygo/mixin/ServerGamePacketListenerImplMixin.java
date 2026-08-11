package dev.reasonix.mygo.mixin;

import dev.reasonix.mygo.protocol.server.MyGoServerAccuracyRuntime;
import dev.reasonix.mygo.protocol.server.MyGoServerPrimaryActionRuntime;
import dev.reasonix.mygo.protocol.server.MyGoServerReleaseUseRuntime;
import dev.reasonix.mygo.protocol.server.MyGoServerSecondaryUseRuntime;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

/** Invalidates old authority before vanilla sends a teleport or correction. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerGamePacketListenerImplMixin {
	@Unique
	private static final String MYGO_ENSURE_SERVER_THREAD =
			"Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread("
					+ "Lnet/minecraft/network/protocol/Packet;"
					+ "Lnet/minecraft/network/PacketListener;"
					+ "Lnet/minecraft/server/level/ServerLevel;)V";

	@Unique
	private boolean mygo$resendingAwaitingTeleport;

	@Inject(
			method = "handleAttack(Lnet/minecraft/network/protocol/game/ServerboundAttackPacket;)V",
			at = @At(
					value = "INVOKE",
					target = MYGO_ENSURE_SERVER_THREAD,
					shift = At.Shift.AFTER
			),
			cancellable = true,
			require = 1
	)
	private void mygo$suppressVanillaAttack(
			ServerboundAttackPacket packet,
			CallbackInfo callbackInfo
	) {
		if (MyGoServerPrimaryActionRuntime.shouldSuppressVanillaAttack(
				(ServerGamePacketListenerImpl) (Object) this
		)) {
			callbackInfo.cancel();
		}
	}

	@Inject(
			method = "handlePlayerAction(Lnet/minecraft/network/protocol/game/ServerboundPlayerActionPacket;)V",
			at = @At(
					value = "INVOKE",
					target = MYGO_ENSURE_SERVER_THREAD,
					shift = At.Shift.AFTER
			),
			cancellable = true,
			require = 1
	)
	private void mygo$guardVanillaMining(
			ServerboundPlayerActionPacket packet,
			CallbackInfo callbackInfo
	) {
		if (MyGoServerPrimaryActionRuntime.shouldSuppressRawMining(
				(ServerGamePacketListenerImpl) (Object) this,
				packet
		)) {
			callbackInfo.cancel();
		}
	}

	@Inject(
			method = "handlePlayerAction(Lnet/minecraft/network/protocol/game/ServerboundPlayerActionPacket;)V",
			at = @At(
					value = "INVOKE",
					target = MYGO_ENSURE_SERVER_THREAD,
					shift = At.Shift.AFTER
			),
			cancellable = true,
			require = 1
	)
	private void mygo$guardVanillaReleaseUse(
			ServerboundPlayerActionPacket packet,
			CallbackInfo callbackInfo
	) {
		if (MyGoServerReleaseUseRuntime.shouldSuppressRawRelease(
				(ServerGamePacketListenerImpl) (Object) this,
				packet
		)) {
			callbackInfo.cancel();
		}
	}

	@Inject(
			method = "handlePlayerAction(Lnet/minecraft/network/protocol/game/ServerboundPlayerActionPacket;)V",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;ackBlockChangesUpTo(I)V",
					shift = At.Shift.AFTER
			),
			require = 1
	)
	private void mygo$afterVanillaMining(
			ServerboundPlayerActionPacket packet,
			CallbackInfo callbackInfo
	) {
		MyGoServerPrimaryActionRuntime.afterRawMining(
				(ServerGamePacketListenerImpl) (Object) this,
				packet
		);
	}

	@Inject(
			method = "handleInteract(Lnet/minecraft/network/protocol/game/ServerboundInteractPacket;)V",
			at = @At(
					value = "INVOKE",
					target = MYGO_ENSURE_SERVER_THREAD,
					shift = At.Shift.AFTER
			),
			cancellable = true,
			require = 1
	)
	private void mygo$suppressVanillaEntityUse(
			ServerboundInteractPacket packet,
			CallbackInfo callbackInfo
	) {
		if (MyGoServerSecondaryUseRuntime.shouldSuppressVanilla(
				(ServerGamePacketListenerImpl) (Object) this
		)) {
			callbackInfo.cancel();
		}
	}

	@Inject(
			method = "handleUseItemOn(Lnet/minecraft/network/protocol/game/ServerboundUseItemOnPacket;)V",
			at = @At(
					value = "INVOKE",
					target = MYGO_ENSURE_SERVER_THREAD,
					shift = At.Shift.AFTER
			),
			cancellable = true,
			require = 1
	)
	private void mygo$suppressVanillaBlockUse(
			ServerboundUseItemOnPacket packet,
			CallbackInfo callbackInfo
	) {
		ServerGamePacketListenerImpl listener =
				(ServerGamePacketListenerImpl) (Object) this;
		if (MyGoServerSecondaryUseRuntime.shouldSuppressVanilla(listener)) {
			if (listener.hasClientLoaded()) {
				listener.ackBlockChangesUpTo(packet.getSequence());
			}
			callbackInfo.cancel();
		}
	}

	@Inject(
			method = "handleUseItem(Lnet/minecraft/network/protocol/game/ServerboundUseItemPacket;)V",
			at = @At(
					value = "INVOKE",
					target = MYGO_ENSURE_SERVER_THREAD,
					shift = At.Shift.AFTER
			),
			cancellable = true,
			require = 1
	)
	private void mygo$suppressVanillaItemUse(
			ServerboundUseItemPacket packet,
			CallbackInfo callbackInfo
	) {
		ServerGamePacketListenerImpl listener =
				(ServerGamePacketListenerImpl) (Object) this;
		if (MyGoServerSecondaryUseRuntime.shouldSuppressVanilla(listener)) {
			if (listener.hasClientLoaded()) {
				listener.ackBlockChangesUpTo(packet.getSequence());
			}
			callbackInfo.cancel();
		}
	}

	@Inject(
			method = "updateAwaitingTeleport()Z",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;teleport(DDDFF)V",
					shift = At.Shift.BEFORE
			)
	)
	private void mygo$markAwaitingTeleportResend(
			CallbackInfoReturnable<Boolean> callbackInfo
	) {
		mygo$resendingAwaitingTeleport = true;
	}

	@Inject(
			method = "updateAwaitingTeleport()Z",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;teleport(DDDFF)V",
					shift = At.Shift.AFTER
			)
	)
	private void mygo$finishAwaitingTeleportResend(
			CallbackInfoReturnable<Boolean> callbackInfo
	) {
		mygo$resendingAwaitingTeleport = false;
	}

	@Inject(
			method = "teleport(Lnet/minecraft/world/entity/PositionMoveRotation;Ljava/util/Set;)V",
			at = @At("HEAD")
	)
	private void mygo$invalidateAccuracyBoundary(
			PositionMoveRotation position,
			Set<Relative> relatives,
			CallbackInfo callbackInfo
	) {
		if (!mygo$resendingAwaitingTeleport) {
			MyGoServerAccuracyRuntime.invalidateForTeleport(
					(ServerGamePacketListenerImpl) (Object) this
			);
		}
	}
}
