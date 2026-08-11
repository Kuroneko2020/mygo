package dev.reasonix.mygo.protocol;

import dev.reasonix.mygo.protocol.payload.SecondaryUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.SecondaryUseResultS2C;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecondaryUsePayloadTest {
	@Test
	void attemptAndResolvedResultRoundTrip() {
		SecondaryUseAttemptC2S attempt = request(7L, 12L, 3L, 2L);
		assertEquals(attempt, roundTrip(SecondaryUseAttemptC2S.CODEC, attempt));

		SecondaryUseResultS2C result = new SecondaryUseResultS2C(
				7L, 12L, 3L, 2L, ActionSettlementOutcome.AIM_ACCEPTED,
				false, 8L, ActionExecutionHand.MAIN_HAND,
				ActionExecutionBranch.BLOCK, true, 0.1, -0.2,
				0.0, 0.0, 1.0,
				AimProbeHit.block(
						4, 5, 6, AimProbeFace.UP, 4.5, 6.0, 6.5,
						AimProbeRegionStatus.ACCEPTED
				)
		);
		assertEquals(result, roundTrip(SecondaryUseResultS2C.CODEC, result));
		SecondaryUseResultS2C replay = result.asReplay();
		assertTrue(replay.replayed());
		assertEquals(replay, replay.asReplay());
	}

	@Test
	void technicalResultRoundTripsWithAnEmptyBody() {
		SecondaryUseAttemptC2S attempt = request(0L, 0L, 1L, 1L);
		SecondaryUseResultS2C result = SecondaryUseResultS2C.technical(
				attempt,
				ActionSettlementOutcome.REJECTED_SNAPSHOT,
				1L
		);
		assertEquals(result, roundTrip(SecondaryUseResultS2C.CODEC, result));
		assertFalse(result.outcome().hasResolvedAim());
		assertEquals(AimProbeHit.none(), result.hit());
	}

	@Test
	void secondaryUseRejectsPrimaryOnlyPredecessorOutcomes() {
		SecondaryUseAttemptC2S attempt = request(0L, 0L, 1L, 1L);
		ActionSettlementOutcome[] primaryOnlyOutcomes = {
				ActionSettlementOutcome.REJECTED_PREDECESSOR_BUSY,
				ActionSettlementOutcome.REJECTED_PREDECESSOR_RETRY,
				ActionSettlementOutcome.REJECTED_PREDECESSOR_MISMATCH
		};

		for (ActionSettlementOutcome outcome : primaryOnlyOutcomes) {
			assertThrows(
					IllegalArgumentException.class,
					() -> SecondaryUseResultS2C.technical(attempt, outcome, 1L)
			);
		}
	}

	@Test
	void constructorsRejectInvalidIdentityRotationAndBodyShapes() {
		assertThrows(IllegalArgumentException.class,
				() -> request(-1L, 0L, 1L, 1L));
		assertThrows(IllegalArgumentException.class,
				() -> new SecondaryUseAttemptC2S(1L, 0L, -1L, 1L, 1L, 0.0F, 0.0F));
		assertThrows(IllegalArgumentException.class,
				() -> new SecondaryUseAttemptC2S(1L, 0L, 0L, 0L, 1L, 0.0F, 0.0F));
		assertThrows(IllegalArgumentException.class,
				() -> new SecondaryUseAttemptC2S(1L, 0L, 0L, 1L, 0L, 0.0F, 0.0F));
		assertThrows(IllegalArgumentException.class,
				() -> new SecondaryUseAttemptC2S(1L, 0L, 0L, 1L, 1L, Float.NaN, 0.0F));
		assertThrows(IllegalArgumentException.class,
				() -> new SecondaryUseAttemptC2S(1L, 0L, 0L, 1L, 1L, 0.0F, 90.01F));

		assertThrows(IllegalArgumentException.class, () -> resolved(
				ActionSettlementOutcome.AIM_ACCEPTED,
				ActionExecutionHand.NONE,
				ActionExecutionBranch.BLOCK,
				AimProbeHit.miss(0.0, 0.0, 1.0)
		));
		assertThrows(IllegalArgumentException.class, () -> resolved(
				ActionSettlementOutcome.REJECTED_MISS,
				ActionExecutionHand.NONE,
				ActionExecutionBranch.NONE,
				AimProbeHit.block(0, 0, 0, AimProbeFace.UP, 0.5, 1.0, 0.5,
						AimProbeRegionStatus.ACCEPTED)
		));
		assertThrows(IllegalArgumentException.class, () -> resolved(
				ActionSettlementOutcome.REJECTED_REGION,
				ActionExecutionHand.NONE,
				ActionExecutionBranch.NONE,
				AimProbeHit.block(0, 0, 0, AimProbeFace.UP, 0.5, 1.0, 0.5,
						AimProbeRegionStatus.ACCEPTED)
		));
		assertThrows(IllegalArgumentException.class, () -> new SecondaryUseResultS2C(
				0L, 0L, 1L, 1L, ActionSettlementOutcome.INTERNAL_ERROR,
				false, 1L, ActionExecutionHand.NONE, ActionExecutionBranch.NONE,
				false, 0.1, 0.0, 0.0, 0.0, 0.0, AimProbeHit.none()
		));
	}

	@Test
	void actionEnumsHaveStableWireIds() {
		for (ActionSettlementOutcome value : ActionSettlementOutcome.values()) {
			assertEquals(value, ActionSettlementOutcome.fromWireId(value.wireId()));
		}
		for (ActionExecutionHand value : ActionExecutionHand.values()) {
			assertEquals(value, ActionExecutionHand.fromWireId(value.wireId()));
		}
		for (ActionExecutionBranch value : ActionExecutionBranch.values()) {
			assertEquals(value, ActionExecutionBranch.fromWireId(value.wireId()));
		}
		assertThrows(IllegalArgumentException.class,
				() -> ActionSettlementOutcome.fromWireId(12));
		assertThrows(IllegalArgumentException.class,
				() -> ActionExecutionHand.fromWireId(3));
		assertThrows(IllegalArgumentException.class,
				() -> ActionExecutionBranch.fromWireId(4));
	}

	private static SecondaryUseAttemptC2S request(
			long actionId,
			long moveSeq,
			long revision,
			long epoch
	) {
		return new SecondaryUseAttemptC2S(
				0x1234_5678_9abc_def0L,
				actionId,
				moveSeq,
				revision,
				epoch,
				-721.5F,
				45.0F
		);
	}

	private static SecondaryUseResultS2C resolved(
			ActionSettlementOutcome outcome,
			ActionExecutionHand hand,
			ActionExecutionBranch branch,
			AimProbeHit hit
	) {
		return new SecondaryUseResultS2C(
				0L, 0L, 1L, 1L, outcome, false, 1L,
				hand, branch, false, 0.0, 0.0, 0.0, 0.0, 1.0, hit
		);
	}

	private static <T> T roundTrip(
			net.minecraft.network.codec.StreamCodec<FriendlyByteBuf, T> codec,
			T value
	) {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			codec.encode(buffer, value);
			return codec.decode(buffer);
		} finally {
			buffer.release();
		}
	}
}
