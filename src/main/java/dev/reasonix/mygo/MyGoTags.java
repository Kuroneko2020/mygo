package dev.reasonix.mygo;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

public final class MyGoTags {
	public static final TagKey<Block> VEHICLE_SUPPORT = TagKey.create(
			Registries.BLOCK,
			MyGo.id("vehicle_support")
	);
	public static final TagKey<Item> RANGED_AIM_ITEMS = TagKey.create(
			Registries.ITEM,
			MyGo.id("ranged_aim_items")
	);

	private MyGoTags() {
	}
}
