package dev.reasonix.mygo.protocol;

import net.minecraft.world.item.BlockItem;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecondaryUsePolicyTest {
	@Test
	void exactPlainBlockShapeRejectsAttackRangeAndOtherRuntimeClasses() {
		assertTrue(SecondaryUsePolicy.supportedShape(BlockItem.class, false));
		assertFalse(SecondaryUsePolicy.supportedShape(BlockItem.class, true));
		assertFalse(SecondaryUsePolicy.supportedShape(Object.class, false));
	}
}
