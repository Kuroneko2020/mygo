package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.accuracy.Direction3;
import dev.reasonix.mygo.accuracy.SpreadSample;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.AimProbeFace;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeRegionStatus;
import dev.reasonix.mygo.protocol.AimProbeStatus;
import dev.reasonix.mygo.protocol.ProtocolCapabilities;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.payload.AimProbeResultS2C;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientAimProbeStateTest {
	private static final double EPSILON = 1.0e-12;
	private static final long REVISION = 7L;
	private static final long EPOCH = 3L;

	@Test
	void authorityBoundaryClearsBoundStateWithoutReusingProbeIds() {
		ClientAimProbeState state = new ClientAimProbeState();
		long first = state.allocateProbeId();
		state.remember(prediction(first, 10L, REVISION, EPOCH, ActionKind.PRIMARY_ACTION));
		assertTrue(state.accept(
				result(first, 10L, REVISION, EPOCH, ActionKind.PRIMARY_ACTION),
				runtime(REVISION, EPOCH)
		));
		assertTrue(state.latest().isPresent());

		long pending = state.allocateProbeId();
		state.remember(prediction(
				pending,
				11L,
				REVISION,
				EPOCH,
				ActionKind.SECONDARY_USE
		));
		state.clearForAuthorityBoundary();

		assertEquals(0, state.pendingCount());
		assertTrue(state.latest().isEmpty());
		assertEquals(2L, state.nextProbeId());
		assertEquals(2L, state.allocateProbeId());

		state.resetForSession();
		assertEquals(0, state.pendingCount());
		assertTrue(state.latest().isEmpty());
		assertEquals(0L, state.nextProbeId());
		assertEquals(0L, state.allocateProbeId());
	}

	@Test
	void pendingPredictionsStayBoundedAndEvictedResultsRemainDiagnostic() {
		ClientAimProbeState state = new ClientAimProbeState();
		for (long probeId = 0L; probeId <= 64L; probeId++) {
			assertEquals(probeId, state.allocateProbeId());
			state.remember(prediction(
					probeId,
					probeId,
					REVISION,
					EPOCH,
					ActionKind.PRIMARY_ACTION
			));
		}

		assertEquals(64, state.pendingCount());
		assertEquals(65L, state.nextProbeId());
		assertTrue(state.accept(
				result(0L, 0L, REVISION, EPOCH, ActionKind.PRIMARY_ACTION),
				runtime(REVISION, EPOCH)
		));
		assertTrue(state.latest().orElseThrow().local().isEmpty());
		assertEquals(64, state.pendingCount());

		assertTrue(state.accept(
				result(1L, 1L, REVISION, EPOCH, ActionKind.PRIMARY_ACTION),
				runtime(REVISION, EPOCH)
		));
		assertTrue(state.latest().orElseThrow().local().isPresent());
		assertEquals(63, state.pendingCount());
	}

	@Test
	void rejectedIdentityRevisionAndEpochDoNotMutatePendingState() {
		ClientAimProbeState state = new ClientAimProbeState();
		long probeId = state.allocateProbeId();
		state.remember(prediction(
				probeId,
				20L,
				REVISION,
				EPOCH,
				ActionKind.PRIMARY_ACTION
		));

		assertFalse(state.accept(
				result(probeId, 21L, REVISION, EPOCH, ActionKind.PRIMARY_ACTION),
				runtime(REVISION, EPOCH)
		));
		assertEquals(1, state.pendingCount());
		assertTrue(state.latest().isEmpty());

		assertFalse(state.accept(
				result(probeId, 20L, REVISION, EPOCH, ActionKind.SECONDARY_USE),
				runtime(REVISION, EPOCH)
		));
		assertEquals(1, state.pendingCount());

		assertFalse(state.accept(
				result(probeId, 20L, REVISION + 1L, EPOCH, ActionKind.PRIMARY_ACTION),
				runtime(REVISION, EPOCH)
		));
		assertEquals(1, state.pendingCount());

		assertFalse(state.accept(
				result(probeId, 20L, REVISION, EPOCH + 1L, ActionKind.PRIMARY_ACTION),
				runtime(REVISION, EPOCH)
		));
		assertEquals(1, state.pendingCount());
		assertTrue(state.latest().isEmpty());

		assertFalse(state.accept(
				result(probeId, 20L, REVISION, EPOCH, ActionKind.PRIMARY_ACTION),
				runtime(REVISION, EPOCH, false)
		));
		assertEquals(1, state.pendingCount());

		assertFalse(state.accept(
				result(probeId + 1L, 20L, REVISION, EPOCH, ActionKind.PRIMARY_ACTION),
				runtime(REVISION, EPOCH)
		));
		assertEquals(1, state.pendingCount());
		assertTrue(state.latest().isEmpty());

		assertTrue(state.accept(
				result(probeId, 20L, REVISION, EPOCH, ActionKind.PRIMARY_ACTION),
				runtime(REVISION, EPOCH)
		));
		assertEquals(0, state.pendingCount());
		assertTrue(state.latest().isPresent());
	}

	@Test
	void comparisonMeasuresOffsetDirectionTargetAndRegionIndependently() {
		ClientAimProbeState state = new ClientAimProbeState();
		long probeId = state.allocateProbeId();
		AimProbeHit localHit = blockHit(
				1,
				2,
				3,
				0.5,
				AimProbeRegionStatus.ACCEPTED
		);
		state.remember(new ClientAimProbeState.LocalPrediction(
				probeId,
				30L,
				REVISION,
				EPOCH,
				ActionKind.PRIMARY_ACTION,
				AimProbeStatus.OK,
				new SpreadSample(0.10, -0.20),
				new Direction3(0.0, 0.0, 1.0),
				localHit
		));
		AimProbeHit serverHit = blockHit(
				1,
				2,
				3,
				0.6,
				AimProbeRegionStatus.OUTSIDE
		);
		AimProbeResultS2C server = new AimProbeResultS2C(
				probeId,
				30L,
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
				serverHit
		);

		assertTrue(state.accept(server, runtime(REVISION, EPOCH)));
		ClientAimProbeState.Comparison comparison = state.latest().orElseThrow();
		assertEquals(0.05, comparison.offsetDelta(), EPSILON);
		assertEquals(Math.sqrt(0.4), comparison.directionDelta(), EPSILON);
		assertTrue(comparison.targetMatches());
		assertFalse(comparison.regionMatches());
		assertTrue(comparison.statusMatches());

		long secondProbeId = state.allocateProbeId();
		state.remember(prediction(
				secondProbeId,
				31L,
				REVISION,
				EPOCH,
				ActionKind.PRIMARY_ACTION
		));
		AimProbeResultS2C differentTarget = result(
				secondProbeId,
				31L,
				REVISION,
				EPOCH,
				ActionKind.PRIMARY_ACTION,
				blockHit(9, 2, 3, 0.5, AimProbeRegionStatus.ACCEPTED)
		);
		assertTrue(state.accept(differentTarget, runtime(REVISION, EPOCH)));
		ClientAimProbeState.Comparison targetComparison = state.latest().orElseThrow();
		assertFalse(targetComparison.targetMatches());
		assertTrue(targetComparison.regionMatches());
	}

	private static ClientAimProbeState.LocalPrediction prediction(
			long probeId,
			long moveSeq,
			long revision,
			long epoch,
			ActionKind actionKind
	) {
		return new ClientAimProbeState.LocalPrediction(
				probeId,
				moveSeq,
				revision,
				epoch,
				actionKind,
				AimProbeStatus.OK,
				new SpreadSample(0.10, -0.20),
				new Direction3(0.0, 0.0, 1.0),
				blockHit(1, 2, 3, 0.5, AimProbeRegionStatus.ACCEPTED)
		);
	}

	private static AimProbeResultS2C result(
			long probeId,
			long moveSeq,
			long revision,
			long epoch,
			ActionKind actionKind
	) {
		return result(
				probeId,
				moveSeq,
				revision,
				epoch,
				actionKind,
				blockHit(1, 2, 3, 0.5, AimProbeRegionStatus.ACCEPTED)
		);
	}

	private static AimProbeResultS2C result(
			long probeId,
			long moveSeq,
			long revision,
			long epoch,
			ActionKind actionKind,
			AimProbeHit hit
	) {
		return new AimProbeResultS2C(
				probeId,
				moveSeq,
				revision,
				epoch,
				actionKind,
				AimProbeStatus.OK,
				false,
				0.10,
				-0.20,
				0.0,
				0.0,
				1.0,
				hit
		);
	}

	private static AimProbeHit blockHit(
			int x,
			int y,
			int z,
			double hitX,
			AimProbeRegionStatus regionStatus
	) {
		return AimProbeHit.block(
				x,
				y,
				z,
				AimProbeFace.UP,
				hitX,
				0.75,
				0.5,
				regionStatus
		);
	}

	private static ClientRuntimeState.Snapshot runtime(long revision, long epoch) {
		return runtime(revision, epoch, true);
	}

	private static ClientRuntimeState.Snapshot runtime(
			long revision,
			long epoch,
			boolean authorityReady
	) {
		return new ClientRuntimeState.Snapshot(
				RuntimeMode.FULL,
				GameplayConfig.defaults(),
				ProtocolCapabilities.NONE,
				revision,
				epoch,
				1234L,
				authorityReady
		);
	}
}
