package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.accuracy.AccuracyComputation;
import dev.reasonix.mygo.accuracy.Direction3;
import dev.reasonix.mygo.accuracy.SpreadSample;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.AimProbeFace;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeRegionStatus;
import dev.reasonix.mygo.protocol.AimProbeStatus;
import dev.reasonix.mygo.protocol.RecoveryMode;
import dev.reasonix.mygo.protocol.SupportKind;
import dev.reasonix.mygo.protocol.payload.AimProbeC2S;
import dev.reasonix.mygo.protocol.payload.AimProbeResultS2C;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientAimProbeLogTest {
	private static final long PROBE_ID = 3L;
	private static final long MOVE_SEQ = 12L;
	private static final long REVISION = 7L;
	private static final long EPOCH = 2L;

	@Test
	void sentRecordIsStableAndContainsActionMotionAndLocalTarget() {
		AimProbeC2S request = request();
		ClientAimProbeState.LocalPrediction local = localOk();

		assertEquals(
				"MYGO_DIAG v=1 event=SENT probe=3 move=12 rev=7 epoch=2"
						+ " kind=PRIMARY_ACTION motion=GROUND_MOVING h=0.20000"
						+ " air=false support=SOLID_GROUND slope=0.12500"
						+ " cStatus=OK cTarget=BLOCK@10,-60,28/SOUTH cRegion=ACCEPTED",
				ClientAimProbeLog.formatSent(request, snapshot(false, 0.2), local)
		);
	}

	@Test
	void motionClassificationUsesReferencedAuthoritativeSnapshot() {
		String still = ClientAimProbeLog.formatSent(
				request(),
				snapshot(false, 0.0),
				localOk()
		);
		String airborne = ClientAimProbeLog.formatSent(
				request(),
				snapshot(true, 0.2),
				localOk()
		);

		assertTrue(still.contains(" motion=GROUND_STILL h=0.00000 air=false "));
		assertTrue(airborne.contains(" motion=AIRBORNE h=0.20000 air=true "));
	}

	@Test
	void acceptedResultRecordSeparatesMathTargetAndRegionComparisons() {
		AimProbeResultS2C server = new AimProbeResultS2C(
				PROBE_ID,
				MOVE_SEQ,
				REVISION,
				EPOCH,
				ActionKind.PRIMARY_ACTION,
				AimProbeStatus.OK,
				false,
				0.13,
				-0.24,
				0.0,
				0.6,
				0.8,
				blockHit(AimProbeRegionStatus.OUTSIDE)
		);
		ClientAimProbeState.Comparison comparison = new ClientAimProbeState.Comparison(
				Optional.of(localOk()),
				server,
				0.05,
				Math.sqrt(0.4),
				true,
				false
		);

		assertEquals(
				"MYGO_DIAG v=1 event=RESULT probe=3 move=12 rev=7 epoch=2"
						+ " kind=PRIMARY_ACTION cStatus=OK sStatus=OK replay=false"
						+ " offDelta=0.05000000 dirDelta=0.63245553"
						+ " cTarget=BLOCK@10,-60,28/SOUTH"
						+ " sTarget=BLOCK@10,-60,28/SOUTH"
						+ " cRegion=ACCEPTED sRegion=OUTSIDE"
						+ " targetMatch=true regionMatch=false",
				ClientAimProbeLog.formatResult(comparison)
		);
	}

	@Test
	void rejectedResultUsesNaInsteadOfMisleadingNoneMatches() {
		ClientAimProbeState.LocalPrediction local = ClientAimProbeState.LocalPrediction.rejected(
				PROBE_ID,
				MOVE_SEQ,
				REVISION,
				EPOCH,
				ActionKind.PRIMARY_ACTION,
				AimProbeStatus.UNSUPPORTED_ATTACK_RANGE
		);
		AimProbeResultS2C server = AimProbeResultS2C.rejected(
				request(),
				AimProbeStatus.UNSUPPORTED_ATTACK_RANGE
		);
		String record = ClientAimProbeLog.formatResult(
				new ClientAimProbeState.Comparison(
						Optional.of(local),
						server,
						0.0,
						0.0,
						true,
						true
				)
		);

		assertTrue(record.contains(" cStatus=UNSUPPORTED_ATTACK_RANGE"));
		assertTrue(record.contains(" sStatus=UNSUPPORTED_ATTACK_RANGE"));
		assertTrue(record.contains(" offDelta=NA dirDelta=NA"));
		assertTrue(record.contains(" cTarget=NA sTarget=NA cRegion=NA sRegion=NA"));
		assertTrue(record.endsWith(" targetMatch=NA regionMatch=NA"));
	}

	@Test
	void successfulNonBlockResultDoesNotInventARegionComparison() {
		ClientAimProbeState.LocalPrediction local = new ClientAimProbeState.LocalPrediction(
				PROBE_ID,
				MOVE_SEQ,
				REVISION,
				EPOCH,
				ActionKind.PRIMARY_ACTION,
				AimProbeStatus.OK,
				new SpreadSample(0.10, -0.20),
				new Direction3(0.0, 0.0, 1.0),
				AimProbeHit.miss(10.0, -59.0, 30.0)
		);
		AimProbeResultS2C server = new AimProbeResultS2C(
				PROBE_ID,
				MOVE_SEQ,
				REVISION,
				EPOCH,
				ActionKind.PRIMARY_ACTION,
				AimProbeStatus.OK,
				false,
				0.10,
				-0.20,
				0.0,
				0.0,
				1.0,
				AimProbeHit.miss(10.0, -59.0, 30.0)
		);
		String record = ClientAimProbeLog.formatResult(
				new ClientAimProbeState.Comparison(
						Optional.of(local),
						server,
						0.0,
						0.0,
						true,
						true
				)
		);

		assertTrue(record.contains(" cTarget=MISS sTarget=MISS"));
		assertTrue(record.contains(" cRegion=NA sRegion=NA"));
		assertTrue(record.endsWith(" targetMatch=true regionMatch=NA"));
	}

	@Test
	void boundaryRecordIsStableAndRequiresStrictEpochAdvance() {
		assertEquals(
				"MYGO_DIAG v=1 event=BOUNDARY rev=7 fromEpoch=2 toEpoch=3"
						+ " source=PACKET nextProbe=4",
				ClientAimProbeLog.formatBoundary(
						REVISION,
						EPOCH,
						EPOCH + 1L,
						ClientAimProbeLog.BoundarySource.PACKET,
						4L
				)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> ClientAimProbeLog.formatBoundary(
						REVISION,
						EPOCH,
						EPOCH,
						ClientAimProbeLog.BoundarySource.PACKET,
						4L
				)
		);
	}

	private static AimProbeC2S request() {
		return new AimProbeC2S(
				PROBE_ID,
				MOVE_SEQ,
				REVISION,
				EPOCH,
				ActionKind.PRIMARY_ACTION,
				0.0F,
				0.0F
		);
	}

	private static ClientAimProbeState.LocalPrediction localOk() {
		return new ClientAimProbeState.LocalPrediction(
				PROBE_ID,
				MOVE_SEQ,
				REVISION,
				EPOCH,
				ActionKind.PRIMARY_ACTION,
				AimProbeStatus.OK,
				new SpreadSample(0.10, -0.20),
				new Direction3(0.0, 0.0, 1.0),
				blockHit(AimProbeRegionStatus.ACCEPTED)
		);
	}

	private static AimProbeHit blockHit(AimProbeRegionStatus region) {
		return AimProbeHit.block(
				10,
				-60,
				28,
				AimProbeFace.SOUTH,
				10.5,
				-59.5,
				29.0,
				region
		);
	}

	private static AccuracySnapshot snapshot(boolean airborne, double horizontalSpeed) {
		double totalSlope = 0.125;
		AccuracyComputation computation = new AccuracyComputation(
				horizontalSpeed,
				0.5,
				totalSlope,
				0.0,
				0.0,
				0.0,
				totalSlope,
				Math.atan(totalSlope)
		);
		return new AccuracySnapshot(
				MOVE_SEQ,
				345L,
				REVISION,
				EPOCH,
				99,
				horizontalSpeed,
				0.0,
				0.0,
				0.0,
				0.0,
				airborne,
				false,
				airborne ? SupportKind.AIRBORNE : SupportKind.SOLID_GROUND,
				RecoveryMode.NATURAL,
				0.5,
				0.5,
				0.5,
				0.5,
				0.5,
				computation
		);
	}
}
