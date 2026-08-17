package dev.reasonix.mygo.client;

import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ReleaseUseItemClassifier;
import dev.reasonix.mygo.protocol.ReleaseUseKind;
import dev.reasonix.mygo.protocol.RuntimeMode;
import net.minecraft.world.entity.player.Player;

import java.util.Objects;

/** Conservative release policy for supported vanilla release items. */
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
		return shouldTakeOverShape(
						ReleaseUseItemClassifier.classify(checkedPlayer),
						checkedPlayer.isSpectator(),
						checkedRuntime.mode(),
						checkedRuntime.authorityReady(),
						checkedRuntime.fullCapability(ActionCapability.RELEASE_USE),
						checkedRuntime.fullCapability(ActionCapability.ACTION_AUTHORITY_SYNC),
						checkedRuntime.fullCapability(ActionCapability.TRIDENT_RELEASE)
				);
	}

	static boolean shouldTakeOverShape(
			ReleaseUseKind kind,
			boolean spectator,
			RuntimeMode mode,
			boolean authorityReady,
			boolean releaseUseCapability,
			boolean authoritySyncCapability,
			boolean tridentReleaseCapability
	) {
		return !spectator
				&& Objects.requireNonNull(kind, "kind") != ReleaseUseKind.BYPASS
				&& Objects.requireNonNull(mode, "mode") == RuntimeMode.FULL
				&& authorityReady
				&& releaseUseCapability
				&& authoritySyncCapability
				&& (kind != ReleaseUseKind.TRIDENT_THROW || tridentReleaseCapability);
	}
}
