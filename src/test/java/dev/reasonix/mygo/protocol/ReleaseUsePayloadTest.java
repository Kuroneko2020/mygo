package dev.reasonix.mygo.protocol;

import dev.reasonix.mygo.protocol.payload.ReleaseUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.ReleaseUseResultS2C;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReleaseUsePayloadTest {
	@Test
	void attemptAndFiredResultRoundTripWithLiteralIdentity() {
		ReleaseUseAttemptC2S attempt = request();
		assertEquals(attempt, roundTrip(ReleaseUseAttemptC2S.CODEC, attempt));

		ReleaseUseResultS2C result = resolved(ReleaseUseOutcome.FIRED, 2);
		assertEquals(result, roundTrip(ReleaseUseResultS2C.CODEC, result));
		assertTrue(result.matches(attempt));
		assertTrue(result.asReplay().replayed());
		assertEquals(result.asReplay(), result.asReplay().asReplay());
	}

	@Test
	void notFiredAndTechnicalResultsRoundTripWithRequiredShapes() {
		ReleaseUseResultS2C notFired = resolved(ReleaseUseOutcome.NOT_FIRED, 0);
		assertEquals(notFired, roundTrip(ReleaseUseResultS2C.CODEC, notFired));

		ReleaseUseResultS2C technical = ReleaseUseResultS2C.technical(
				request(), ReleaseUseOutcome.REJECTED_STATE, 8L
		);
		assertEquals(technical, roundTrip(ReleaseUseResultS2C.CODEC, technical));
		assertFalse(technical.outcome().hasResolvedAim());
		assertEquals(0, technical.projectileCount());
		assertEquals(0.0, technical.sampledSlope());
		assertEquals(0.0, technical.directionX());
		assertEquals(0.0, technical.directionY());
		assertEquals(0.0, technical.directionZ());
	}

	@Test
	void constructorsRejectInvalidIdentitiesAndAttemptAngles() {
		assertThrows(IllegalArgumentException.class, () -> new ReleaseUseAttemptC2S(
				1L, -1L, 11L, 3L, 4L, 0.0F, 0.0F
		));
		assertThrows(IllegalArgumentException.class, () -> new ReleaseUseAttemptC2S(
				1L, 7L, -1L, 3L, 4L, 0.0F, 0.0F
		));
		assertThrows(IllegalArgumentException.class, () -> new ReleaseUseAttemptC2S(
				1L, 7L, 11L, 0L, 4L, 0.0F, 0.0F
		));
		assertThrows(IllegalArgumentException.class, () -> new ReleaseUseAttemptC2S(
				1L, 7L, 11L, 3L, 0L, 0.0F, 0.0F
		));
		assertThrows(IllegalArgumentException.class, () -> new ReleaseUseAttemptC2S(
				1L, 7L, 11L, 3L, 4L, Float.NaN, 0.0F
		));
		assertThrows(IllegalArgumentException.class, () -> new ReleaseUseAttemptC2S(
				1L, 7L, 11L, 3L, 4L, 0.0F, 90.01F
		));

		assertThrows(IllegalArgumentException.class, () -> new ReleaseUseResultS2C(
				7L, 11L, 3L, 4L, ReleaseUseOutcome.FIRED, false, -1L,
				1, 0.25, 0.1, -0.1, 0.0, 0.0, 1.0
		));
	}

	@Test
	void constructorsRejectInvalidResolvedAndTechnicalBodies() {
		assertThrows(IllegalArgumentException.class, () -> new ReleaseUseResultS2C(
				7L, 11L, 3L, 4L, ReleaseUseOutcome.FIRED, false, 8L,
				1, 0.25, 0.1, -0.1, 0.0, 0.0, 0.5
		));
		assertThrows(IllegalArgumentException.class, () -> new ReleaseUseResultS2C(
				7L, 11L, 3L, 4L, ReleaseUseOutcome.FIRED, false, 8L,
				1, 0.1, 0.2, 0.0, 0.0, 0.0, 1.0
		));
		assertThrows(IllegalArgumentException.class, () ->
				resolved(ReleaseUseOutcome.FIRED, 0));
		assertThrows(IllegalArgumentException.class, () ->
				resolved(ReleaseUseOutcome.NOT_FIRED, 1));
		assertThrows(IllegalArgumentException.class, () -> new ReleaseUseResultS2C(
				7L, 11L, 3L, 4L, ReleaseUseOutcome.REJECTED_ACTION, false, 8L,
				0, 0.25, 0.1, -0.1, 0.0, 0.0, 1.0
		));
		assertThrows(IllegalArgumentException.class, () -> new ReleaseUseResultS2C(
				7L, 11L, 3L, 4L, ReleaseUseOutcome.INTERNAL_ERROR, false, 8L,
				1, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0
		));
	}

	@Test
	void outcomeWireIdsAreStable() {
		assertEquals(0, ReleaseUseOutcome.FIRED.wireId());
		assertEquals(1, ReleaseUseOutcome.NOT_FIRED.wireId());
		assertEquals(2, ReleaseUseOutcome.REJECTED_ACTION.wireId());
		assertEquals(3, ReleaseUseOutcome.REJECTED_STATE.wireId());
		assertEquals(4, ReleaseUseOutcome.INTERNAL_ERROR.wireId());
		for (ReleaseUseOutcome outcome : ReleaseUseOutcome.values()) {
			assertEquals(outcome, ReleaseUseOutcome.fromWireId(outcome.wireId()));
		}
		assertThrows(IllegalArgumentException.class,
				() -> ReleaseUseOutcome.fromWireId(5));
	}

	@Test
	void releaseUsePayloadsPreserveTheirStage9BIdentifiersAndRecordLayouts() {
		assertEquals("mygo:release_use_attempt", ReleaseUseAttemptC2S.TYPE.id().toString());
		assertEquals("mygo:release_use_result", ReleaseUseResultS2C.TYPE.id().toString());
		assertEquals(
				List.of(
						"sessionSeed", "actionId", "moveSeq", "configRevision",
						"authorityEpoch", "clickYaw", "clickPitch"
				),
				componentNames(ReleaseUseAttemptC2S.class)
		);
		assertEquals(
				List.of(
						"actionId", "moveSeq", "configRevision", "authorityEpoch",
						"outcome", "replayed", "expectedNextActionId", "projectileCount",
						"sampledSlope", "offsetX", "offsetY", "directionX", "directionY",
						"directionZ"
				),
				componentNames(ReleaseUseResultS2C.class)
		);
	}

	private static ReleaseUseAttemptC2S request() {
		return new ReleaseUseAttemptC2S(
				0x1234_5678_9abc_def0L,
				7L,
				11L,
				3L,
				4L,
				-721.5F,
				45.0F
		);
	}

	private static ReleaseUseResultS2C resolved(
			ReleaseUseOutcome outcome,
			int projectileCount
	) {
		return new ReleaseUseResultS2C(
				7L, 11L, 3L, 4L, outcome, false, 8L,
				projectileCount, 0.25, 0.1, -0.1,
				0.0, 0.0, 1.0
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

	private static List<String> componentNames(Class<?> recordType) {
		return Arrays.stream(recordType.getRecordComponents())
				.map(RecordComponent::getName)
				.toList();
	}
}
