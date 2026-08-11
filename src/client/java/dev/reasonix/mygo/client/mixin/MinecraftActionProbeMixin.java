package dev.reasonix.mygo.client.mixin;

import dev.reasonix.mygo.client.MyGoClient;
import dev.reasonix.mygo.protocol.ActionKind;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Routes supported primary/secondary actions after vanilla's common eligibility
 * checks but before center-hit classification, while unsupported actions remain
 * available to the non-cancelling diagnostic path.
 */
@Mixin(Minecraft.class)
abstract class MinecraftActionProbeMixin {
	@Inject(
			method = "startAttack()Z",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/world/item/ItemStack;get(Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;",
					ordinal = 0
			),
			cancellable = true,
			require = 1
	)
	private void mygo$observePrimaryAction(CallbackInfoReturnable<Boolean> cir) {
		if (MyGoClient.routePrimaryStart()) {
			cir.setReturnValue(true);
			return;
		}
		MyGoClient.observeAimProbe(ActionKind.PRIMARY_ACTION);
	}

	@Inject(
			method = "continueAttack(Z)V",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/player/LocalPlayer;getItemInHand(Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/item/ItemStack;",
					ordinal = 0
			),
			cancellable = true,
			require = 1
	)
	private void mygo$routePrimaryContinuation(boolean down, CallbackInfo ci) {
		if (MyGoClient.routePrimaryContinue(down)) {
			ci.cancel();
		}
	}

	@Inject(
			method = "startUseItem()V",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/world/InteractionHand;values()[Lnet/minecraft/world/InteractionHand;",
					ordinal = 0
			),
			cancellable = true,
			require = 1
	)
	private void mygo$observeSecondaryUse(CallbackInfo ci) {
		if (MyGoClient.routeSecondaryUse()) {
			ci.cancel();
			return;
		}
		MyGoClient.observeAimProbe(ActionKind.SECONDARY_USE);
	}
}
