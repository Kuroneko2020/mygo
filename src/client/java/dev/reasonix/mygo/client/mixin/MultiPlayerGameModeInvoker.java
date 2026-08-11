package dev.reasonix.mygo.client.mixin;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Preserves vanilla selected-slot ordering before the custom whole-click packet. */
@Mixin(MultiPlayerGameMode.class)
public interface MultiPlayerGameModeInvoker {
	@Invoker("ensureHasSentCarriedItem")
	void mygo$ensureHasSentCarriedItem();
}
