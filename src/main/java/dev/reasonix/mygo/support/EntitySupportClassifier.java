package dev.reasonix.mygo.support;

import dev.reasonix.mygo.MyGoTags;
import dev.reasonix.mygo.protocol.SupportFacts;
import dev.reasonix.mygo.protocol.SupportResolution;
import dev.reasonix.mygo.protocol.SupportResolver;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.phys.AABB;

/** Minecraft adapter that supplies physical support facts to the pure resolver. */
public final class EntitySupportClassifier {
	private static final double SUPPORT_EPSILON = 1.0e-3;
	private static final double INPUT_EPSILON = 1.0e-4;

	private EntitySupportClassifier() {
	}

	/** Client prediction may use the locally reported grounded flag. */
	public static SupportResolution classify(Player player, Entity carrier) {
		return classify(player, carrier, true);
	}

	/** Server gameplay uses only world collision/support facts, never client ground flags. */
	public static SupportResolution classifyAuthoritative(Player player, Entity carrier) {
		return classify(player, carrier, false);
	}

	/** Conservative server-world probe on both sides of the processed input axis. */
	public static boolean hasHorizontalAxisCollision(
			Entity entity,
			double inputX,
			double inputZ
	) {
		double length = Math.hypot(inputX, inputZ);
		if (length <= INPUT_EPSILON) {
			return false;
		}
		double offsetX = inputX / length * SUPPORT_EPSILON;
		double offsetZ = inputZ / length * SUPPORT_EPSILON;
		AABB box = entity.getBoundingBox();
		return !entity.level().noCollision(entity, box.move(offsetX, 0.0, offsetZ))
				|| !entity.level().noCollision(entity, box.move(-offsetX, 0.0, -offsetZ));
	}

	private static SupportResolution classify(
			Player player,
			Entity carrier,
			boolean acceptReportedGround
	) {
		boolean mounted = carrier != player;
		SupportFacts facts = new SupportFacts(
				mounted,
				(acceptReportedGround && carrier.onGround())
						|| hasCollisionSupportDirectlyBelow(carrier),
				!mounted && player.onClimbable(),
				carrier.isInLiquid(),
				mounted
						&& carrier instanceof AbstractMinecart minecart
						&& minecart.isOnRails(),
				mounted && hasTaggedSupportDirectlyBelow(carrier),
				!mounted && player.isFallFlying()
		);
		return SupportResolver.resolve(facts);
	}

	private static boolean hasCollisionSupportDirectlyBelow(Entity carrier) {
		AABB box = carrier.getBoundingBox();
		AABB supportProbe = new AABB(
				box.minX + SUPPORT_EPSILON,
				box.minY - SUPPORT_EPSILON,
				box.minZ + SUPPORT_EPSILON,
				box.maxX - SUPPORT_EPSILON,
				box.minY,
				box.maxZ - SUPPORT_EPSILON
		);
		return !carrier.level().noBlockCollision(carrier, supportProbe);
	}

	private static boolean hasTaggedSupportDirectlyBelow(Entity carrier) {
		AABB box = carrier.getBoundingBox();
		int minimumX = floor(box.minX);
		int maximumX = floor(box.maxX - SUPPORT_EPSILON);
		int minimumZ = floor(box.minZ);
		int maximumZ = floor(box.maxZ - SUPPORT_EPSILON);
		int supportY = floor(box.minY - SUPPORT_EPSILON);

		for (int x = minimumX; x <= maximumX; x++) {
			for (int z = minimumZ; z <= maximumZ; z++) {
				BlockPos position = new BlockPos(x, supportY, z);
				if (carrier.level().getBlockState(position).is(MyGoTags.VEHICLE_SUPPORT)) {
					return true;
				}
			}
		}
		return false;
	}

	private static int floor(double value) {
		return (int) Math.floor(value);
	}
}
