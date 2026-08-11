package dev.reasonix.mygo.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Narrow view of vanilla's authoritative block-breaking lifecycle.
 *
 * <p>Stage 8 uses these fields only to reconcile a permitted
 * {@code START_DESTROY_BLOCK} after vanilla and Fabric callbacks have run.
 * The sole mutator cancels an exact delayed target because vanilla ABORT does
 * not clear that state.</p>
 */
@Mixin(ServerPlayerGameMode.class)
public interface ServerPlayerGameModeAccessor {
	@Accessor("isDestroyingBlock")
	boolean mygo$isDestroyingBlock();

	@Accessor("destroyPos")
	BlockPos mygo$getDestroyPos();

	@Accessor("hasDelayedDestroy")
	boolean mygo$hasDelayedDestroy();

	@Accessor("hasDelayedDestroy")
	void mygo$setHasDelayedDestroy(boolean hasDelayedDestroy);

	@Accessor("delayedDestroyPos")
	BlockPos mygo$getDelayedDestroyPos();
}
