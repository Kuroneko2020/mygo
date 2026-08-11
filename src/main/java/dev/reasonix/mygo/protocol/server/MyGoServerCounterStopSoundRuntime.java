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
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attributes;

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
		observeSafely(
				runtime,
				new ServerPlayerPhysicsView(player),
				accuracy,
				movement,
				event -> ServerPlayNetworking.send(player, event)
		).ifPresent(failure -> logFailure(player, failure));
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

	static CounterStopSoundSample captureSample(
			PlayerPhysicsView physics,
			AuthoritativeMovementSample movement,
			boolean accuracyPhysicsReady
	) {
		Objects.requireNonNull(physics, "physics");
		Objects.requireNonNull(movement, "movement");
		boolean horizontalCollision = physics.horizontalCollision()
				|| physics.horizontalAxisCollision(
						movement.processedInputX(),
						movement.processedInputZ()
				);
		boolean externalImpulse = externalImpulseObserved(
				physics.hurtMarked(),
				physics.hurtTime(),
				physics.postImpulseGraceTime()
		);
		return toSoundSampleWithMultiplier(
				movement,
				horizontalCollision,
				externalImpulse,
				groundFrictionMultiplier(
						physics.blockFriction(),
						physics.frictionModifier(),
						physics.airDragModifier()
				),
				physics.additionalEligibility() && accuracyPhysicsReady
		);
	}

	static Optional<RuntimeException> observeSafely(
			RuntimeSession runtime,
			PlayerPhysicsView physics,
			ServerAccuracySession accuracy,
			AuthoritativeMovementSample movement,
			EventSender sender
	) {
		Objects.requireNonNull(runtime, "runtime");
		Objects.requireNonNull(physics, "physics");
		Objects.requireNonNull(accuracy, "accuracy");
		Objects.requireNonNull(movement, "movement");
		Objects.requireNonNull(sender, "sender");
		try {
			CounterStopSoundSample sample = captureSample(
					physics,
					movement,
					accuracy.counterStopSoundPhysicsReady()
			);
			runtime.observe(
					sample,
					accuracy.gameplayConfig().accuracy(),
					accuracy.configRevision(),
					accuracy.authorityEpoch()
			).ifPresent(sender::send);
			return Optional.empty();
		} catch (RuntimeException failure) {
			runtime.recoverFromObservationFailure();
			return Optional.of(failure);
		}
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

	static CounterStopSoundSample toSoundSample(
			AuthoritativeMovementSample movement,
			boolean horizontalCollision,
			boolean externalImpulse,
			double blockFriction,
			boolean physicsEligible
	) {
		return toSoundSampleWithMultiplier(
				movement,
				horizontalCollision,
				externalImpulse,
				groundFrictionMultiplier(blockFriction),
				physicsEligible
		);
	}

	private static CounterStopSoundSample toSoundSampleWithMultiplier(
			AuthoritativeMovementSample movement,
			boolean horizontalCollision,
			boolean externalImpulse,
			double groundFrictionMultiplier,
			boolean physicsEligible
	) {
		Objects.requireNonNull(movement, "movement");
		boolean eligible = physicsEligible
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
				groundFrictionMultiplier
		);
	}

	static double groundFrictionMultiplier(double blockFriction) {
		return groundFrictionMultiplier(blockFriction, 1.0, 1.0);
	}

	static boolean externalImpulseObserved(
			boolean hurtMarked,
			int hurtTime,
			boolean postImpulseGraceTime
	) {
		return hurtMarked || hurtTime > 0 || postImpulseGraceTime;
	}

	static double groundFrictionMultiplier(
			double blockFriction,
			double frictionModifier,
			double airDragModifier
	) {
		if (!Double.isFinite(blockFriction)
				|| !Double.isFinite(frictionModifier)
				|| !Double.isFinite(airDragModifier)) {
			return Double.NaN;
		}
		float surfaceFriction = computeModifiedFriction(
				(float) blockFriction,
				(float) frictionModifier
		);
		float groundDrag = computeModifiedFriction(
				(float) VANILLA_GROUND_DRAG,
				(float) airDragModifier
		);
		return surfaceFriction * groundDrag;
	}

	private static float computeModifiedFriction(float friction, float modifier) {
		return Mth.clamp(1.0F - (1.0F - friction) * modifier, 0.0F, 1.0F);
	}

	interface PlayerPhysicsView {
		boolean horizontalCollision();

		boolean horizontalAxisCollision(double inputX, double inputZ);

		boolean hurtMarked();

		int hurtTime();

		boolean postImpulseGraceTime();

		double blockFriction();

		double frictionModifier();

		double airDragModifier();

		boolean additionalEligibility();
	}

	@FunctionalInterface
	interface EventSender {
		void send(CounterStopSuccessS2C event);
	}

	private record ServerPlayerPhysicsView(ServerPlayer player)
			implements PlayerPhysicsView {
		private ServerPlayerPhysicsView {
			Objects.requireNonNull(player, "player");
		}

		@Override
		public boolean horizontalCollision() {
			return player.horizontalCollision;
		}

		@Override
		public boolean horizontalAxisCollision(double inputX, double inputZ) {
			return EntitySupportClassifier.hasHorizontalAxisCollision(
					player,
					inputX,
					inputZ
			);
		}

		@Override
		public boolean hurtMarked() {
			return player.hurtMarked;
		}

		@Override
		public int hurtTime() {
			return player.hurtTime;
		}

		@Override
		public boolean postImpulseGraceTime() {
			return player.isInPostImpulseGraceTime();
		}

		@Override
		public double blockFriction() {
			return player.level().getBlockState(
					player.getBlockPosBelowThatAffectsMyMovement()
			).getBlock().getFriction();
		}

		@Override
		public double frictionModifier() {
			return player.getAttributeValue(Attributes.FRICTION_MODIFIER);
		}

		@Override
		public double airDragModifier() {
			return player.getAttributeValue(Attributes.AIR_DRAG_MODIFIER);
		}

		@Override
		public boolean additionalEligibility() {
			return !player.onClimbable()
					&& !player.isFallFlying()
					&& !player.isSwimming();
		}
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

		synchronized void recoverFromObservationFailure() {
			detector.reset();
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
