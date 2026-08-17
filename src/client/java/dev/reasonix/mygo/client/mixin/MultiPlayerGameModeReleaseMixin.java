package dev.reasonix.mygo.client.mixin;

import dev.reasonix.mygo.client.MyGoClient;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Routes supported vanilla release after carried-slot sync and before raw send. */
@Mixin(MultiPlayerGameMode.class)
abstract class MultiPlayerGameModeReleaseMixin {
	@Inject(
			method = "releaseUsingItem(Lnet/minecraft/world/entity/player/Player;)V",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;"
							+ "send(Lnet/minecraft/network/protocol/Packet;)V"
			),
			cancellable = true,
			require = 1
	)
	private void mygo$routeReleaseUse(Player player, CallbackInfo callbackInfo) {
		if (MyGoClient.routeReleaseUse(player)) {
			callbackInfo.cancel();
		}
	}
}
