package dev.reasonix.mygo.protocol;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import java.util.Objects;

public final class ReleaseUseItemClassifier {
	private ReleaseUseItemClassifier() {
	}

	public static ReleaseUseKind classify(LivingEntity user) {
		LivingEntity checked = Objects.requireNonNull(user, "user");
		ItemStack stack = checked.getUseItem();
		Class<?> itemClass = stack.getItem().getClass();
		boolean usingItem = checked.isUsingItem();
		boolean hasSpinEffect = usingItem && itemClass == TridentItem.class
				&& EnchantmentHelper.has(
						stack,
						EnchantmentEffectComponents.TRIDENT_SPIN_ATTACK_STRENGTH
				);
		return classifyShape(itemClass, usingItem, hasSpinEffect);
	}

	static ReleaseUseKind classifyShape(
			Class<?> itemClass,
			boolean using,
			boolean hasSpinEffect
	) {
		Class<?> checked = Objects.requireNonNull(itemClass, "runtimeItemClass");
		if (!using) return ReleaseUseKind.BYPASS;
		if (checked == BowItem.class) return ReleaseUseKind.BOW;
		if (checked != TridentItem.class || hasSpinEffect) {
			return ReleaseUseKind.BYPASS;
		}
		return ReleaseUseKind.TRIDENT_THROW;
	}
}
