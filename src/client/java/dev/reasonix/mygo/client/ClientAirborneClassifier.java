package dev.reasonix.mygo.client;

import dev.reasonix.mygo.support.EntitySupportClassifier;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;

final class ClientAirborneClassifier {
	private ClientAirborneClassifier() {
	}

	static boolean isAirborne(LocalPlayer player, Entity carrier) {
		return EntitySupportClassifier.classify(player, carrier).airborne();
	}
}
