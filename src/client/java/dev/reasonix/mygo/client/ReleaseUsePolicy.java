package dev.reasonix.mygo.client;

import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.RuntimeMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;

import java.util.Objects;

/** Conservative Stage 9B policy: only an actively used exact vanilla bow. */
public final class ReleaseUsePolicy {
	private ReleaseUsePolicy() {
	}

	public static boolean shouldTakeOver(
			Player player,
			ClientRuntimeState.Snapshot runtime
	) {
		Player checkedPlayer = Objects.requireNonNull(player, "player");
		ClientRuntimeState.Snapshot checkedRuntime = Objects.requireNonNull(
				runtime,
				"runtime"
		);
		return !checkedPlayer.isSpectator()
				&& shouldTakeOverShape(
						checkedPlayer.getUseItem().getItem().getClass(),
						checkedPlayer.isUsingItem(),
						checkedRuntime.mode(),
						checkedRuntime.authorityReady(),
						checkedRuntime.fullCapability(ActionCapability.RELEASE_USE),
						checkedRuntime.fullCapability(ActionCapability.ACTION_AUTHORITY_SYNC)
				);
	}

	static boolean shouldTakeOverShape(
			Class<?> runtimeItemClass,
			boolean usingItem,
			RuntimeMode mode,
			boolean authorityReady,
			boolean releaseUseCapability,
			boolean authoritySyncCapability
	) {
		return Objects.requireNonNull(runtimeItemClass, "runtimeItemClass") == BowItem.class
				&& usingItem
				&& Objects.requireNonNull(mode, "mode") == RuntimeMode.FULL
				&& authorityReady
				&& releaseUseCapability
				&& authoritySyncCapability;
	}
}
