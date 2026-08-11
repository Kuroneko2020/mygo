package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.ActionAdmissionStatus;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.AimToken;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.ProtocolCapabilities;
import dev.reasonix.mygo.protocol.RecoveryMode;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.SnapshotLookup;
import dev.reasonix.mygo.protocol.SupportKind;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerAccuracySessionTest {
	private static final double REFERENCE_SPEED = GameplayConfig.DEFAULT_REFERENCE_SPEED;
	private static final double EPSILON = 1.0e-12;

	@Test
	void firstSampleOnlyEstablishesBaselineAndLaterSamplesUseStrictSequences() {
		ServerAccuracySession session = new ServerAccuracySession(
				fullConnection(),
				() -> 9999L
		);
		long initialSeed = session.sessionSeed();
		long initialEpoch = session.authorityEpoch();
		assertEquals(
				ActionAdmissionStatus.ACCEPT_NEW,
				session.admitAction(token(session, 0L, 0L)).status()
		);

		assertTrue(session.observe(sample(10L, 0.0, 0.0, 0.0, 0.0)).isEmpty());
		assertEquals(initialSeed, session.sessionSeed());
		assertEquals(initialEpoch, session.authorityEpoch());
		assertEquals(1L, session.nextExpectedActionId());
		AccuracySnapshot first = session.observe(
				movedSample(11L, 0.0, REFERENCE_SPEED, 1.0, false)
		).orElseThrow();
		AccuracySnapshot second = session.observe(
				movedSample(12L, REFERENCE_SPEED, REFERENCE_SPEED * 2.0, 1.0, false)
		).orElseThrow();

		assertEquals(0L, first.moveSeq());
		assertEquals(1L, second.moveSeq());
		assertEquals(2L, session.nextMoveSeq());
		assertEquals(2, session.snapshotCount());
		assertEquals(REFERENCE_SPEED, first.velocityX(), EPSILON);
		assertEquals(
				SnapshotLookup.Status.FOUND,
				session.findSnapshot(0L, 12L, session.authorityEpoch()).status()
		);
	}

	@Test
	void counterStopSoundWaitsForAuthoritativeLandingAirResidueToClear() {
		ServerAccuracySession session = new ServerAccuracySession(fullConnection());
		assertFalse(session.counterStopSoundPhysicsReady());
		assertTrue(session.observe(sample(10L, 0.0, 0.0, 0.0, 0.0)).isEmpty());
		assertFalse(session.counterStopSoundPhysicsReady());

		AccuracySnapshot airborne = session.observe(sample(
				11L,
				"minecraft:overworld",
				7,
				7,
				0.0,
				64.2,
				0.0,
				0.0,
				0.2,
				0.0,
				1.0,
				0.0,
				false,
				true,
				false,
				SupportKind.AIRBORNE
		)).orElseThrow();
		assertTrue(airborne.computation().airStateSlope() > 0.0);
		assertFalse(session.counterStopSoundPhysicsReady());

		AccuracySnapshot landed = session.observe(
				sample(12L, 0.0, 0.0, 0.0, 1.0)
		).orElseThrow();
		assertTrue(landed.computation().airStateSlope() > 0.0);
		assertFalse(session.counterStopSoundPhysicsReady());

		for (long tick = 13L; tick <= 100L; tick++) {
			session.observe(sample(tick, 0.0, 0.0, 0.0, 1.0)).orElseThrow();
		}
		assertTrue(session.counterStopSoundPhysicsReady());
	}

	@Test
	void canonicalObserveKeepsTheStrictOneSamplePerServerTickBoundary() {
		ServerAccuracySession session = new ServerAccuracySession(fullConnection());
		assertTrue(session.observe(sample(10L, 0.0, 0.0, 0.0, 1.0)).isEmpty());
		long epoch = session.authorityEpoch();

		assertTrue(session.observe(sample(10L, 0.1, 0.0, 0.0, -1.0)).isEmpty());
		assertEquals(epoch + 1L, session.authorityEpoch());
		assertEquals(0L, session.nextMoveSeq());
		assertEquals(0, session.snapshotCount());

		AccuracySnapshot first = session.observe(
				movedSample(11L, 0.0, REFERENCE_SPEED, 1.0, false)
		).orElseThrow();
		assertEquals(0L, first.moveSeq());
	}

	@Test
	void sameTickRefinementCanSnapWithoutAdvancingTimeOrMutatingAuthority() {
		ServerAccuracySession session = seededMovingSession(false);
		AuthoritativeMovementSample canonicalMovement = movedSample(
				2L,
				REFERENCE_SPEED,
				REFERENCE_SPEED * 1.5,
				1.0,
				false
		);
		AccuracySnapshot canonical = session.observe(
				canonicalMovement
		).orElseThrow();
		long epoch = session.authorityEpoch();
		long nextMoveSeq = session.nextMoveSeq();
		int snapshotCount = session.snapshotCount();
		AuthoritativeMovementSample reverseAtAction = sample(
				2L,
				REFERENCE_SPEED * 1.5,
				0.0,
				0.0,
				-1.0
		);

		ResolvedActionAccuracy first = session.resolveActionAccuracy(
				canonical.moveSeq(),
				2L,
				epoch,
				reverseAtAction
		).orElseThrow();
		ResolvedActionAccuracy repeated = session.resolveActionAccuracy(
				canonical.moveSeq(),
				2L,
				epoch,
				reverseAtAction
		).orElseThrow();

		assertEquals(canonical, first.identitySnapshot());
		assertEquals(
				ResolvedActionAccuracy.Source.CURRENT_TICK_REFINEMENT,
				first.source()
		);
		assertEquals(RecoveryMode.COUNTER_STOP, first.step().recoveryMode());
		assertEquals(0.0, first.step().state().recoveryScale(), EPSILON);
		assertEquals(first, repeated, "refinement must not consume detector state");
		assertEquals(epoch, session.authorityEpoch());
		assertEquals(nextMoveSeq, session.nextMoveSeq());
		assertEquals(snapshotCount, session.snapshotCount());
		assertEquals(
				canonical,
				session.findSnapshot(
						canonical.moveSeq(),
						2L,
						epoch
				).snapshot().orElseThrow()
		);
		assertEquals(RecoveryMode.NATURAL, canonical.recoveryMode());
	}

	@Test
	void sameTickNaturalStopDoesNotGainAnotherRecoveryInterval() {
		ServerAccuracySession session = seededMovingSession(false);
		AccuracySnapshot canonical = session.observe(
				movedSample(
						2L,
						REFERENCE_SPEED,
						REFERENCE_SPEED * 1.5,
						1.0,
						false
				)
		).orElseThrow();

		ResolvedActionAccuracy natural = session.resolveActionAccuracy(
				canonical.moveSeq(),
				2L,
				session.authorityEpoch(),
				sample(2L, REFERENCE_SPEED * 1.5, 0.0, 0.0, 0.0)
		).orElseThrow();

		assertEquals(RecoveryMode.NATURAL, natural.step().recoveryMode());
		assertEquals(
				canonical.recoveryScale(),
				natural.step().state().recoveryScale(),
				EPSILON
		);
		assertFalse(natural.step().counterStopSnap());
	}

	@Test
	void unchangedSameTickSampleReturnsTheCanonicalStep() {
		ServerAccuracySession session = seededMovingSession(false);
		AuthoritativeMovementSample canonicalSample = movedSample(
				2L,
				REFERENCE_SPEED,
				REFERENCE_SPEED * 1.5,
				1.0,
				false
		);
		AccuracySnapshot canonical = session.observe(canonicalSample).orElseThrow();

		ResolvedActionAccuracy resolved = session.resolveActionAccuracy(
				canonical.moveSeq(),
				2L,
				session.authorityEpoch(),
				canonicalSample
		).orElseThrow();

		assertEquals(
				ResolvedActionAccuracy.Source.CURRENT_TICK_CANONICAL,
				resolved.source()
		);
		assertEquals(canonical.recoveryMode(), resolved.step().recoveryMode());
		assertEquals(canonical.recoveryScale(), resolved.step().state().recoveryScale(), EPSILON);
		assertEquals(canonical.computation(), resolved.step().computation());
	}

	@Test
	void fastTurnUsesTheCurrentCanonicalDirectionAndDoesNotFalseSnap() {
		ServerAccuracySession session = seededMovingSession(false);
		AuthoritativeMovementSample turnedToPositiveZ = sample(
				2L,
				"minecraft:overworld",
				7,
				7,
				REFERENCE_SPEED,
				0.0,
				REFERENCE_SPEED,
				0.0,
				0.0,
				REFERENCE_SPEED,
				0.0,
				1.0,
				true,
				false,
				false,
				SupportKind.SOLID_GROUND
		);
		AccuracySnapshot canonical = session.observe(turnedToPositiveZ).orElseThrow();
		AuthoritativeMovementSample negativeXAtAction = sample(
				2L,
				"minecraft:overworld",
				7,
				7,
				REFERENCE_SPEED,
				0.0,
				REFERENCE_SPEED,
				0.0,
				0.0,
				0.0,
				-1.0,
				0.0,
				true,
				false,
				false,
				SupportKind.SOLID_GROUND
		);

		ResolvedActionAccuracy refined = session.resolveActionAccuracy(
				canonical.moveSeq(),
				2L,
				session.authorityEpoch(),
				negativeXAtAction
		).orElseThrow();

		assertEquals(
				ResolvedActionAccuracy.Source.CURRENT_TICK_REFINEMENT,
				refined.source()
		);
		assertEquals(RecoveryMode.NATURAL, refined.step().recoveryMode());
		assertFalse(refined.step().counterStopSnap());
	}

	@Test
	void nextTickActionPreviewsFromCanonicalStateWithoutAllocatingASequence() {
		ServerAccuracySession session = seededMovingSession(false);
		long epoch = session.authorityEpoch();
		long nextMoveSeq = session.nextMoveSeq();
		int snapshotCount = session.snapshotCount();
		AuthoritativeMovementSample reverse = sample(
				2L,
				REFERENCE_SPEED,
				0.0,
				0.0,
				-1.0
		);

		ResolvedActionAccuracy preview = session.resolveActionAccuracy(
				0L,
				2L,
				epoch,
				reverse
		).orElseThrow();
		ResolvedActionAccuracy repeated = session.resolveActionAccuracy(
				0L,
				2L,
				epoch,
				reverse
		).orElseThrow();

		assertEquals(0L, preview.identitySnapshot().moveSeq());
		assertEquals(
				ResolvedActionAccuracy.Source.NEXT_TICK_PREVIEW,
				preview.source()
		);
		assertEquals(RecoveryMode.COUNTER_STOP, preview.step().recoveryMode());
		assertEquals(preview, repeated);
		assertEquals(nextMoveSeq, session.nextMoveSeq());
		assertEquals(snapshotCount, session.snapshotCount());
		assertEquals(epoch, session.authorityEpoch());

		AccuracySnapshot canonical = session.observe(reverse).orElseThrow();
		assertEquals(nextMoveSeq, canonical.moveSeq());
		assertEquals(preview.step().recoveryMode(), canonical.recoveryMode());
		assertEquals(
				preview.step().state().recoveryScale(),
				canonical.recoveryScale(),
				EPSILON
		);
		assertEquals(preview.step().computation(), canonical.computation());
	}

	@Test
	void actionPreviewRejectsUnprovenIdentityTickOrAuthorityWithoutMutation() {
		ServerAccuracySession session = seededMovingSession(false);
		long epoch = session.authorityEpoch();
		long nextMoveSeq = session.nextMoveSeq();
		int snapshotCount = session.snapshotCount();
		AuthoritativeMovementSample next = sample(
				2L,
				REFERENCE_SPEED,
				0.0,
				0.0,
				-1.0
		);

		assertTrue(session.resolveActionAccuracy(1L, 2L, epoch, next).isEmpty());
		assertTrue(session.resolveActionAccuracy(0L, 2L, epoch + 1L, next).isEmpty());
		assertTrue(session.resolveActionAccuracy(0L, 1L, epoch, next).isEmpty());
		assertTrue(session.resolveActionAccuracy(
				0L,
				3L,
				epoch,
				sample(3L, REFERENCE_SPEED, 0.0, 0.0, -1.0)
		).isEmpty());
		assertEquals(epoch, session.authorityEpoch());
		assertEquals(nextMoveSeq, session.nextMoveSeq());
		assertEquals(snapshotCount, session.snapshotCount());
	}

	@Test
	void actionLookupUsesNewestSnapshotAtOrAfterClientAcknowledgement() {
		ServerAccuracySession session = seededMovingSession(false);
		AccuracySnapshot newest = session.observe(
				sample(2L, REFERENCE_SPEED, 0.0, 0.0, -1.0)
		).orElseThrow();

		SnapshotLookup fromOlderAcknowledgement = session.findLatestSnapshotAtOrAfter(
				0L,
				2L,
				session.authorityEpoch()
		);
		assertEquals(SnapshotLookup.Status.FOUND, fromOlderAcknowledgement.status());
		assertEquals(newest, fromOlderAcknowledgement.snapshot().orElseThrow());
		assertEquals(
				SnapshotLookup.Status.MISSING,
				session.findLatestSnapshotAtOrAfter(
						newest.moveSeq() + 1L,
						2L,
						session.authorityEpoch()
				).status()
		);
	}

	@Test
	void realBoundaryAtomicallyRotatesSeedEpochAndStrictActionSequence() {
		long[] suppliedSeeds = {1234L, 4321L};
		int[] seedIndex = {0};
		ServerAccuracySession session = new ServerAccuracySession(
				fullConnection(),
				() -> suppliedSeeds[Math.min(seedIndex[0]++, suppliedSeeds.length - 1)]
		);
		assertTrue(session.observe(sample(0L, 0.0, 0.0, 0.0, 0.0)).isEmpty());
		long oldEpoch = session.authorityEpoch();
		long oldSeed = session.sessionSeed();
		AimToken oldToken = token(session, 0L, 0L);
		assertEquals(
				ActionAdmissionStatus.ACCEPT_NEW,
				session.admitAction(oldToken).status()
		);
		assertEquals(1L, session.nextExpectedActionId());

		assertTrue(session.invalidateAuthorityBoundary());
		assertEquals(oldEpoch + 1L, session.authorityEpoch());
		assertEquals(4321L, session.sessionSeed());
		assertNotEquals(oldSeed, session.sessionSeed());
		assertEquals(0L, session.nextExpectedActionId());
		assertEquals(
				ActionAdmissionStatus.REJECT_AUTHORITY,
				session.admitAction(oldToken).status()
		);

		AimToken gap = token(session, 1L, 0L);
		assertEquals(ActionAdmissionStatus.REJECT_GAP, session.admitAction(gap).status());
		assertEquals(0L, session.nextExpectedActionId());
		assertEquals(
				ActionAdmissionStatus.ACCEPT_NEW,
				session.admitAction(token(session, 0L, 0L)).status()
		);
		assertFalse(session.invalidateAuthorityBoundary());
		assertEquals(oldEpoch + 1L, session.authorityEpoch());
		assertEquals(1L, session.nextExpectedActionId());
	}

	@Test
	void naturalStopKeepsAVisibleBaseTenTailAfterTheFirstStoppedTick() {
		ServerAccuracySession session = seededMovingSession(false);

		AccuracySnapshot stopped = session.observe(
				sample(2L, REFERENCE_SPEED, 0.0, 0.0, 0.0)
		).orElseThrow();

		assertEquals(RecoveryMode.NATURAL, stopped.recoveryMode());
		assertEquals(Math.pow(10.0, -0.05 / 0.20), stopped.recoveryScale(), EPSILON);
		assertTrue(stopped.recoveryScale() > 0.5);
		assertEquals(stopped.recoveryScale(), stopped.computation().movementScale(), EPSILON);
	}

	@Test
	void oppositeInputSnapsAtThePreciseThresholdButCannotBypassTheLiveSpeedFloor() {
		ServerAccuracySession natural = seededMovingSession(false);
		ServerAccuracySession counter = seededMovingSession(false);

		AccuracySnapshot naturalStop = natural.observe(
				sample(2L, REFERENCE_SPEED, 0.0, 0.0, 0.0)
		).orElseThrow();
		AccuracySnapshot counterStop = counter.observe(
				sample(2L, REFERENCE_SPEED, 0.0, 0.0, -1.0)
		).orElseThrow();

		assertEquals(RecoveryMode.COUNTER_STOP, counterStop.recoveryMode());
		assertTrue(counterStop.recoveryScale() < naturalStop.recoveryScale());
		assertEquals(0.0, counterStop.recoveryScale(), EPSILON);

		ServerAccuracySession movingCounter = seededMovingSession(false);
		AccuracySnapshot stillMoving = movingCounter.observe(
				movedSample(2L, REFERENCE_SPEED, REFERENCE_SPEED * 1.8, -1.0, false)
		).orElseThrow();
		assertTrue(stillMoving.recoveryScale() >= stillMoving.instantFloorScale());
	}

	@Test
	void carrierOrLevelBoundaryClearsSnapshotsRotatesEpochAndAvoidsVelocitySpike() {
		ServerAccuracySession session = seededMovingSession(false);
		long originalEpoch = session.authorityEpoch();

		AuthoritativeMovementSample mountedBaseline = sample(
				2L,
				"minecraft:overworld",
				7,
				99,
				1000.0,
				64.0,
				1000.0,
				0.0,
				0.0,
				0.0,
				0.0,
				0.0,
				false,
				false,
				false,
				SupportKind.VEHICLE_SUPPORT
		);
		assertTrue(session.observe(mountedBaseline).isEmpty());
		assertEquals(0, session.snapshotCount());
		assertEquals(originalEpoch + 1L, session.authorityEpoch());
		assertEquals(0L, session.nextMoveSeq());

		AccuracySnapshot firstMounted = session.observe(
				sample(
						3L,
						"minecraft:overworld",
						7,
						99,
						1000.1,
						64.0,
						1000.0,
						0.1,
						0.0,
						0.0,
						0.0,
						0.0,
						false,
						false,
						false,
						SupportKind.VEHICLE_SUPPORT
				)
		).orElseThrow();
		assertEquals(0L, firstMounted.moveSeq());
		assertEquals(0.1, firstMounted.velocityX(), EPSILON);
		assertEquals(
				SnapshotLookup.Status.AUTHORITY_MISMATCH,
				session.findSnapshot(0L, 3L, originalEpoch).status()
		);
		assertEquals(
				SnapshotLookup.Status.FOUND,
				session.findSnapshot(0L, 3L, session.authorityEpoch()).status()
		);

		AuthoritativeMovementSample dimensionBaseline = sample(
				4L,
				"minecraft:the_nether",
				7,
				7,
				0.0,
				80.0,
				0.0,
				0.0,
				0.0,
				0.0,
				0.0,
				0.0,
				true,
				false,
				false,
				SupportKind.SOLID_GROUND
		);
		assertTrue(session.observe(dimensionBaseline).isEmpty());
		assertEquals(originalEpoch + 2L, session.authorityEpoch());
	}

	@Test
	void explicitSameDimensionTeleportInvalidatesOldAuthorityAndStartsANewBaseline() {
		ServerAccuracySession session = seededMovingSession(false);
		long originalEpoch = session.authorityEpoch();
		assertTrue(session.invalidateAuthorityBoundary());
		assertFalse(session.invalidateAuthorityBoundary());
		assertEquals(originalEpoch + 1L, session.authorityEpoch());
		assertEquals(0, session.snapshotCount());
		assertEquals(0L, session.nextMoveSeq());
		assertEquals(
				SnapshotLookup.Status.AUTHORITY_MISMATCH,
				session.findSnapshot(0L, 2L, originalEpoch).status()
		);

		AuthoritativeMovementSample teleported = sample(
				2L,
				"minecraft:overworld",
				7,
				7,
				100.0,
				70.0,
				100.0,
				0.0,
				0.0,
				0.0,
				0.0,
				0.0,
				true,
				false,
				false,
				SupportKind.SOLID_GROUND
		);
		assertTrue(session.observe(teleported).isEmpty());

		AccuracySnapshot firstAfterTeleport = session.observe(sample(
				3L,
				"minecraft:overworld",
				7,
				7,
				100.0,
				70.0,
				100.0,
				0.0,
				0.0,
				0.0,
				0.0,
				0.0,
				true,
				false,
				false,
				SupportKind.SOLID_GROUND
		)).orElseThrow();
		assertEquals(0L, firstAfterTeleport.moveSeq());
		assertEquals(originalEpoch + 1L, firstAfterTeleport.authorityEpoch());
		assertEquals(0.0, firstAfterTeleport.recoveryScale(), EPSILON);
		assertEquals(0.0, firstAfterTeleport.computation().airStateSlope(), EPSILON);

		AccuracySnapshot movedAfterTeleport = session.observe(sample(
				4L,
				"minecraft:overworld",
				7,
				7,
				100.1,
				70.0,
				100.0,
				0.1,
				0.0,
				0.0,
				1.0,
				0.0,
				true,
				false,
				false,
				SupportKind.SOLID_GROUND
		)).orElseThrow();
		assertEquals(1L, movedAfterTeleport.moveSeq());
		assertEquals(0.1, movedAfterTeleport.velocityX(), EPSILON);
	}

	@Test
	void visualOnlyConnectionsNeverProduceGameplaySnapshots() {
		ServerAccuracySession session = new ServerAccuracySession(visualOnlyConnection());

		assertTrue(session.observe(sample(0L, 0.0, 0.0, 0.0, 0.0)).isEmpty());
		assertTrue(session.observe(sample(1L, 10.0, 0.0, 0.0, 1.0)).isEmpty());
		assertEquals(0, session.snapshotCount());
		assertEquals(0L, session.nextMoveSeq());
		assertThrows(
				IllegalStateException.class,
				() -> session.admitAction(new AimToken(
						session.sessionSeed(),
						0L,
						0L,
						ActionKind.SECONDARY_USE,
						session.configRevision(),
						session.authorityEpoch()
				))
		);
	}

	@Test
	void rejectsARejectedConnection() {
		ConnectionSession rejected = new ConnectionSession(
				ConnectionSession.State.PENDING,
				RuntimeMode.FULL,
				MyGoProtocol.PROTOCOL_MAJOR,
				MyGoProtocol.PROTOCOL_MINOR,
				ProtocolCapabilities.NONE,
				1234L,
				7L,
				3L,
				GameplayConfig.defaults()
		);

		boolean rejectedConstructor = false;
		try {
			new ServerAccuracySession(rejected);
		} catch (IllegalArgumentException expected) {
			rejectedConstructor = true;
		}
		assertTrue(rejectedConstructor);
	}

	private static ServerAccuracySession seededMovingSession(boolean movingSlowly) {
		ServerAccuracySession session = new ServerAccuracySession(fullConnection());
		assertTrue(session.observe(sample(0L, 0.0, 0.0, 0.0, 1.0)).isEmpty());
		Optional<AccuracySnapshot> moving = session.observe(
				movedSample(1L, 0.0, REFERENCE_SPEED, 1.0, movingSlowly)
		);
		assertTrue(moving.isPresent());
		assertEquals(1.0, moving.orElseThrow().recoveryScale(), EPSILON);
		return session;
	}

	private static ConnectionSession fullConnection() {
		return new ConnectionSession(
				ConnectionSession.State.ACCEPTED,
				RuntimeMode.FULL,
				MyGoProtocol.PROTOCOL_MAJOR,
				MyGoProtocol.PROTOCOL_MINOR,
				ProtocolCapabilities.PREVIEW_ONLY,
				1234L,
				7L,
				3L,
				GameplayConfig.defaults()
		);
	}

	private static ConnectionSession visualOnlyConnection() {
		return new ConnectionSession(
				ConnectionSession.State.ACCEPTED,
				RuntimeMode.VISUAL_ONLY,
				MyGoProtocol.PROTOCOL_MAJOR,
				MyGoProtocol.PROTOCOL_MINOR,
				ProtocolCapabilities.PREVIEW_ONLY,
				5678L,
				8L,
				4L,
				GameplayConfig.safeDisabledDefaults()
		);
	}

	private static AimToken token(
			ServerAccuracySession session,
			long actionId,
			long moveSeq
	) {
		return new AimToken(
				session.sessionSeed(),
				actionId,
				moveSeq,
				ActionKind.SECONDARY_USE,
				session.configRevision(),
				session.authorityEpoch()
		);
	}

	private static AuthoritativeMovementSample sample(
			long tick,
			double x,
			double y,
			double z,
			double inputX
	) {
		return sample(tick, x, y, z, inputX, false);
	}

	private static AuthoritativeMovementSample sample(
			long tick,
			double x,
			double y,
			double z,
			double inputX,
			boolean movingSlowly
	) {
		return sample(
				tick,
				"minecraft:overworld",
				7,
				7,
				x,
				y,
				z,
				0.0,
				0.0,
				0.0,
				inputX,
				0.0,
				true,
				false,
				movingSlowly,
				SupportKind.SOLID_GROUND
		);
	}

	private static AuthoritativeMovementSample movedSample(
			long tick,
			double previousX,
			double currentX,
			double inputX,
			boolean movingSlowly
	) {
		return sample(
				tick,
				"minecraft:overworld",
				7,
				7,
				currentX,
				0.0,
				0.0,
				currentX - previousX,
				0.0,
				0.0,
				inputX,
				0.0,
				true,
				false,
				movingSlowly,
				SupportKind.SOLID_GROUND
		);
	}

	private static AuthoritativeMovementSample sample(
			long tick,
			String levelKey,
			int playerEntityId,
			int carrierEntityId,
			double x,
			double y,
			double z,
			double appliedMovementX,
			double appliedMovementY,
			double appliedMovementZ,
			double inputX,
			double inputZ,
			boolean counterStopEligible,
			boolean airborne,
			boolean movingSlowly,
			SupportKind supportKind
	) {
		return new AuthoritativeMovementSample(
				tick,
				levelKey,
				playerEntityId,
				carrierEntityId,
				x,
				y,
				z,
				appliedMovementX,
				appliedMovementY,
				appliedMovementZ,
				inputX,
				inputZ,
				counterStopEligible,
				airborne,
				movingSlowly,
				supportKind
		);
	}
}
