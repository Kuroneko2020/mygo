package dev.reasonix.mygo.protocol;

import dev.reasonix.mygo.protocol.payload.PrimaryActionAttemptC2S;
import dev.reasonix.mygo.protocol.payload.PrimaryActionResultS2C;
import dev.reasonix.mygo.protocol.payload.PrimaryMiningEndedS2C;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrimaryActionPayloadTest {
	@Test
	void attemptBlockResultAndMiningEndRoundTrip() {
		PrimaryActionAttemptC2S attempt = request(
				7L, 12L, 3L, 2L, PrimaryActionPhase.HELD_MINING_ATTEMPT
		);
		assertEquals(attempt, roundTrip(PrimaryActionAttemptC2S.CODEC, attempt));
		assertEquals(PrimaryActionAttemptC2S.NO_PREDECESSOR, attempt.predecessorActionId());

		PrimaryActionResultS2C result = blockResult(attempt);
		assertEquals(result, roundTrip(PrimaryActionResultS2C.CODEC, result));
		assertTrue(result.matches(attempt));
		assertTrue(result.asReplay().replayed());
		assertEquals(result.asReplay(), result.asReplay().asReplay());

		PrimaryMiningEndedS2C ended = PrimaryMiningEndedS2C.from(
				PrimaryMiningLease.from(attempt, result),
				PrimaryMiningEndReason.BROKEN,
				1
		);
		assertEquals(ended, roundTrip(PrimaryMiningEndedS2C.CODEC, ended));
	}

	@Test
	void predecessorIdentityRoundTripsAndRequiresAnEarlierHeldMiningAction() {
		PrimaryActionAttemptC2S pipelined = new PrimaryActionAttemptC2S(
				0x1234_5678_9abc_def0L,
				7L,
				3L,
				12L,
				3L,
				2L,
				PrimaryActionPhase.HELD_MINING_ATTEMPT,
				-721.5F,
				45.0F
		);
		assertEquals(3L, pipelined.predecessorActionId());
		assertEquals(pipelined, roundTrip(PrimaryActionAttemptC2S.CODEC, pipelined));

		assertThrows(IllegalArgumentException.class, () -> new PrimaryActionAttemptC2S(
				1L, 1L, 0L, 0L, 1L, 1L,
				PrimaryActionPhase.INITIAL_CLICK, 0.0F, 0.0F
		));
		assertThrows(IllegalArgumentException.class, () -> new PrimaryActionAttemptC2S(
				1L, 7L, 7L, 0L, 1L, 1L,
				PrimaryActionPhase.HELD_MINING_ATTEMPT, 0.0F, 0.0F
		));
		assertThrows(IllegalArgumentException.class, () -> new PrimaryActionAttemptC2S(
				1L, 7L, 8L, 0L, 1L, 1L,
				PrimaryActionPhase.HELD_MINING_ATTEMPT, 0.0F, 0.0F
		));
		assertThrows(IllegalArgumentException.class, () -> new PrimaryActionAttemptC2S(
				1L, 7L, -2L, 0L, 1L, 1L,
				PrimaryActionPhase.HELD_MINING_ATTEMPT, 0.0F, 0.0F
		));
	}

	@Test
	void initialEntityAndTechnicalResultsRoundTrip() {
		PrimaryActionAttemptC2S initial = request(
				0L, 0L, 1L, 1L, PrimaryActionPhase.INITIAL_CLICK
		);
		PrimaryActionResultS2C entity = new PrimaryActionResultS2C(
				0L, 0L, 1L, 1L, ActionSettlementOutcome.AIM_ACCEPTED,
				false, 1L, ActionExecutionBranch.ENTITY,
				0.25, 0.1, -0.1, 0.0, 0.0, 1.0,
				AimProbeHit.entity(
						UUID.fromString("12345678-1234-5678-9abc-def012345678"),
						1.0, 2.0, 3.0
				)
		);
		assertEquals(entity, roundTrip(PrimaryActionResultS2C.CODEC, entity));

		PrimaryActionResultS2C technical = PrimaryActionResultS2C.technical(
				initial,
				ActionSettlementOutcome.REJECTED_SNAPSHOT,
				1L
		);
		assertEquals(technical, roundTrip(PrimaryActionResultS2C.CODEC, technical));
		assertFalse(technical.outcome().hasResolvedAim());
		assertEquals(AimProbeHit.none(), technical.hit());
	}

	@Test
	void predecessorOutcomesUseStableWireIdsAndEmptyPrimaryBodies() {
		PrimaryActionAttemptC2S held = request(
				7L, 12L, 3L, 2L, PrimaryActionPhase.HELD_MINING_ATTEMPT
		);
		ActionSettlementOutcome[] outcomes = {
				ActionSettlementOutcome.REJECTED_PREDECESSOR_BUSY,
				ActionSettlementOutcome.REJECTED_PREDECESSOR_RETRY,
				ActionSettlementOutcome.REJECTED_PREDECESSOR_MISMATCH
		};
		int[] wireIds = {9, 10, 11};

		for (int index = 0; index < outcomes.length; index++) {
			ActionSettlementOutcome outcome = outcomes[index];
			assertEquals(wireIds[index], outcome.wireId());
			assertTrue(outcome.isPrimaryOnly());
			assertFalse(outcome.hasResolvedAim());

			PrimaryActionResultS2C result = PrimaryActionResultS2C.technical(
					held,
					outcome,
					8L
			);
			assertEquals(ActionExecutionBranch.NONE, result.branch());
			assertEquals(0.0, result.sampledSlope());
			assertEquals(0.0, result.offsetX());
			assertEquals(0.0, result.offsetY());
			assertEquals(0.0, result.directionX());
			assertEquals(0.0, result.directionY());
			assertEquals(0.0, result.directionZ());
			assertEquals(AimProbeHit.none(), result.hit());
			assertEquals(result, roundTrip(PrimaryActionResultS2C.CODEC, result));
		}
		assertFalse(ActionSettlementOutcome.REJECTED_SNAPSHOT.isPrimaryOnly());
	}

	@Test
	void constructorsRejectInvalidAttemptAndResolvedShapes() {
		assertThrows(IllegalArgumentException.class, () -> request(
				-1L, 0L, 1L, 1L, PrimaryActionPhase.INITIAL_CLICK
		));
		assertThrows(NullPointerException.class, () -> new PrimaryActionAttemptC2S(
				1L, 0L, 0L, 1L, 1L, null, 0.0F, 0.0F
		));
		assertThrows(IllegalArgumentException.class, () -> new PrimaryActionAttemptC2S(
				1L, 0L, 0L, 1L, 1L,
				PrimaryActionPhase.INITIAL_CLICK, Float.NaN, 0.0F
		));
		assertThrows(IllegalArgumentException.class, () -> new PrimaryActionAttemptC2S(
				1L, 0L, 0L, 1L, 1L,
				PrimaryActionPhase.INITIAL_CLICK, 0.0F, 90.01F
		));

		assertThrows(IllegalArgumentException.class, () -> resolved(
				ActionSettlementOutcome.AIM_ACCEPTED,
				ActionExecutionBranch.BLOCK,
				0.1, 0.2,
				AimProbeHit.block(0, 0, 0, AimProbeFace.UP,
						0.5, 1.0, 0.5, AimProbeRegionStatus.ACCEPTED)
		));
		assertThrows(IllegalArgumentException.class, () -> new PrimaryActionResultS2C(
				0L, 0L, 1L, 1L, ActionSettlementOutcome.AIM_ACCEPTED,
				false, 1L, ActionExecutionBranch.BLOCK,
				0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
				AimProbeHit.block(0, 0, 0, AimProbeFace.UP,
						0.5, 1.0, 0.5, AimProbeRegionStatus.ACCEPTED)
		));
		assertThrows(IllegalArgumentException.class, () -> resolved(
				ActionSettlementOutcome.AIM_ACCEPTED,
				ActionExecutionBranch.BLOCK,
				0.0, 0.0,
				AimProbeHit.block(0, 0, 0, AimProbeFace.UP,
						0.5, 1.0, 0.5, AimProbeRegionStatus.OUTSIDE)
		));
		assertThrows(IllegalArgumentException.class, () -> resolved(
				ActionSettlementOutcome.AIM_ACCEPTED,
				ActionExecutionBranch.ITEM,
				0.0, 0.0,
				AimProbeHit.miss(0.0, 0.0, 1.0)
		));
		assertThrows(IllegalArgumentException.class, () -> resolved(
				ActionSettlementOutcome.REJECTED_MISS,
				ActionExecutionBranch.BLOCK,
				0.0, 0.0,
				AimProbeHit.miss(0.0, 0.0, 1.0)
		));
		assertThrows(IllegalArgumentException.class, () -> resolved(
				ActionSettlementOutcome.REJECTED_REGION,
				ActionExecutionBranch.NONE,
				0.0, 0.0,
				AimProbeHit.block(0, 0, 0, AimProbeFace.UP,
						0.5, 1.0, 0.5, AimProbeRegionStatus.ACCEPTED)
		));
		assertThrows(IllegalArgumentException.class, () -> new PrimaryActionResultS2C(
				0L, 0L, 1L, 1L, ActionSettlementOutcome.INTERNAL_ERROR,
				false, 1L, ActionExecutionBranch.NONE,
				0.1, 0.0, 0.0, 0.0, 0.0, 0.0, AimProbeHit.none()
		));
		assertThrows(IllegalArgumentException.class, () -> new PrimaryMiningEndedS2C(
				1L, 0L, 0L, 1L, 1L, 0, 0, 0, AimProbeFace.NONE,
				PrimaryMiningEndReason.BROKEN, 0
		));
		assertThrows(IllegalArgumentException.class, () -> new PrimaryMiningEndedS2C(
				1L, 0L, 0L, 1L, 1L, 0, 0, 0, AimProbeFace.UP,
				PrimaryMiningEndReason.BROKEN, -1
		));
	}

	@Test
	void primaryEnumsHaveStableWireIds() {
		for (PrimaryActionPhase value : PrimaryActionPhase.values()) {
			assertEquals(value, PrimaryActionPhase.fromWireId(value.wireId()));
		}
		for (PrimaryMiningEndReason value : PrimaryMiningEndReason.values()) {
			assertEquals(value, PrimaryMiningEndReason.fromWireId(value.wireId()));
		}
		assertThrows(IllegalArgumentException.class,
				() -> PrimaryActionPhase.fromWireId(2));
		assertThrows(IllegalArgumentException.class,
				() -> PrimaryMiningEndReason.fromWireId(9));
	}

	private static PrimaryActionAttemptC2S request(
			long actionId,
			long moveSeq,
			long revision,
			long epoch,
			PrimaryActionPhase phase
	) {
		return new PrimaryActionAttemptC2S(
				0x1234_5678_9abc_def0L,
				actionId,
				moveSeq,
				revision,
				epoch,
				phase,
				-721.5F,
				45.0F
		);
	}

	private static PrimaryActionResultS2C blockResult(
			PrimaryActionAttemptC2S request
	) {
		return new PrimaryActionResultS2C(
				request.actionId(), request.moveSeq(), request.configRevision(),
				request.authorityEpoch(), ActionSettlementOutcome.AIM_ACCEPTED,
				false, request.actionId() + 1L, ActionExecutionBranch.BLOCK,
				0.3, 0.1, -0.2, 0.0, 0.0, 1.0,
				AimProbeHit.block(
						4, 5, 6, AimProbeFace.UP, 4.5, 6.0, 6.5,
						AimProbeRegionStatus.ACCEPTED
				)
		);
	}

	private static PrimaryActionResultS2C resolved(
			ActionSettlementOutcome outcome,
			ActionExecutionBranch branch,
			double sampledSlope,
			double offsetX,
			AimProbeHit hit
	) {
		return new PrimaryActionResultS2C(
				0L, 0L, 1L, 1L, outcome, false, 1L, branch,
				sampledSlope, offsetX, 0.0, 0.0, 0.0, 1.0, hit
		);
	}

	private static <T> T roundTrip(StreamCodec<FriendlyByteBuf, T> codec, T value) {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			codec.encode(buffer, value);
			return codec.decode(buffer);
		} finally {
			buffer.release();
		}
	}
}
