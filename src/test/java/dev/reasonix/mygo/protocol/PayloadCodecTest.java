package dev.reasonix.mygo.protocol;

import dev.reasonix.mygo.accuracy.AccuracyComputation;
import dev.reasonix.mygo.accuracy.AccuracyMath;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.config.MyGoConfigJson;
import dev.reasonix.mygo.protocol.payload.AccuracySnapshotS2C;
import dev.reasonix.mygo.protocol.payload.AimProbeC2S;
import dev.reasonix.mygo.protocol.payload.AimProbeResultS2C;
import dev.reasonix.mygo.protocol.payload.AuthorityBoundaryS2C;
import dev.reasonix.mygo.protocol.payload.HandshakeAckC2S;
import dev.reasonix.mygo.protocol.payload.HandshakeHelloS2C;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PayloadCodecTest {
	@Test
	void helloAndAckRoundTripWithoutStartingMinecraft() {
		HandshakeHelloS2C hello = new HandshakeHelloS2C(
				MyGoProtocol.PROTOCOL_MAJOR,
				5,
				ProtocolCapabilities.PREVIEW_ONLY.bits(),
				ProtocolCapabilities.PREVIEW_ONLY.bits(),
				Long.MIN_VALUE,
				9L,
				MyGoConfigJson.encodeGameplay(GameplayConfig.defaults())
		);
		FriendlyByteBuf helloBuffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			HandshakeHelloS2C.CODEC.encode(helloBuffer, hello);
			assertEquals(hello, HandshakeHelloS2C.CODEC.decode(helloBuffer));
		} finally {
			helloBuffer.release();
		}

		HandshakeAckC2S ack = new HandshakeAckC2S(
				MyGoProtocol.PROTOCOL_MAJOR,
				MyGoProtocol.PROTOCOL_MINOR,
				ProtocolCapabilities.PREVIEW_ONLY.bits(),
				Long.MAX_VALUE,
				9L,
				HandshakeResultCode.ACCEPTED
		);
		FriendlyByteBuf ackBuffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			HandshakeAckC2S.CODEC.encode(ackBuffer, ack);
			assertEquals(ack, HandshakeAckC2S.CODEC.decode(ackBuffer));
		} finally {
			ackBuffer.release();
		}
	}

	@Test
	void helloConstructorEnforcesConfigEnvelopeLimit() {
		String oversized = "x".repeat(MyGoProtocol.MAX_CONFIG_JSON_LENGTH + 1);
		assertThrows(
				IllegalArgumentException.class,
				() -> new HandshakeHelloS2C(1, 0, 0L, 0L, 0L, 1L, oversized)
		);
	}

	@Test
	void authoritativeAccuracySnapshotRoundTripsWithoutStartingMinecraft() {
		AccuracyComputation computation = AccuracyMath.computeWithMovementScale(
				0.2,
				-0.1,
				0.3,
				true,
				0.04,
				0.05,
				0.75,
				GameplayConfig.defaults().accuracy()
		);
		AccuracySnapshotS2C payload = new AccuracySnapshotS2C(new AccuracySnapshot(
				12L,
				345L,
				7L,
				2L,
				99,
				0.2,
				0.3,
				-0.1,
				-1.0,
				0.0,
				true,
				false,
				SupportKind.AIRBORNE,
				RecoveryMode.COUNTER_STOP,
				0.6,
				0.6,
				0.75,
				0.8,
				0.9,
				computation
		));

		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			AccuracySnapshotS2C.CODEC.encode(buffer, payload);
			assertEquals(payload, AccuracySnapshotS2C.CODEC.decode(buffer));
		} finally {
			buffer.release();
		}
	}

	@Test
	void authorityBoundaryRoundTripsAndRejectsInvalidEpochs() {
		AuthorityBoundaryS2C payload = new AuthorityBoundaryS2C(
				7L,
				3L,
				Long.MIN_VALUE,
				MyGoProtocol.INITIAL_ACTION_ID
		);
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			AuthorityBoundaryS2C.CODEC.encode(buffer, payload);
			assertEquals(payload, AuthorityBoundaryS2C.CODEC.decode(buffer));
		} finally {
			buffer.release();
		}
		assertThrows(
				IllegalArgumentException.class,
				() -> new AuthorityBoundaryS2C(0L, 1L, 2L, 0L)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> new AuthorityBoundaryS2C(1L, 0L, 2L, 0L)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> new AuthorityBoundaryS2C(1L, 1L, 2L, 1L)
		);
	}

	@Test
	void aimProbeRequestAndResultRoundTripWithoutStartingMinecraft() {
		AimProbeC2S request = new AimProbeC2S(
				Long.MAX_VALUE,
				37L,
				9L,
				4L,
				ActionKind.SECONDARY_USE,
				-721.5F,
				90.0F
		);
		FriendlyByteBuf requestBuffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			AimProbeC2S.CODEC.encode(requestBuffer, request);
			assertEquals(request, AimProbeC2S.CODEC.decode(requestBuffer));
		} finally {
			requestBuffer.release();
		}

		AimProbeResultS2C result = new AimProbeResultS2C(
				request.probeId(),
				request.moveSeq(),
				request.configRevision(),
				request.authorityEpoch(),
				request.actionKind(),
				AimProbeStatus.OK,
				false,
				0.125,
				-0.25,
				0.0,
				0.0,
				1.0,
				AimProbeHit.block(
						12,
						-64,
						99,
						AimProbeFace.UP,
						12.25,
						-63.0,
						99.75,
						AimProbeRegionStatus.OUTSIDE
				)
		);
		FriendlyByteBuf resultBuffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			AimProbeResultS2C.CODEC.encode(resultBuffer, result);
			assertEquals(result, AimProbeResultS2C.CODEC.decode(resultBuffer));
		} finally {
			resultBuffer.release();
		}

		AimProbeResultS2C rejected = AimProbeResultS2C.rejected(
				request,
				AimProbeStatus.SNAPSHOT_EXPIRED
		).asReplay();
		FriendlyByteBuf rejectedBuffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			AimProbeResultS2C.CODEC.encode(rejectedBuffer, rejected);
			assertEquals(rejected, AimProbeResultS2C.CODEC.decode(rejectedBuffer));
		} finally {
			rejectedBuffer.release();
		}
	}

	@Test
	void aimProbeRequestRejectsInvalidIdentityKindsAndRotations() {
		assertThrows(IllegalArgumentException.class, () -> request(-1L, 0L, 1L, 1L,
				ActionKind.PRIMARY_ACTION, 0.0F, 0.0F));
		assertThrows(IllegalArgumentException.class, () -> request(0L, -1L, 1L, 1L,
				ActionKind.PRIMARY_ACTION, 0.0F, 0.0F));
		assertThrows(IllegalArgumentException.class, () -> request(0L, 0L, 0L, 1L,
				ActionKind.PRIMARY_ACTION, 0.0F, 0.0F));
		assertThrows(IllegalArgumentException.class, () -> request(0L, 0L, 1L, 0L,
				ActionKind.PRIMARY_ACTION, 0.0F, 0.0F));
		assertThrows(NullPointerException.class, () -> request(0L, 0L, 1L, 1L,
				null, 0.0F, 0.0F));
		assertThrows(IllegalArgumentException.class, () -> request(0L, 0L, 1L, 1L,
				ActionKind.RELEASE_USE, 0.0F, 0.0F));
		assertThrows(IllegalArgumentException.class, () -> request(0L, 0L, 1L, 1L,
				ActionKind.PROJECTILE_USE, 0.0F, 0.0F));
		assertThrows(IllegalArgumentException.class, () -> request(0L, 0L, 1L, 1L,
				ActionKind.PRIMARY_ACTION, Float.NaN, 0.0F));
		assertThrows(IllegalArgumentException.class, () -> request(0L, 0L, 1L, 1L,
				ActionKind.PRIMARY_ACTION, Float.POSITIVE_INFINITY, 0.0F));
		assertThrows(IllegalArgumentException.class, () -> request(0L, 0L, 1L, 1L,
				ActionKind.PRIMARY_ACTION, 0.0F, Float.NaN));
		assertThrows(IllegalArgumentException.class, () -> request(0L, 0L, 1L, 1L,
				ActionKind.PRIMARY_ACTION, 0.0F, -90.001F));
		assertThrows(IllegalArgumentException.class, () -> request(0L, 0L, 1L, 1L,
				ActionKind.PRIMARY_ACTION, 0.0F, 90.001F));

		assertEquals(-90.0F, request(0L, 0L, 1L, 1L,
				ActionKind.PRIMARY_ACTION, Float.MAX_VALUE, -90.0F).pitch());
		assertEquals(90.0F, request(0L, 0L, 1L, 1L,
				ActionKind.SECONDARY_USE, -Float.MAX_VALUE, 90.0F).pitch());
	}

	@Test
	void aimProbeResultRejectsInvalidBodies() {
		AimProbeHit miss = AimProbeHit.miss(1.0, 2.0, 3.0);

		assertThrows(IllegalArgumentException.class, () -> result(-1L, 0L, 1L, 1L,
				ActionKind.PRIMARY_ACTION, AimProbeStatus.OK, 0.0, 0.0,
				0.0, 0.0, 1.0, miss));
		assertThrows(IllegalArgumentException.class, () -> result(0L, -1L, 1L, 1L,
				ActionKind.PRIMARY_ACTION, AimProbeStatus.OK, 0.0, 0.0,
				0.0, 0.0, 1.0, miss));
		assertThrows(IllegalArgumentException.class, () -> result(0L, 0L, 0L, 1L,
				ActionKind.PRIMARY_ACTION, AimProbeStatus.OK, 0.0, 0.0,
				0.0, 0.0, 1.0, miss));
		assertThrows(IllegalArgumentException.class, () -> result(0L, 0L, 1L, 0L,
				ActionKind.PRIMARY_ACTION, AimProbeStatus.OK, 0.0, 0.0,
				0.0, 0.0, 1.0, miss));
		assertThrows(IllegalArgumentException.class, () -> result(0L, 0L, 1L, 1L,
				ActionKind.RELEASE_USE, AimProbeStatus.OK, 0.0, 0.0,
				0.0, 0.0, 1.0, miss));
		assertThrows(IllegalArgumentException.class, () -> result(0L, 0L, 1L, 1L,
				ActionKind.PRIMARY_ACTION, AimProbeStatus.OK, Double.NaN, 0.0,
				0.0, 0.0, 1.0, miss));
		assertThrows(IllegalArgumentException.class, () -> result(0L, 0L, 1L, 1L,
				ActionKind.PRIMARY_ACTION, AimProbeStatus.OK, 0.0, 0.0,
				Double.POSITIVE_INFINITY, 0.0, 1.0, miss));
		assertThrows(IllegalArgumentException.class, () -> result(0L, 0L, 1L, 1L,
				ActionKind.PRIMARY_ACTION, AimProbeStatus.OK, 0.0, 0.0,
				0.0, 0.0, 0.5, miss));
		assertThrows(IllegalArgumentException.class, () -> result(0L, 0L, 1L, 1L,
				ActionKind.PRIMARY_ACTION, AimProbeStatus.OK, 0.0, 0.0,
				0.0, 0.0, 1.0, AimProbeHit.none()));
		assertThrows(IllegalArgumentException.class, () -> result(0L, 0L, 1L, 1L,
				ActionKind.PRIMARY_ACTION, AimProbeStatus.SNAPSHOT_MISSING, 0.01, 0.0,
				0.0, 0.0, 0.0, AimProbeHit.none()));
		assertThrows(IllegalArgumentException.class, () -> result(0L, 0L, 1L, 1L,
				ActionKind.PRIMARY_ACTION, AimProbeStatus.SNAPSHOT_MISSING, 0.0, 0.0,
				0.0, 0.0, 0.0, miss));

		AimProbeC2S request = request(0L, 0L, 1L, 1L,
				ActionKind.PRIMARY_ACTION, 0.0F, 0.0F);
		assertThrows(
				IllegalArgumentException.class,
				() -> AimProbeResultS2C.rejected(request, AimProbeStatus.OK)
		);
	}

	@Test
	void snapshotEnumsUseStableWireIdsAndRejectUnknownValues() {
		assertEquals(SupportKind.SOLID_GROUND, SupportKind.fromWireId(0));
		assertEquals(SupportKind.AIRBORNE, SupportKind.fromWireId(5));
		assertEquals(RecoveryMode.NONE, RecoveryMode.fromWireId(0));
		assertEquals(RecoveryMode.COUNTER_STOP, RecoveryMode.fromWireId(2));
		assertThrows(IllegalArgumentException.class, () -> SupportKind.fromWireId(6));
		assertThrows(IllegalArgumentException.class, () -> RecoveryMode.fromWireId(3));
	}

	private static AimProbeC2S request(
			long probeId,
			long moveSeq,
			long configRevision,
			long authorityEpoch,
			ActionKind actionKind,
			float yaw,
			float pitch
	) {
		return new AimProbeC2S(
				probeId,
				moveSeq,
				configRevision,
				authorityEpoch,
				actionKind,
				yaw,
				pitch
		);
	}

	private static AimProbeResultS2C result(
			long probeId,
			long moveSeq,
			long configRevision,
			long authorityEpoch,
			ActionKind actionKind,
			AimProbeStatus status,
			double offsetX,
			double offsetY,
			double directionX,
			double directionY,
			double directionZ,
			AimProbeHit hit
	) {
		return new AimProbeResultS2C(
				probeId,
				moveSeq,
				configRevision,
				authorityEpoch,
				actionKind,
				status,
				false,
				offsetX,
				offsetY,
				directionX,
				directionY,
				directionZ,
				hit
		);
	}
}
