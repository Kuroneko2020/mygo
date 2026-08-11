package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.accuracy.AccuracyProfile;
import dev.reasonix.mygo.accuracy.CounterStopSoundSample;
import dev.reasonix.mygo.accuracy.CounterStopSuccess;
import dev.reasonix.mygo.accuracy.CounterStopSuccessDetector;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.SupportKind;
import dev.reasonix.mygo.protocol.payload.CounterStopSuccessS2C;
import dev.reasonix.mygo.support.EntitySupportClassifier;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.fabricmc.fabric.api.networking.v1.context.PacketContextProvider;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import java.util.Objects;
import java.util.Optional;

/** Server-authoritative counter-stop success sampler and event sender. */
public final class MyGoServerCounterStopSoundRuntime {
	private static final double INPUT_EPSILON = 1.0e-4;
	private static final double VANILLA_GROUND_DRAG = 0.91;
	private static final long ERROR_LOG_INTERVAL_NANOS = 10_000_000_000L;
	private static final PacketContext.Key<RuntimeSession> SESSION_KEY =
			PacketContext.key(MyGo.id("server_counter_stop_sound_runtime"));

	private static volatile boolean registered;
	private static long nextErrorLogNanos;

	private MyGoServerCounterStopSoundRuntime() {
	}

	/** Registers only lifecycle hooks; canonical sampling remains accuracy-owned. */
	public static synchronized void register() {
		if (registered) {
			return;
		}
		ServerPlayConnectionEvents.DISCONNECT.register(
				(listener, server) -> clearForDisconnect(listener)
		);
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register(
				(player, origin, destination) -> invalidateForAuthorityBoundary(
						player.connection
				)
		);
		ServerPlayerEvents.AFTER_RESPAWN.register(
				(oldPlayer, newPlayer, alive) -> invalidateForAuthorityBoundary(
						newPlayer.connection
				)
		);
		registered = true;
	}

	/** Called once from the canonical END_SERVER_TICK accuracy observation. */
	static void observe(
			ServerPlayer player,
			ServerAccuracySession accuracy,
			AuthoritativeMovementSample movement
	) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(accuracy, "accuracy");
		Objects.requireNonNull(movement, "movement");
		PacketContext context = packetContext(player.connection);
		ConnectionSession connection = context.get(MyGoProtocol.SESSION_KEY);
		boolean channelAvailable = ServerPlayNetworking.canSend(
				player,
				CounterStopSuccessS2C.TYPE
		);
		if (!eventRouteAvailable(connection, channelAvailable)) {
			context.set(SESSION_KEY, null);
			return;
		}

		RuntimeSession runtime = context.get(SESSION_KEY);
		if (runtime == null) {
			runtime = new RuntimeSession();
			context.set(SESSION_KEY, runtime);
		}
		try {
			CounterStopSoundSample sample = captureSample(player, movement);
			runtime.observe(
					sample,
					accuracy.gameplayConfig().accuracy(),
					accuracy.configRevision(),
					accuracy.authorityEpoch()
			).ifPresent(event -> ServerPlayNetworking.send(player, event));
		} catch (RuntimeException failure) {
			runtime.invalidateForAuthorityBoundary();
			logFailure(player, failure);
		}
	}

	public static void invalidateForAuthorityBoundary(
			ServerGamePacketListenerImpl listener
	) {
		Objects.requireNonNull(listener, "listener");
		RuntimeSession runtime = packetContext(listener).get(SESSION_KEY);
		if (runtime != null) {
			runtime.invalidateForAuthorityBoundary();
		}
	}

	public static void clearForDisconnect(ServerGamePacketListenerImpl listener) {
		Objects.requireNonNull(listener, "listener");
		PacketContext context = packetContext(listener);
		RuntimeSession runtime = context.get(SESSION_KEY);
		if (runtime != null) {
			runtime.invalidateForAuthorityBoundary();
		}
		context.set(SESSION_KEY, null);
	}

	static boolean eventRouteAvailable(
			ConnectionSession connection,
			boolean channelAvailable
	) {
		return channelAvailable
				&& connection != null
				&& connection.accepted()
				&& connection.mode() == RuntimeMode.FULL
				&& connection.supports(ActionCapability.COUNTER_STOP_SOUND);
	}

	private static CounterStopSoundSample captureSample(
			ServerPlayer player,
			AuthoritativeMovementSample movement
	) {
		boolean horizontalCollision = player.horizontalCollision
				|| EntitySupportClassifier.hasHorizontalAxisCollision(
						player,
						movement.processedInputX(),
						movement.processedInputZ()
				);
		boolean externalImpulse = player.hurtMarked || player.hurtTime > 0;
		double blockFriction = player.level().getBlockState(
				player.getBlockPosBelowThatAffectsMyMovement()
		).getBlock().getFriction();
		boolean additionalEligibility = !player.onClimbable()
				&& !player.isFallFlying()
				&& !player.isSwimming();
		return toSoundSample(
				movement,
				horizontalCollision,
				externalImpulse,
				blockFriction,
				additionalEligibility
		);
	}

	static CounterStopSoundSample toSoundSample(
			AuthoritativeMovementSample movement,
			boolean horizontalCollision,
			boolean externalImpulse,
			double blockFriction
	) {
		return toSoundSample(
				movement,
				horizontalCollision,
				externalImpulse,
				blockFriction,
				true
		);
	}

	private static CounterStopSoundSample toSoundSample(
			AuthoritativeMovementSample movement,
			boolean horizontalCollision,
			boolean externalImpulse,
			double blockFriction,
			boolean additionalEligibility
	) {
		Objects.requireNonNull(movement, "movement");
		boolean eligible = additionalEligibility
				&& movement.counterStopEligible()
				&& !movement.airborne()
				&& !movement.mounted()
				&& !movement.movingSlowly()
				&& movement.supportKind() == SupportKind.SOLID_GROUND;
		boolean selfPropelled = eligible
				&& Math.hypot(
						movement.processedInputX(),
						movement.processedInputZ()
				) > INPUT_EPSILON;
		return new CounterStopSoundSample(
				movement.serverTick(),
				movement.appliedMovementX(),
				movement.appliedMovementZ(),
				movement.processedInputX(),
				movement.processedInputZ(),
				eligible,
				selfPropelled,
				horizontalCollision,
				externalImpulse,
				groundFrictionMultiplier(blockFriction)
		);
	}

	static double groundFrictionMultiplier(double blockFriction) {
		return blockFriction * VANILLA_GROUND_DRAG;
	}

	private static PacketContext packetContext(ServerGamePacketListenerImpl listener) {
		return ((PacketContextProvider) listener).getPacketContext();
	}

	private static synchronized void logFailure(
			ServerPlayer player,
			RuntimeException failure
	) {
		long now = System.nanoTime();
		if (now < nextErrorLogNanos) {
			return;
		}
		nextErrorLogNanos = now + ERROR_LOG_INTERVAL_NANOS;
		MyGo.LOGGER.warn(
				"MyGO counter-stop sound sample for {} failed closed",
				player.getGameProfile().name(),
				failure
		);
	}

	static final class RuntimeSession {
		private final CounterStopSuccessDetector detector =
				new CounterStopSuccessDetector();
		private long configRevision;
		private long authorityEpoch;
		private long nextSuccessSequence;
		private long lastServerTick = -1L;

		synchronized Optional<CounterStopSuccessS2C> observe(
				CounterStopSoundSample sample,
				AccuracyProfile profile,
				long candidateConfigRevision,
				long candidateAuthorityEpoch
		) {
			Objects.requireNonNull(sample, "sample");
			Objects.requireNonNull(profile, "profile");
			if (candidateConfigRevision <= 0L || candidateAuthorityEpoch <= 0L) {
				throw new IllegalArgumentException("revision and epoch must be positive");
			}
			if (candidateConfigRevision != configRevision
					|| candidateAuthorityEpoch != authorityEpoch) {
				resetForAuthority(candidateConfigRevision, candidateAuthorityEpoch);
			}
			if (sample.serverTick() == lastServerTick) {
				return Optional.empty();
			}
			lastServerTick = sample.serverTick();
			if (detector.update(sample, profile) != CounterStopSuccess.SUCCESS) {
				return Optional.empty();
			}
			if (nextSuccessSequence == Long.MAX_VALUE) {
				throw new IllegalStateException("counter-stop success sequence exhausted");
			}
			return Optional.of(new CounterStopSuccessS2C(
					configRevision,
					authorityEpoch,
					nextSuccessSequence++
			));
		}

		synchronized void invalidateForAuthorityBoundary() {
			detector.reset();
			configRevision = 0L;
			authorityEpoch = 0L;
			nextSuccessSequence = 0L;
			lastServerTick = -1L;
		}

		private void resetForAuthority(
				long candidateConfigRevision,
				long candidateAuthorityEpoch
		) {
			detector.reset();
			configRevision = candidateConfigRevision;
			authorityEpoch = candidateAuthorityEpoch;
			nextSuccessSequence = 0L;
			lastServerTick = -1L;
		}
	}
}
