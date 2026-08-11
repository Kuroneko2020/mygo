package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.accuracy.AccuracyProfile;
import dev.reasonix.mygo.accuracy.CounterStopSoundSample;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.ProtocolCapabilities;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.SupportKind;
import dev.reasonix.mygo.protocol.payload.CounterStopSuccessS2C;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MyGoServerCounterStopSoundRuntimeTest {
	private static final double EPSILON = 1.0e-6;
	private static final AccuracyProfile PROFILE = AccuracyProfile.csStyle(1.0, 1.0);

	@Test
	void convertsExactBelowFootBlockFrictionToVanillaGroundMultiplier() {
		assertEquals(
				0.546,
				MyGoServerCounterStopSoundRuntime.groundFrictionMultiplier(0.60),
				EPSILON
		);
		assertEquals(
				0.8918,
				MyGoServerCounterStopSoundRuntime.groundFrictionMultiplier(0.98),
				EPSILON
		);
	}

	@Test
	void appliesMinecraft262FrictionAndAirDragAttributesToGroundDamping() {
		assertEquals(
				0.692,
				MyGoServerCounterStopSoundRuntime.groundFrictionMultiplier(
						0.60,
						0.50,
						1.50
				),
				1.0e-6
		);
		assertEquals(
				0.0,
				MyGoServerCounterStopSoundRuntime.groundFrictionMultiplier(
						0.60,
						2048.0,
						1.0
				),
				EPSILON
		);
	}

	@Test
	void soundCaptureReusesAuthoritativeMovementAndPreservesFailClosedFlags() {
		AuthoritativeMovementSample movement = movement(
				10L, 0.80, 0.0, 1.0, 0.0,
				true, false, false, SupportKind.SOLID_GROUND,
				1, 1
		);
		CounterStopSoundSample sample = MyGoServerCounterStopSoundRuntime.toSoundSample(
				movement,
				true,
				true,
				0.98
		);

		assertEquals(10L, sample.serverTick());
		assertEquals(0.80, sample.velocityX(), EPSILON);
		assertEquals(1.0, sample.worldInputX(), EPSILON);
		assertTrue(sample.eligible());
		assertTrue(sample.selfPropelled());
		assertTrue(sample.horizontalCollision());
		assertTrue(sample.externalImpulse());
		assertEquals(0.8918, sample.groundFrictionMultiplier(), EPSILON);
	}

	@Test
	void postImpulseGraceTimeIsTreatedAsAnExternalImpulseMarker() {
		assertTrue(MyGoServerCounterStopSoundRuntime.externalImpulseObserved(
				false, 0, true
		));
		assertTrue(MyGoServerCounterStopSoundRuntime.externalImpulseObserved(
				true, 0, false
		));
		assertTrue(MyGoServerCounterStopSoundRuntime.externalImpulseObserved(
				false, 1, false
		));
		assertFalse(MyGoServerCounterStopSoundRuntime.externalImpulseObserved(
				false, 0, false
		));
	}

	@Test
	void airVehicleSlowAndUnsupportedMovementAreIneligible() {
		AuthoritativeMovementSample[] samples = {
				movement(20L, 0.80, 0.0, 1.0, 0.0,
						false, true, false, SupportKind.AIRBORNE, 1, 1),
				movement(21L, 0.80, 0.0, 1.0, 0.0,
						true, false, false, SupportKind.VEHICLE_SUPPORT, 1, 2),
				movement(22L, 0.80, 0.0, 1.0, 0.0,
						true, false, true, SupportKind.SOLID_GROUND, 1, 1),
				movement(23L, 0.80, 0.0, 1.0, 0.0,
						true, false, false, SupportKind.CLIMBABLE, 1, 1)
		};

		for (AuthoritativeMovementSample movement : samples) {
			assertFalse(MyGoServerCounterStopSoundRuntime.toSoundSample(
					movement, false, false, 0.60
			).eligible());
		}
	}

	@Test
	void authoritativeLandingResidueMakesAnOtherwiseGroundedSampleIneligible() {
		AuthoritativeMovementSample grounded = movement(
				24L, 0.50, 0.0, 1.0, 0.0,
				true, false, false, SupportKind.SOLID_GROUND,
				1, 1
		);

		assertFalse(MyGoServerCounterStopSoundRuntime.toSoundSample(
				grounded, false, false, 0.60, false
		).eligible());
		assertTrue(MyGoServerCounterStopSoundRuntime.toSoundSample(
				grounded, false, false, 0.60, true
		).eligible());
	}

	@Test
	void playerPhysicsViewFeedsAttributesAndPostImpulseIntoProductionCapture() {
		FakePlayerPhysicsView physics = FakePlayerPhysicsView.defaults()
				.withDamping(0.60, 0.50, 1.50)
				.withPostImpulseGraceTime(true);
		AuthoritativeMovementSample grounded = movement(
				25L, 0.20, 0.0, 1.0, 0.0,
				true, false, false, SupportKind.SOLID_GROUND,
				1, 1
		);

		CounterStopSoundSample captured = MyGoServerCounterStopSoundRuntime.captureSample(
				physics,
				grounded,
				true
		);
		assertTrue(captured.externalImpulse());
		assertEquals(0.692, captured.groundFrictionMultiplier(), EPSILON);
		assertTrue(captured.eligible());
		assertFalse(MyGoServerCounterStopSoundRuntime.captureSample(
				physics,
				grounded,
				false
		).eligible());
	}

	@Test
	void safeObservationConnectsAuthoritativeLandingResidueToEligibility() {
		ServerAccuracySession accuracy = new ServerAccuracySession(connection(
				RuntimeMode.FULL,
				ProtocolCapabilities.of(ActionCapability.COUNTER_STOP_SOUND)
		));
		MyGoServerCounterStopSoundRuntime.RuntimeSession runtime =
				new MyGoServerCounterStopSoundRuntime.RuntimeSession();
		FakePlayerPhysicsView physics = FakePlayerPhysicsView.defaults();
		List<CounterStopSuccessS2C> events = new ArrayList<>();
		accuracy.observe(movement(
				30L, 0.0, 0.0, 0.0, 0.0,
				true, false, false, SupportKind.SOLID_GROUND,
				1, 1
		));
		AuthoritativeMovementSample airborne = movement(
				31L, 0.05, 0.0, 1.0, 0.0,
				false, true, false, SupportKind.AIRBORNE,
				1, 1
		);
		observeAccuracyAndSound(accuracy, runtime, physics, airborne, events::add);

		observeAccuracyAndSound(
				accuracy, runtime, physics,
				movement(32L, 0.05, 0.0, 1.0, 0.0,
						true, false, false, SupportKind.SOLID_GROUND, 1, 1),
				events::add
		);
		observeAccuracyAndSound(
				accuracy, runtime, physics,
				movement(33L, 0.20, 0.0, 1.0, 0.0,
						true, false, false, SupportKind.SOLID_GROUND, 1, 1),
				events::add
		);
		observeAccuracyAndSound(
				accuracy, runtime, physics,
				movement(34L, 0.05, 0.0, -1.0, 0.0,
						true, false, false, SupportKind.SOLID_GROUND, 1, 1),
				events::add
		);

		assertTrue(events.isEmpty());
	}

	@Test
	void runtimeEmitsAtMostOneEventPerSuccessAndPerServerTick() {
		MyGoServerCounterStopSoundRuntime.RuntimeSession runtime =
				new MyGoServerCounterStopSoundRuntime.RuntimeSession();

		assertTrue(observe(runtime, sample(99, 0.20, 1.0, false, false, 0.546), 3L, 4L).isEmpty());
		assertTrue(observe(runtime, sample(100, 0.80, 1.0, false, false, 0.546), 3L, 4L).isEmpty());
		CounterStopSuccessS2C first = observe(
				runtime,
				sample(101, 0.30, -1.0, false, false, 0.546),
				3L,
				4L
		).orElseThrow();
		assertEquals(new CounterStopSuccessS2C(3L, 4L, 0L), first);
		assertTrue(observe(
				runtime,
				sample(101, 0.10, -1.0, false, false, 0.8918),
				3L,
				4L
		).isEmpty());

		observe(runtime, sample(102, -0.20, -1.0, false, false, 0.8918), 3L, 4L);
		observe(runtime, sample(103, -0.50, -1.0, false, false, 0.8918), 3L, 4L);
		CounterStopSuccessS2C second = observe(
				runtime,
				sample(104, -0.30, 1.0, false, false, 0.8918),
				3L,
				4L
		).orElseThrow();
		assertEquals(new CounterStopSuccessS2C(3L, 4L, 1L), second);
	}

	@Test
	void authorityResetClearsDetectorAndRestartsSequenceAtZero() {
		MyGoServerCounterStopSoundRuntime.RuntimeSession runtime =
				new MyGoServerCounterStopSoundRuntime.RuntimeSession();
		observe(runtime, sample(199, 0.20, 1.0, false, false, 0.546), 3L, 4L);
		observe(runtime, sample(200, 0.80, 1.0, false, false, 0.546), 3L, 4L);
		assertTrue(observe(
				runtime,
				sample(201, 0.30, -1.0, false, false, 0.546),
				3L,
				4L
		).isPresent());

		runtime.invalidateForAuthorityBoundary();
		assertTrue(observe(
				runtime,
				sample(202, 0.30, -1.0, false, false, 0.8918),
				3L,
				5L
		).isEmpty());
		observe(runtime, sample(203, 0.20, 1.0, false, false, 0.546), 3L, 5L);
		observe(runtime, sample(204, 0.80, 1.0, false, false, 0.546), 3L, 5L);
		CounterStopSuccessS2C replacement = observe(
				runtime,
				sample(205, 0.30, -1.0, false, false, 0.546),
				3L,
				5L
		).orElseThrow();
		assertEquals(new CounterStopSuccessS2C(3L, 5L, 0L), replacement);
	}

	@Test
	void observationFailureResetsOnlyTheCandidateAndKeepsSameEpochSequence() {
		MyGoServerCounterStopSoundRuntime.RuntimeSession runtime =
				new MyGoServerCounterStopSoundRuntime.RuntimeSession();
		observe(runtime, sample(210, 0.20, 1.0, false, false, 0.8918), 3L, 4L);
		observe(runtime, sample(211, 0.80, 1.0, false, false, 0.8918), 3L, 4L);
		CounterStopSuccessS2C first = observe(
				runtime,
				sample(212, 0.30, -1.0, false, false, 0.8918),
				3L,
				4L
		).orElseThrow();
		assertEquals(new CounterStopSuccessS2C(3L, 4L, 0L), first);

		runtime.recoverFromObservationFailure();
		observe(runtime, sample(213, 0.20, 1.0, false, false, 0.8918), 3L, 4L);
		observe(runtime, sample(214, 0.80, 1.0, false, false, 0.8918), 3L, 4L);
		CounterStopSuccessS2C second = observe(
				runtime,
				sample(215, 0.30, -1.0, false, false, 0.8918),
				3L,
				4L
		).orElseThrow();
		assertEquals(new CounterStopSuccessS2C(3L, 4L, 1L), second);
	}

	@Test
	void safeObservationCaptureFailureKeepsSameEpochSequence() {
		SafeObservationHarness harness = new SafeObservationHarness(300L);
		harness.driveSuccess(harness.physics, harness.events::add);
		assertEquals(0L, harness.events.getFirst().successSequence());

		AuthoritativeMovementSample failed = harness.nextMovement(0.05, 1.0);
		Optional<RuntimeException> failure = observeAccuracyAndSound(
				harness.accuracy,
				harness.runtime,
				new ThrowingBlockFrictionView(harness.physics),
				failed,
				harness.events::add
		);
		assertTrue(failure.isPresent());

		harness.driveSuccess(harness.physics, harness.events::add);
		assertEquals(1L, harness.events.getLast().successSequence());
	}

	@Test
	void safeObservationSenderFailureKeepsSameEpochSequence() {
		SafeObservationHarness harness = new SafeObservationHarness(400L);
		Optional<RuntimeException> failure = harness.driveSuccess(
				harness.physics,
				event -> {
					throw new IllegalStateException("send failed");
				}
		);
		assertTrue(failure.isPresent());

		harness.driveSuccess(harness.physics, harness.events::add);
		assertEquals(1L, harness.events.getFirst().successSequence());
	}

	@Test
	void eventRouteRequiresFullNegotiationAndSendableChannel() {
		ConnectionSession full = connection(
				RuntimeMode.FULL,
				ProtocolCapabilities.of(ActionCapability.COUNTER_STOP_SOUND)
		);
		assertTrue(MyGoServerCounterStopSoundRuntime.eventRouteAvailable(full, true));
		assertFalse(MyGoServerCounterStopSoundRuntime.eventRouteAvailable(full, false));
		assertFalse(MyGoServerCounterStopSoundRuntime.eventRouteAvailable(
				connection(RuntimeMode.FULL, ProtocolCapabilities.NONE), true
		));
		assertFalse(MyGoServerCounterStopSoundRuntime.eventRouteAvailable(
				connection(
						RuntimeMode.VISUAL_ONLY,
						ProtocolCapabilities.of(ActionCapability.COUNTER_STOP_SOUND)
				),
				true
		));
		assertFalse(MyGoServerCounterStopSoundRuntime.eventRouteAvailable(null, true));
	}

	private static Optional<CounterStopSuccessS2C> observe(
			MyGoServerCounterStopSoundRuntime.RuntimeSession runtime,
			CounterStopSoundSample sample,
			long revision,
			long epoch
	) {
		return runtime.observe(sample, PROFILE, revision, epoch);
	}

	private static Optional<RuntimeException> observeAccuracyAndSound(
			ServerAccuracySession accuracy,
			MyGoServerCounterStopSoundRuntime.RuntimeSession runtime,
			MyGoServerCounterStopSoundRuntime.PlayerPhysicsView physics,
			AuthoritativeMovementSample movement,
			MyGoServerCounterStopSoundRuntime.EventSender sender
	) {
		accuracy.observe(movement);
		return MyGoServerCounterStopSoundRuntime.observeSafely(
				runtime,
				physics,
				accuracy,
				movement,
				sender
		);
	}

	private static CounterStopSoundSample sample(
			long tick,
			double velocityX,
			double inputX,
			boolean collision,
			boolean impulse,
			double friction
	) {
		return new CounterStopSoundSample(
				tick, velocityX, 0.0, inputX, 0.0,
				true, true, collision, impulse, friction
		);
	}

	private static AuthoritativeMovementSample movement(
			long tick,
			double velocityX,
			double velocityZ,
			double inputX,
			double inputZ,
			boolean counterStopEligible,
			boolean airborne,
			boolean movingSlowly,
			SupportKind supportKind,
			int playerId,
			int carrierId
	) {
		return new AuthoritativeMovementSample(
				tick, "minecraft:overworld", playerId, carrierId,
				0.0, 64.0, 0.0,
				velocityX, 0.0, velocityZ,
				inputX, inputZ,
				counterStopEligible, airborne, movingSlowly, supportKind
		);
	}

	private static ConnectionSession connection(
			RuntimeMode mode,
			ProtocolCapabilities capabilities
	) {
		return new ConnectionSession(
				ConnectionSession.State.ACCEPTED,
				mode,
				MyGoProtocol.PROTOCOL_MAJOR,
				MyGoProtocol.PROTOCOL_MINOR,
				capabilities,
				99L,
				3L,
				4L,
				mode == RuntimeMode.FULL
						? GameplayConfig.defaults()
						: GameplayConfig.safeDisabledDefaults()
		);
	}

	private static final class SafeObservationHarness {
		private final ServerAccuracySession accuracy;
		private final MyGoServerCounterStopSoundRuntime.RuntimeSession runtime =
				new MyGoServerCounterStopSoundRuntime.RuntimeSession();
		private final FakePlayerPhysicsView physics = FakePlayerPhysicsView.defaults();
		private final List<CounterStopSuccessS2C> events = new ArrayList<>();
		private long nextTick;

		private SafeObservationHarness(long baselineTick) {
			accuracy = new ServerAccuracySession(connection(
					RuntimeMode.FULL,
					ProtocolCapabilities.of(ActionCapability.COUNTER_STOP_SOUND)
			));
			accuracy.observe(movement(
					baselineTick, 0.0, 0.0, 0.0, 0.0,
					true, false, false, SupportKind.SOLID_GROUND,
					1, 1
			));
			nextTick = baselineTick + 1L;
		}

		private Optional<RuntimeException> driveSuccess(
				MyGoServerCounterStopSoundRuntime.PlayerPhysicsView candidatePhysics,
				MyGoServerCounterStopSoundRuntime.EventSender sender
		) {
			observeAccuracyAndSound(
					accuracy, runtime, candidatePhysics,
					nextMovement(0.05, 1.0), sender
			);
			observeAccuracyAndSound(
					accuracy, runtime, candidatePhysics,
					nextMovement(0.20, 1.0), sender
			);
			return observeAccuracyAndSound(
					accuracy, runtime, candidatePhysics,
					nextMovement(0.05, -1.0), sender
			);
		}

		private AuthoritativeMovementSample nextMovement(
				double velocityX,
				double inputX
		) {
			return movement(
					nextTick++, velocityX, 0.0, inputX, 0.0,
					true, false, false, SupportKind.SOLID_GROUND,
					1, 1
			);
		}
	}

	private static class FakePlayerPhysicsView
			implements MyGoServerCounterStopSoundRuntime.PlayerPhysicsView {
		private final boolean horizontalCollision;
		private final boolean horizontalAxisCollision;
		private final boolean hurtMarked;
		private final int hurtTime;
		private final boolean postImpulseGraceTime;
		private final double blockFriction;
		private final double frictionModifier;
		private final double airDragModifier;
		private final boolean additionalEligibility;

		private FakePlayerPhysicsView(
				boolean horizontalCollision,
				boolean horizontalAxisCollision,
				boolean hurtMarked,
				int hurtTime,
				boolean postImpulseGraceTime,
				double blockFriction,
				double frictionModifier,
				double airDragModifier,
				boolean additionalEligibility
		) {
			this.horizontalCollision = horizontalCollision;
			this.horizontalAxisCollision = horizontalAxisCollision;
			this.hurtMarked = hurtMarked;
			this.hurtTime = hurtTime;
			this.postImpulseGraceTime = postImpulseGraceTime;
			this.blockFriction = blockFriction;
			this.frictionModifier = frictionModifier;
			this.airDragModifier = airDragModifier;
			this.additionalEligibility = additionalEligibility;
		}

		private static FakePlayerPhysicsView defaults() {
			return new FakePlayerPhysicsView(
					false, false, false, 0, false,
					0.98, 1.0, 1.0, true
			);
		}

		private FakePlayerPhysicsView withDamping(
				double candidateBlockFriction,
				double candidateFrictionModifier,
				double candidateAirDragModifier
		) {
			return new FakePlayerPhysicsView(
					horizontalCollision, horizontalAxisCollision, hurtMarked,
					hurtTime, postImpulseGraceTime, candidateBlockFriction,
					candidateFrictionModifier, candidateAirDragModifier,
					additionalEligibility
			);
		}

		private FakePlayerPhysicsView withPostImpulseGraceTime(boolean candidate) {
			return new FakePlayerPhysicsView(
					horizontalCollision, horizontalAxisCollision, hurtMarked,
					hurtTime, candidate, blockFriction, frictionModifier,
					airDragModifier, additionalEligibility
			);
		}

		@Override
		public boolean horizontalCollision() {
			return horizontalCollision;
		}

		@Override
		public boolean horizontalAxisCollision(double inputX, double inputZ) {
			return horizontalAxisCollision;
		}

		@Override
		public boolean hurtMarked() {
			return hurtMarked;
		}

		@Override
		public int hurtTime() {
			return hurtTime;
		}

		@Override
		public boolean postImpulseGraceTime() {
			return postImpulseGraceTime;
		}

		@Override
		public double blockFriction() {
			return blockFriction;
		}

		@Override
		public double frictionModifier() {
			return frictionModifier;
		}

		@Override
		public double airDragModifier() {
			return airDragModifier;
		}

		@Override
		public boolean additionalEligibility() {
			return additionalEligibility;
		}
	}

	private static final class ThrowingBlockFrictionView
			extends FakePlayerPhysicsView {
		private ThrowingBlockFrictionView(FakePlayerPhysicsView delegate) {
			super(
					delegate.horizontalCollision,
					delegate.horizontalAxisCollision,
					delegate.hurtMarked,
					delegate.hurtTime,
					delegate.postImpulseGraceTime,
					delegate.blockFriction,
					delegate.frictionModifier,
					delegate.airDragModifier,
					delegate.additionalEligibility
			);
		}

		@Override
		public double blockFriction() {
			throw new IllegalStateException("capture failed");
		}
	}
}
