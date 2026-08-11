package dev.reasonix.mygo.client.mixin;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MultiPlayerGameModeAccessorTest {
	@Test
	void exposesOnlyTheDestroyDelaySetterAndCurrentDestroyTargetReader() throws Exception {
		assertEquals(
				void.class,
				MultiPlayerGameModeAccessor.class
						.getDeclaredMethod("mygo$setDestroyDelay", int.class)
						.getReturnType()
		);
		assertEquals(
				BlockPos.class,
				MultiPlayerGameModeAccessor.class
						.getDeclaredMethod("mygo$getDestroyBlockPos")
						.getReturnType()
		);
	}
}
