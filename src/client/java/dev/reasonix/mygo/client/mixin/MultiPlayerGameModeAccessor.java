package dev.reasonix.mygo.client.mixin;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Narrow access to vanilla mining identity and its post-break retry delay. */
@Mixin(MultiPlayerGameMode.class)
public interface MultiPlayerGameModeAccessor {
	@Accessor("destroyDelay")
	int mygo$getDestroyDelay();

	@Accessor("destroyDelay")
	void mygo$setDestroyDelay(int destroyDelay);

	@Accessor("destroyBlockPos")
	BlockPos mygo$getDestroyBlockPos();
}
