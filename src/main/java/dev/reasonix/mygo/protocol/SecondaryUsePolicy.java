package dev.reasonix.mygo.protocol;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

import java.util.Objects;

/** Conservative first-stage policy shared by the client router and server executor. */
public final class SecondaryUsePolicy {
	private SecondaryUsePolicy() {
	}

	public static boolean shouldTakeOver(Player player) {
		Objects.requireNonNull(player, "player");
		return !player.isSpectator()
				&& supported(player.getMainHandItem())
				&& supported(player.getOffhandItem());
	}

	public static boolean supported(ItemStack stack) {
		Objects.requireNonNull(stack, "stack");
		// Subclasses may implement water placement, multi-step targeting, or
		// mod-specific use behavior. Stage 7A takes only the plain vanilla
		// BlockItem contract; every adapter-shaped subclass stays BYPASS.
		if (stack.isEmpty()) {
			return true;
		}
		return supportedShape(
				stack.getItem().getClass(),
				stack.get(DataComponents.ATTACK_RANGE) != null
		);
	}

	static boolean supportedShape(Class<?> runtimeItemClass, boolean hasAttackRange) {
		return Objects.requireNonNull(runtimeItemClass, "runtimeItemClass")
				== BlockItem.class
				&& !hasAttackRange;
	}
}
