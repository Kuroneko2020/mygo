package dev.reasonix.mygo.client;

import dev.reasonix.mygo.protocol.RuntimeMode;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Item;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReleaseUsePolicyTest {
	@Test
	void applyRequiresExactVanillaBowActiveFullReadyReleaseAuthority() {
		assertTrue(ReleaseUsePolicy.shouldTakeOverShape(
				BowItem.class, true, RuntimeMode.FULL, true, true, true
		));

		assertFalse(ReleaseUsePolicy.shouldTakeOverShape(
				CustomBow.class, true, RuntimeMode.FULL, true, true, true
		));
		assertFalse(ReleaseUsePolicy.shouldTakeOverShape(
				Item.class, true, RuntimeMode.FULL, true, true, true
		));
		assertFalse(ReleaseUsePolicy.shouldTakeOverShape(
				BowItem.class, false, RuntimeMode.FULL, true, true, true
		));
		assertFalse(ReleaseUsePolicy.shouldTakeOverShape(
				BowItem.class, true, RuntimeMode.VISUAL_ONLY, true, true, true
		));
		assertFalse(ReleaseUsePolicy.shouldTakeOverShape(
				BowItem.class, true, RuntimeMode.FULL, false, true, true
		));
		assertFalse(ReleaseUsePolicy.shouldTakeOverShape(
				BowItem.class, true, RuntimeMode.FULL, true, false, true
		));
		assertFalse(ReleaseUsePolicy.shouldTakeOverShape(
				BowItem.class, true, RuntimeMode.FULL, true, true, false
		));
	}

	private static final class CustomBow extends BowItem {
		private CustomBow() {
			super(new Item.Properties());
		}
	}
}
