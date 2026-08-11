package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.SupportResolution;
import dev.reasonix.mygo.protocol.payload.AccuracySnapshotS2C;
import dev.reasonix.mygo.protocol.payload.AuthorityBoundaryS2C;
import dev.reasonix.mygo.protocol.payload.PrimaryActionResultS2C;
import dev.reasonix.mygo.protocol.payload.PrimaryMiningEndedS2C;
import dev.reasonix.mygo.protocol.payload.ReleaseUseResultS2C;
import dev.reasonix.mygo.protocol.payload.SecondaryUseResultS2C;
import dev.reasonix.mygo.support.EntitySupportClassifier;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.fabricmc.fabric.api.networking.v1.context.PacketContextProvider;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Non-destructive stage-5 server sampler. It records authoritative movement
 * snapshots per connection but does not intercept or alter any action.
 */
public final class MyGoServerAccuracyRuntime {
	private static boolean registered;
	private static final List<CustomPacketPayload.Type<?>> REQUIRED_FULL_PLAY_CHANNELS =
			List.of(
					AccuracySnapshotS2C.TYPE,
					AuthorityBoundaryS2C.TYPE,
					SecondaryUseResultS2C.TYPE,
					PrimaryActionResultS2C.TYPE,
					PrimaryMiningEndedS2C.TYPE,
					ReleaseUseResultS2C.TYPE
			);

	private MyGoServerAccuracyRuntime() {
	}

	public static synchronized void register() {
		if (registered) {
			return;
		}
		ServerPlayConnectionEvents.INIT.register(
				(listener, server) -> attachIfEligible(listener)
		);
		ServerPlayConnectionEvents.JOIN.register(
				(listener, sender, server) -> {
					if (validateRequiredPlayChannels(listener)) {
						attachIfEligible(listener);
					}
				}
		);
		ServerPlayConnectionEvents.DISCONNECT.register(
				(listener, server) -> clear(listener)
		);
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register(
				(player, origin, destination) -> invalidateAuthorityBoundary(
						player.connection,
						"level change"
				)
		);
		ServerPlayerEvents.AFTER_RESPAWN.register(
				(oldPlayer, newPlayer, alive) -> invalidateAuthorityBoundary(
						newPlayer.connection,
						"respawn"
				)
		);
		ServerTickEvents.END_SERVER_TICK.register(
				MyGoServerAccuracyRuntime::samplePlayers
		);
		registered = true;
	}

	private static boolean validateRequiredPlayChannels(
			ServerGamePacketListenerImpl listener
	) {
		ConnectionSession connection = packetContext(listener).get(
				MyGoProtocol.SESSION_KEY
		);
		if (connection == null
				|| !connection.accepted()
				|| connection.mode() != RuntimeMode.FULL) {
			return true;
		}
		ServerPlayer player = listener.getPlayer();
		boolean available = requiredFullPlayChannelsAvailable(
				type -> ServerPlayNetworking.canSend(player, type)
		);
		if (!available) {
			listener.disconnect(net.minecraft.network.chat.Component.literal(
					"MyGO gameplay requires all negotiated play channels."
			));
		}
		return available;
	}

	static boolean requiredFullPlayChannelsAvailable(
			Predicate<CustomPacketPayload.Type<?>> channelAvailable
	) {
		Predicate<CustomPacketPayload.Type<?>> checked = Objects.requireNonNull(
				channelAvailable,
				"channelAvailable"
		);
		for (CustomPacketPayload.Type<?> type : REQUIRED_FULL_PLAY_CHANNELS) {
			if (!checked.test(type)) {
				return false;
			}
		}
		return true;
	}

	private static void attachIfEligible(ServerGamePacketListenerImpl listener) {
		PacketContext context = packetContext(listener);
		if (context.get(MyGoProtocol.ACCURACY_SESSION_KEY) != null) {
			return;
		}
		ConnectionSession connection = context.get(MyGoProtocol.SESSION_KEY);
		if (connection == null
				|| !connection.accepted()
				|| connection.mode() != RuntimeMode.FULL) {
			context.set(MyGoProtocol.ACCURACY_SESSION_KEY, null);
			return;
		}
		context.set(
				MyGoProtocol.ACCURACY_SESSION_KEY,
				new ServerAccuracySession(connection)
		);
		MyGo.LOGGER.debug(
				"Started MyGO authoritative accuracy diagnostics for {}",
				listener.getPlayer().getGameProfile().name()
		);
	}

	private static void samplePlayers(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			samplePlayer(player);
		}
	}

	private static void samplePlayer(ServerPlayer player) {
		ServerGamePacketListenerImpl listener = player.connection;
		ServerAccuracySession session = packetContext(listener).get(
					MyGoProtocol.ACCURACY_SESSION_KEY
		);
		if (session == null) {
			return;
		}
		AuthoritativeMovementSample sample = captureSample(player);
		long authorityEpochBeforeSample = session.authorityEpoch();
		session.observe(sample).ifPresent(snapshot -> {
			if (ServerPlayNetworking.canSend(player, AccuracySnapshotS2C.TYPE)) {
				ServerPlayNetworking.send(
							player,
							new AccuracySnapshotS2C(snapshot)
				);
			}
		});
		if (session.authorityEpoch() != authorityEpochBeforeSample) {
			invalidateOwnedRuntimes(listener);
			sendAuthorityBoundary(player, session);
			MyGo.LOGGER.debug(
						"Invalidated MyGO authority for {} after sample discontinuity (epoch {})",
						player.getGameProfile().name(),
						session.authorityEpoch()
			);
		}
		MyGoServerCounterStopSoundRuntime.observe(player, session, sample);
	}

	/** Captures the movement/input state already accepted by vanilla. */
	public static AuthoritativeMovementSample captureSample(ServerPlayer player) {
		long serverTick = Integer.toUnsignedLong(player.level().getServer().getTickCount());
		Entity carrier = player.getRootVehicle();
		SupportResolution support = EntitySupportClassifier.classifyAuthoritative(
					player,
					carrier
		);
		Vec3 position = carrier.position();
		Vec3 appliedMovement = player.getKnownMovement();
		Vec3 processedInput = player.getLastClientMoveIntent();
		boolean counterStopEligible = carrier == player
					&& !support.airborne()
					&& !EntitySupportClassifier.hasHorizontalAxisCollision(
							player,
							processedInput.x,
							processedInput.z
					);
		return new AuthoritativeMovementSample(
					serverTick,
					player.level().dimension().identifier().toString(),
					player.getId(),
					carrier.getId(),
					position.x,
					position.y,
					position.z,
					appliedMovement.x,
					appliedMovement.y,
					appliedMovement.z,
					processedInput.x,
					processedInput.z,
					counterStopEligible,
					support.airborne(),
					carrier == player
							&& !support.airborne()
								&& (player.isCrouching() || player.isVisuallyCrawling()),
					support.kind()
			);
	}

	private static void clear(ServerGamePacketListenerImpl listener) {
		MyGoServerCounterStopSoundRuntime.clearForDisconnect(listener);
		PacketContext context = packetContext(listener);
		MyGoServerReleaseUseRuntime.clear(listener);
		context.set(MyGoProtocol.ACCURACY_SESSION_KEY, null);
		context.set(MyGoProtocol.AIM_PROBE_SESSION_KEY, null);
		context.set(MyGoProtocol.SESSION_KEY, null);
	}

	/** Called by the narrow server teleport/correction lifecycle mixin. */
	public static void invalidateForTeleport(ServerGamePacketListenerImpl listener) {
		invalidateAuthorityBoundary(listener, "teleport/correction");
	}

	private static void invalidateAuthorityBoundary(
			ServerGamePacketListenerImpl listener,
			String reason
	) {
		invalidateOwnedRuntimes(listener);
		ServerAccuracySession session = packetContext(listener).get(
				MyGoProtocol.ACCURACY_SESSION_KEY
		);
		if (session != null && session.invalidateAuthorityBoundary()) {
			ServerPlayer player = listener.getPlayer();
			sendAuthorityBoundary(player, session);
			MyGo.LOGGER.debug(
					"Invalidated MyGO authority for {} after {} (epoch {})",
					player.getGameProfile().name(),
					reason,
					session.authorityEpoch()
			);
		}
	}

	private static void invalidateOwnedRuntimes(
			ServerGamePacketListenerImpl listener
	) {
		new BoundaryHooks(
				() -> MyGoServerPrimaryActionRuntime.invalidateForAuthorityBoundary(listener),
				() -> MyGoServerReleaseUseRuntime.clear(listener),
				() -> MyGoServerCounterStopSoundRuntime.invalidateForAuthorityBoundary(listener)
		).invalidate();
	}

	private static void sendAuthorityBoundary(
			ServerPlayer player,
			ServerAccuracySession session
	) {
		if (ServerPlayNetworking.canSend(player, AuthorityBoundaryS2C.TYPE)) {
			ServerPlayNetworking.send(
					player,
					new AuthorityBoundaryS2C(
							session.configRevision(),
							session.authorityEpoch(),
							session.sessionSeed(),
							MyGoProtocol.INITIAL_ACTION_ID
					)
			);
		}
	}

	private static PacketContext packetContext(ServerGamePacketListenerImpl listener) {
		return ((PacketContextProvider) listener).getPacketContext();
	}

	record BoundaryHooks(
			Runnable primary,
			Runnable release,
			Runnable sound
	) {
		BoundaryHooks {
			Objects.requireNonNull(primary, "primary");
			Objects.requireNonNull(release, "release");
			Objects.requireNonNull(sound, "sound");
		}

		void invalidate() {
			primary.run();
			release.run();
			sound.run();
		}
	}
}
