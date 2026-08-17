package dev.reasonix.mygo.protocol;

import dev.reasonix.mygo.config.DecodedConfig;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.config.MyGoConfigException;
import dev.reasonix.mygo.config.MyGoConfigJson;
import dev.reasonix.mygo.protocol.payload.HandshakeAckC2S;
import dev.reasonix.mygo.protocol.payload.HandshakeHelloS2C;

/** Side-effect-free validation shared by configuration networking and tests. */
public final class MyGoHandshake {
	private MyGoHandshake() {
	}

	public static ClientHandshakeDecision validateHello(
			HandshakeHelloS2C hello,
			ProtocolCapabilities clientCapabilities
	) {
		if (!MyGoProtocol.isCompatible(hello.protocolMajor(), hello.protocolMinor())) {
			return ClientHandshakeDecision.rejected(
					HandshakeResultCode.PROTOCOL_MISMATCH,
					"unsupported protocol " + hello.protocolMajor() + "." + hello.protocolMinor()
			);
		}
		if (hello.configRevision() <= 0L) {
			return ClientHandshakeDecision.rejected(
					HandshakeResultCode.INVALID_HANDSHAKE,
					"config revision must be positive"
			);
		}

		ProtocolCapabilities required = new ProtocolCapabilities(
				hello.requiredClientCapabilities()
		);
		ProtocolCapabilities serverCapabilities = new ProtocolCapabilities(
				hello.serverCapabilities()
		);
		if (!serverCapabilities.containsAll(required)) {
			return ClientHandshakeDecision.rejected(
					HandshakeResultCode.INVALID_HANDSHAKE,
					"server requires a capability it did not offer"
			);
		}
		if (!clientCapabilities.containsAll(required)) {
			return ClientHandshakeDecision.rejected(
					HandshakeResultCode.REQUIRED_CAPABILITY_MISSING,
					"required capability is unavailable"
			);
		}

		GameplayConfig gameplay;
		try {
			DecodedConfig<GameplayConfig> decoded = MyGoConfigJson.decodeGameplay(
					hello.gameplayConfigJson()
			);
			gameplay = decoded.value();
			if (decoded.migrated()) {
				return ClientHandshakeDecision.rejected(
						HandshakeResultCode.INVALID_GAMEPLAY_CONFIG,
						"wire configuration must already use the current format"
				);
			}
		} catch (MyGoConfigException exception) {
			return ClientHandshakeDecision.rejected(
					HandshakeResultCode.INVALID_GAMEPLAY_CONFIG,
					exception.getMessage()
			);
		}

		ProtocolCapabilities negotiated = serverCapabilities.intersect(clientCapabilities);
		if (gameplay.gameplayEnabled()
				&& !negotiated.containsAll(ProtocolCapabilities.STAGE9C_REQUIRED)) {
			return ClientHandshakeDecision.rejected(
					HandshakeResultCode.REQUIRED_CAPABILITY_MISSING,
					"full gameplay requires the current action capability bundle"
			);
		}
		RuntimeMode mode = gameplay.gameplayEnabled()
				? RuntimeMode.FULL
				: RuntimeMode.VISUAL_ONLY;
		ConnectionSession session = new ConnectionSession(
				ConnectionSession.State.ACCEPTED,
				mode,
				hello.protocolMajor(),
				hello.protocolMinor(),
				negotiated,
				hello.sessionSeed(),
				hello.configRevision(),
				MyGoProtocol.INITIAL_AUTHORITY_EPOCH,
				gameplay
		);
		return ClientHandshakeDecision.accepted(session);
	}

	public static ConnectionSession pendingServerSession(
			HandshakeHelloS2C hello,
			GameplayConfig gameplay
	) {
		if (!MyGoConfigJson.encodeGameplay(gameplay).equals(hello.gameplayConfigJson())) {
			throw new IllegalArgumentException(
					"hello gameplay JSON must match the pending authoritative config"
			);
		}
		RuntimeMode mode = gameplay.gameplayEnabled()
				? RuntimeMode.FULL
				: RuntimeMode.VISUAL_ONLY;
		return new ConnectionSession(
				ConnectionSession.State.PENDING,
				mode,
				hello.protocolMajor(),
				hello.protocolMinor(),
				ProtocolCapabilities.NONE,
				hello.sessionSeed(),
				hello.configRevision(),
				MyGoProtocol.INITIAL_AUTHORITY_EPOCH,
				gameplay
		);
	}

	public static ServerAckDecision validateAck(
			ConnectionSession pending,
			ProtocolCapabilities requiredCapabilities,
			ProtocolCapabilities serverCapabilities,
			HandshakeAckC2S ack
	) {
		if (pending == null || pending.state() != ConnectionSession.State.PENDING) {
			return ServerAckDecision.rejected("no pending handshake");
		}
		if (ack.result() != HandshakeResultCode.ACCEPTED) {
			return ServerAckDecision.rejected("client rejected handshake: " + ack.result());
		}
		if (!MyGoProtocol.isCompatible(ack.protocolMajor(), ack.protocolMinor())) {
			return ServerAckDecision.rejected("client protocol is incompatible");
		}
		if (ack.echoedSessionSeed() != pending.sessionSeed()
				|| ack.echoedConfigRevision() != pending.configRevision()) {
			return ServerAckDecision.rejected("stale handshake acknowledgement");
		}

		ProtocolCapabilities client = new ProtocolCapabilities(ack.clientCapabilities());
		if (!serverCapabilities.containsAll(requiredCapabilities)) {
			return ServerAckDecision.rejected("server required a capability it did not offer");
		}
		if (!client.containsAll(requiredCapabilities)) {
			return ServerAckDecision.rejected("client omitted a required capability");
		}
		ProtocolCapabilities negotiated = serverCapabilities.intersect(client);
		return ServerAckDecision.accepted(pending.accept(negotiated));
	}

	public record ServerAckDecision(
			boolean accepted,
			ConnectionSession session,
			String detail
	) {
		public ServerAckDecision {
			if (accepted != (session != null)) {
				throw new IllegalArgumentException(
						"accepted decisions contain exactly one session"
				);
			}
			if (accepted && !session.accepted()) {
				throw new IllegalArgumentException("accepted session must be terminal");
			}
			if (detail == null || detail.isBlank()) {
				throw new IllegalArgumentException("detail must not be blank");
			}
		}
		public static ServerAckDecision accepted(ConnectionSession session) {
			return new ServerAckDecision(true, session, "accepted");
		}

		public static ServerAckDecision rejected(String detail) {
			return new ServerAckDecision(false, null, detail);
		}
	}
}
