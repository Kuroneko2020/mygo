package dev.reasonix.mygo.protocol;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.Objects;

/** Conservative ordinary single-target left-click policy shared by both sides. */
public final class PrimaryActionPolicy {
	private PrimaryActionPolicy() {
	}

	public static boolean shouldTakeOver(Player player) {
		Objects.requireNonNull(player, "player");
		return !player.isSpectator() && supported(player.getMainHandItem());
	}

	public static boolean supported(ItemStack stack) {
		Objects.requireNonNull(stack, "stack");
		return supportedShape(
				stack.has(DataComponents.PIERCING_WEAPON),
				stack.get(DataComponents.ATTACK_RANGE) != null
		);
	}

	static boolean supportedShape(boolean hasPiercingWeapon, boolean hasAttackRange) {
		return !hasPiercingWeapon && !hasAttackRange;
	}
}
