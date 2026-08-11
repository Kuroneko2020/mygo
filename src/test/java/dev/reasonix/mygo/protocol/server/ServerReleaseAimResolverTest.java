package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.accuracy.Direction3;
import dev.reasonix.mygo.accuracy.SpreadSample;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.AimToken;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.ProtocolCapabilities;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.SupportKind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerReleaseAimResolverTest {
	private static final double REFERENCE_SPEED = GameplayConfig.DEFAULT_REFERENCE_SPEED;
	private static final double EPSILON = 1.0e-12;

	@Test
	void randomizationToggleReusesExistingHiddenAimMath() {
		ServerAccuracySession accuracy = movingSession();
		AuthoritativeMovementSample sample = movedSample(
				1L, 0.0, REFERENCE_SPEED, 1.0
		);
		AimToken token = token(accuracy, 0L, 0L);

		ServerReleaseAimResolver.Resolution enabled = ServerReleaseAimResolver.resolve(
				accuracy, token, sample, 0.0F, 0.0F, true
		).orElseThrow();
		ServerReleaseAimResolver.Resolution disabled = ServerReleaseAimResolver.resolve(
				accuracy, token, sample, 0.0F, 0.0F, false
		).orElseThrow();

		assertTrue(enabled.aimOffset().sampledSlope() > 0.0);
		assertFalse(enabled.aimOffset().relativeOffset().equals(SpreadSample.ZERO));
		assertEquals(SpreadSample.ZERO, disabled.aimOffset().relativeOffset());
		assertEquals(enabled.identitySnapshot(), disabled.identitySnapshot());
	}

	@Test
	void usesNewestSnapshotAtOrAfterTheRequestMoveFloor() {
		ServerAccuracySession accuracy = movingSession();
		AccuracySnapshot newest = accuracy.observe(
				movedSample(2L, REFERENCE_SPEED, REFERENCE_SPEED * 1.5, -1.0)
		).orElseThrow();

		ServerReleaseAimResolver.Resolution resolution = ServerReleaseAimResolver.resolve(
				accuracy,
				token(accuracy, 0L, 0L),
				movedSample(2L, REFERENCE_SPEED, REFERENCE_SPEED * 1.5, -1.0),
				0.0F,
				0.0F,
				true
		).orElseThrow();

		assertEquals(newest, resolution.identitySnapshot());
		assertEquals(1L, resolution.aimOffset().token().moveSeq());
	}

	@Test
	void currentTickInputRefinementIsPreservedWithoutMutatingSnapshots() {
		ServerAccuracySession accuracy = movingSession();
		AccuracySnapshot canonical = accuracy.observe(
				movedSample(2L, REFERENCE_SPEED, REFERENCE_SPEED * 1.5, 1.0)
		).orElseThrow();
		int snapshotCount = accuracy.snapshotCount();

		ServerReleaseAimResolver.Resolution resolution = ServerReleaseAimResolver.resolve(
				accuracy,
				token(accuracy, 0L, canonical.moveSeq()),
				sample(2L, REFERENCE_SPEED * 1.5, 0.0, -1.0),
				0.0F,
				0.0F,
				true
		).orElseThrow();

		assertEquals(
				ResolvedActionAccuracy.Source.CURRENT_TICK_REFINEMENT,
				resolution.source()
		);
		assertEquals(snapshotCount, accuracy.snapshotCount());
	}

	@Test
	void authoritativeYawPitchBuildTheViewInsteadOfRequestAngles() {
		ServerAccuracySession accuracy = movingSession();

		ServerReleaseAimResolver.Resolution resolution = ServerReleaseAimResolver.resolve(
				accuracy,
				token(accuracy, 0L, 0L),
				movedSample(1L, 0.0, REFERENCE_SPEED, 1.0),
				90.0F,
				30.0F,
				false
		).orElseThrow();

		Direction3 forward = resolution.authoritativeView().forward();
		assertEquals(-Math.cos(Math.toRadians(30.0)), forward.x(), EPSILON);
		assertEquals(-0.5, forward.y(), EPSILON);
		assertEquals(0.0, forward.z(), EPSILON);
	}

	@Test
	void invalidMoveAuthorityAndBoundarySamplesRejectWithoutResolution() {
		ServerAccuracySession accuracy = movingSession();
		AuthoritativeMovementSample current = movedSample(
				1L, 0.0, REFERENCE_SPEED, 1.0
		);

		assertTrue(ServerReleaseAimResolver.resolve(
				accuracy, token(accuracy, 0L, 99L), current, 0.0F, 0.0F, true
		).isEmpty());
		assertTrue(ServerReleaseAimResolver.resolve(
				accuracy,
				new AimToken(
						accuracy.sessionSeed(), 0L, 0L, ActionKind.RELEASE_USE,
						accuracy.configRevision(), accuracy.authorityEpoch() + 1L
				),
				current, 0.0F, 0.0F, true
		).isEmpty());
		assertTrue(ServerReleaseAimResolver.resolve(
				accuracy,
				token(accuracy, 0L, 0L),
				sample(4L, REFERENCE_SPEED, 0.0, 0.0),
				0.0F, 0.0F, true
		).isEmpty());
	}

	private static ServerAccuracySession movingSession() {
		ServerAccuracySession accuracy = new ServerAccuracySession(fullConnection());
		assertTrue(accuracy.observe(sample(0L, 0.0, 0.0, 1.0)).isEmpty());
		accuracy.observe(movedSample(1L, 0.0, REFERENCE_SPEED, 1.0)).orElseThrow();
		return accuracy;
	}

	private static ConnectionSession fullConnection() {
		return new ConnectionSession(
				ConnectionSession.State.ACCEPTED,
				RuntimeMode.FULL,
				MyGoProtocol.PROTOCOL_MAJOR,
				MyGoProtocol.PROTOCOL_MINOR,
				ProtocolCapabilities.PREVIEW_ONLY,
				1234L, 7L, 3L, GameplayConfig.defaults()
		);
	}

	private static AimToken token(
			ServerAccuracySession accuracy,
			long actionId,
			long moveSeq
	) {
		return new AimToken(
				accuracy.sessionSeed(), actionId, moveSeq, ActionKind.RELEASE_USE,
				accuracy.configRevision(), accuracy.authorityEpoch()
		);
	}

	private static AuthoritativeMovementSample movedSample(
			long tick,
			double previousX,
			double currentX,
			double inputX
	) {
		return sample(
				tick, currentX, currentX - previousX, inputX
		);
	}

	private static AuthoritativeMovementSample sample(
			long tick,
			double positionX,
			double movementX,
			double inputX
	) {
		return new AuthoritativeMovementSample(
				tick, "minecraft:overworld", 7, 7,
				positionX, 0.0, 0.0,
				movementX, 0.0, 0.0,
				inputX, 0.0, true, false, false,
				SupportKind.SOLID_GROUND
		);
	}
}
