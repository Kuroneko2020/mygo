package dev.reasonix.mygo.protocol;

import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.config.MyGoConfigJson;
import dev.reasonix.mygo.protocol.payload.HandshakeAckC2S;
import dev.reasonix.mygo.protocol.payload.HandshakeHelloS2C;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MyGoHandshakeTest {
	private static final long SEED = 0x1234_5678_9ABC_DEF0L;
	private static final long REVISION = 7L;

	@Test
	void validEnabledConfigNegotiatesFullCurrentWireSession() {
		GameplayConfig gameplay = GameplayConfig.defaults();
		HandshakeHelloS2C hello = hello(
				gameplay,
				ProtocolCapabilities.STAGE9C_TRIDENT,
				ProtocolCapabilities.STAGE9C_REQUIRED
		);

		ClientHandshakeDecision decision = MyGoHandshake.validateHello(
				hello,
				ProtocolCapabilities.STAGE9C_TRIDENT
		);

		assertEquals(HandshakeResultCode.ACCEPTED, decision.result());
		ConnectionSession session = decision.session().orElseThrow();
		assertEquals(RuntimeMode.FULL, session.mode());
		assertEquals(gameplay, session.gameplayConfig());
		assertTrue(session.supports(ActionCapability.TARGET_REGION_PREVIEW));
		assertTrue(session.supports(ActionCapability.PRIMARY_ATTACK));
		assertTrue(session.supports(ActionCapability.MINING_PIPELINE));
		assertEquals(SEED, session.sessionSeed());
		assertEquals(REVISION, session.configRevision());
	}

	@Test
	void disabledServerGameplayFromAnOlderServerNegotiatesVisualOnly() {
		GameplayConfig gameplay = disabledGameplay();
		ClientHandshakeDecision decision = MyGoHandshake.validateHello(
				helloAtMinor(
						gameplay,
						0,
						ProtocolCapabilities.PREVIEW_ONLY,
						ProtocolCapabilities.NONE
				),
				ProtocolCapabilities.STAGE8_PRIMARY
		);

		assertEquals(HandshakeResultCode.ACCEPTED, decision.result());
		assertEquals(RuntimeMode.VISUAL_ONLY, decision.session().orElseThrow().mode());
	}

	@Test
	void enabledGameplayRejectsAnOlderPrePipelineServer() {
		ProtocolCapabilities oldServerCapabilities = ProtocolCapabilities.of(
				ActionCapability.TARGET_REGION_PREVIEW,
				ActionCapability.SECONDARY_USE,
				ActionCapability.PRIMARY_ATTACK,
				ActionCapability.MINING,
				ActionCapability.ACTION_MARKER,
				ActionCapability.HIDDEN_RAY_DIAGNOSTIC,
				ActionCapability.ACTION_AUTHORITY_SYNC
		);
		ProtocolCapabilities oldServerRequired = ProtocolCapabilities.of(
				ActionCapability.TARGET_REGION_PREVIEW,
				ActionCapability.SECONDARY_USE,
				ActionCapability.PRIMARY_ATTACK,
				ActionCapability.MINING,
				ActionCapability.ACTION_MARKER,
				ActionCapability.ACTION_AUTHORITY_SYNC
		);

		ClientHandshakeDecision decision = MyGoHandshake.validateHello(
				helloAtMinor(
						GameplayConfig.defaults(),
						0,
						oldServerCapabilities,
						oldServerRequired
				),
				ProtocolCapabilities.STAGE8_PRIMARY
		);

		assertEquals(HandshakeResultCode.REQUIRED_CAPABILITY_MISSING, decision.result());
		assertTrue(decision.session().isEmpty());
	}

	@Test
	void enabledGameplayRequiresTheCompleteCurrentWireBundle() {
		ProtocolCapabilities incompleteServerCapabilities = ProtocolCapabilities.of(
				ActionCapability.TARGET_REGION_PREVIEW,
				ActionCapability.SECONDARY_USE,
				ActionCapability.PRIMARY_ATTACK,
				ActionCapability.MINING,
				ActionCapability.ACTION_MARKER,
				ActionCapability.MINING_PIPELINE
		);

		ClientHandshakeDecision decision = MyGoHandshake.validateHello(
				hello(
						GameplayConfig.defaults(),
						incompleteServerCapabilities,
						ProtocolCapabilities.NONE
				),
				ProtocolCapabilities.STAGE8_PRIMARY
		);

		assertEquals(HandshakeResultCode.REQUIRED_CAPABILITY_MISSING, decision.result());
		assertTrue(decision.session().isEmpty());
	}

	@Test
	void rejectsProtocolMismatchMissingCapabilityAndInvalidConfig() {
		GameplayConfig gameplay = GameplayConfig.defaults();
		HandshakeHelloS2C valid = hello(
				gameplay,
				ProtocolCapabilities.STAGE9C_TRIDENT,
				ProtocolCapabilities.STAGE9C_REQUIRED
		);
		HandshakeHelloS2C wrongMajor = new HandshakeHelloS2C(
				MyGoProtocol.PROTOCOL_MAJOR + 1,
				valid.protocolMinor(),
				valid.serverCapabilities(),
				valid.requiredClientCapabilities(),
				valid.sessionSeed(),
				valid.configRevision(),
				valid.gameplayConfigJson()
		);
		assertEquals(
				HandshakeResultCode.PROTOCOL_MISMATCH,
				MyGoHandshake.validateHello(
						wrongMajor,
						ProtocolCapabilities.STAGE8_PRIMARY
				).result()
		);
		HandshakeHelloS2C futureMinor = new HandshakeHelloS2C(
				valid.protocolMajor(),
				99,
				valid.serverCapabilities(),
				valid.requiredClientCapabilities(),
				valid.sessionSeed(),
				valid.configRevision(),
				valid.gameplayConfigJson()
		);
		assertEquals(
				HandshakeResultCode.ACCEPTED,
				MyGoHandshake.validateHello(
						futureMinor,
						ProtocolCapabilities.STAGE9C_TRIDENT
				).result()
		);
		HandshakeHelloS2C negativeMinor = new HandshakeHelloS2C(
				valid.protocolMajor(),
				-1,
				valid.serverCapabilities(),
				valid.requiredClientCapabilities(),
				valid.sessionSeed(),
				valid.configRevision(),
				valid.gameplayConfigJson()
		);
		assertEquals(
				HandshakeResultCode.PROTOCOL_MISMATCH,
				MyGoHandshake.validateHello(
						negativeMinor,
						ProtocolCapabilities.STAGE8_PRIMARY
				).result()
		);
		assertEquals(
				HandshakeResultCode.REQUIRED_CAPABILITY_MISSING,
				MyGoHandshake.validateHello(valid, ProtocolCapabilities.NONE).result()
		);

		HandshakeHelloS2C invalidConfig = new HandshakeHelloS2C(
				valid.protocolMajor(),
				valid.protocolMinor(),
				valid.serverCapabilities(),
				valid.requiredClientCapabilities(),
				valid.sessionSeed(),
				valid.configRevision(),
				"{}"
		);
		assertEquals(
				HandshakeResultCode.INVALID_GAMEPLAY_CONFIG,
				MyGoHandshake.validateHello(
						invalidConfig,
						ProtocolCapabilities.STAGE9C_TRIDENT
				).result()
		);
	}

	@Test
	void rejectsRequiredCapabilityThatServerDidNotOffer() {
		HandshakeHelloS2C hello = hello(
				GameplayConfig.defaults(),
				ProtocolCapabilities.NONE,
				ProtocolCapabilities.PREVIEW_ONLY
		);
		assertEquals(
				HandshakeResultCode.INVALID_HANDSHAKE,
				MyGoHandshake.validateHello(
						hello,
						ProtocolCapabilities.PREVIEW_ONLY
				).result()
		);
	}

	@Test
	void acknowledgementMustMatchPendingSeedRevisionAndCapabilities() {
		GameplayConfig gameplay = GameplayConfig.defaults();
		HandshakeHelloS2C hello = hello(
				gameplay,
				ProtocolCapabilities.PREVIEW_ONLY,
				ProtocolCapabilities.PREVIEW_ONLY
		);
		ConnectionSession pending = MyGoHandshake.pendingServerSession(hello, gameplay);
		HandshakeAckC2S accepted = ack(
				ProtocolCapabilities.PREVIEW_ONLY,
				SEED,
				REVISION,
				HandshakeResultCode.ACCEPTED
		);

		MyGoHandshake.ServerAckDecision decision = MyGoHandshake.validateAck(
				pending,
				ProtocolCapabilities.PREVIEW_ONLY,
				ProtocolCapabilities.PREVIEW_ONLY,
				accepted
		);
		assertTrue(decision.accepted());
		assertTrue(decision.session().accepted());
		assertTrue(decision.session().supports(ActionCapability.TARGET_REGION_PREVIEW));

		assertFalse(MyGoHandshake.validateAck(
				pending,
				ProtocolCapabilities.PREVIEW_ONLY,
				ProtocolCapabilities.PREVIEW_ONLY,
				ack(ProtocolCapabilities.PREVIEW_ONLY, SEED + 1, REVISION,
						HandshakeResultCode.ACCEPTED)
		).accepted());
		assertFalse(MyGoHandshake.validateAck(
				pending,
				ProtocolCapabilities.PREVIEW_ONLY,
				ProtocolCapabilities.PREVIEW_ONLY,
				ack(ProtocolCapabilities.PREVIEW_ONLY, SEED, REVISION + 1,
						HandshakeResultCode.ACCEPTED)
		).accepted());
		assertFalse(MyGoHandshake.validateAck(
				pending,
				ProtocolCapabilities.PREVIEW_ONLY,
				ProtocolCapabilities.PREVIEW_ONLY,
				ack(ProtocolCapabilities.NONE, SEED, REVISION,
						HandshakeResultCode.ACCEPTED)
		).accepted());
		assertFalse(MyGoHandshake.validateAck(
				pending,
				ProtocolCapabilities.PREVIEW_ONLY,
				ProtocolCapabilities.PREVIEW_ONLY,
				ack(ProtocolCapabilities.PREVIEW_ONLY, SEED, REVISION,
						HandshakeResultCode.INVALID_GAMEPLAY_CONFIG)
		).accepted());
	}

	@Test
	void pendingSessionRejectsHelloAndConfigDrift() {
		GameplayConfig gameplay = GameplayConfig.defaults();
		HandshakeHelloS2C hello = hello(
				gameplay,
				ProtocolCapabilities.PREVIEW_ONLY,
				ProtocolCapabilities.PREVIEW_ONLY
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> MyGoHandshake.pendingServerSession(hello, disabledGameplay())
		);
	}

	@Test
	void stage9CRejectsAClientThatOnlyKnowsThePrePipelineWire() {
		assertEquals(3, MyGoProtocol.PROTOCOL_MINOR);
		HandshakeHelloS2C stage9CHello = hello(
				GameplayConfig.defaults(),
				ProtocolCapabilities.STAGE9C_TRIDENT,
				ProtocolCapabilities.STAGE9C_REQUIRED
		);
		ProtocolCapabilities oldClient = ProtocolCapabilities.of(
				ActionCapability.TARGET_REGION_PREVIEW,
				ActionCapability.SECONDARY_USE,
				ActionCapability.PRIMARY_ATTACK,
				ActionCapability.MINING,
				ActionCapability.ACTION_MARKER,
				ActionCapability.HIDDEN_RAY_DIAGNOSTIC,
				ActionCapability.ACTION_AUTHORITY_SYNC
		);

		assertEquals(
				HandshakeResultCode.REQUIRED_CAPABILITY_MISSING,
				MyGoHandshake.validateHello(stage9CHello, oldClient).result()
		);
		assertEquals(
				HandshakeResultCode.ACCEPTED,
				MyGoHandshake.validateHello(
						stage9CHello,
						ProtocolCapabilities.STAGE9C_TRIDENT
				).result()
		);
	}

	@Test
	void stage9CRejectsGameplayEnabledStage8ServerAndStage8Client() {
		HandshakeHelloS2C oldServerHello = helloAtMinor(
				GameplayConfig.defaults(),
				1,
				ProtocolCapabilities.STAGE8_PRIMARY,
				ProtocolCapabilities.STAGE8_REQUIRED
		);
		assertEquals(
				HandshakeResultCode.REQUIRED_CAPABILITY_MISSING,
				MyGoHandshake.validateHello(
						oldServerHello,
						ProtocolCapabilities.STAGE9C_TRIDENT
				).result()
		);

		HandshakeHelloS2C stage9CHello = hello(
				GameplayConfig.defaults(),
				ProtocolCapabilities.STAGE9C_TRIDENT,
				ProtocolCapabilities.STAGE9C_REQUIRED
		);
		ConnectionSession pending = MyGoHandshake.pendingServerSession(
				stage9CHello,
				GameplayConfig.defaults()
		);
		HandshakeAckC2S oldClientAck = ack(
				ProtocolCapabilities.STAGE8_PRIMARY,
				SEED,
				REVISION,
				HandshakeResultCode.ACCEPTED
		);
		assertFalse(MyGoHandshake.validateAck(
				pending,
				ProtocolCapabilities.STAGE9C_REQUIRED,
				ProtocolCapabilities.STAGE9C_TRIDENT,
				oldClientAck
		).accepted());
	}

	@Test
	void stage9CRejectsGameplayPeersThatOnlyOfferOrAcknowledgeCounterStopSound() {
		HandshakeHelloS2C counterStopOnlyHello = hello(
				GameplayConfig.defaults(),
				ProtocolCapabilities.STAGE10_COUNTER_STOP_SOUND,
				ProtocolCapabilities.STAGE9_REQUIRED
		);
		assertEquals(
				HandshakeResultCode.REQUIRED_CAPABILITY_MISSING,
				MyGoHandshake.validateHello(
						counterStopOnlyHello,
						ProtocolCapabilities.STAGE9C_TRIDENT
				).result()
		);

		HandshakeHelloS2C stage9CHello = hello(
				GameplayConfig.defaults(),
				ProtocolCapabilities.STAGE9C_TRIDENT,
				ProtocolCapabilities.STAGE9C_REQUIRED
		);
		ConnectionSession pending = MyGoHandshake.pendingServerSession(
				stage9CHello,
				GameplayConfig.defaults()
		);
		HandshakeAckC2S counterStopOnlyAck = ack(
				ProtocolCapabilities.STAGE10_COUNTER_STOP_SOUND,
				SEED,
				REVISION,
				HandshakeResultCode.ACCEPTED
		);
		assertFalse(MyGoHandshake.validateAck(
				pending,
				ProtocolCapabilities.STAGE9C_REQUIRED,
				ProtocolCapabilities.STAGE9C_TRIDENT,
				counterStopOnlyAck
		).accepted());
	}

	private static HandshakeHelloS2C hello(
			GameplayConfig gameplay,
			ProtocolCapabilities offered,
			ProtocolCapabilities required
	) {
		return helloAtMinor(
				gameplay,
				MyGoProtocol.PROTOCOL_MINOR,
				offered,
				required
		);
	}

	private static HandshakeHelloS2C helloAtMinor(
			GameplayConfig gameplay,
			int protocolMinor,
			ProtocolCapabilities offered,
			ProtocolCapabilities required
	) {
		return new HandshakeHelloS2C(
				MyGoProtocol.PROTOCOL_MAJOR,
				protocolMinor,
				offered.bits(),
				required.bits(),
				SEED,
				REVISION,
				MyGoConfigJson.encodeGameplay(gameplay)
		);
	}

	private static HandshakeAckC2S ack(
			ProtocolCapabilities client,
			long seed,
			long revision,
			HandshakeResultCode result
	) {
		return new HandshakeAckC2S(
				MyGoProtocol.PROTOCOL_MAJOR,
				MyGoProtocol.PROTOCOL_MINOR,
				client.bits(),
				seed,
				revision,
				result
		);
	}

	private static GameplayConfig disabledGameplay() {
		GameplayConfig defaults = GameplayConfig.defaults();
		return new GameplayConfig(
				defaults.formatVersion(),
				false,
				defaults.leftClickRandomizationEnabled(),
				defaults.rightClickRandomizationEnabled(),
				defaults.accuracy(),
				defaults.blockTarget()
		);
	}
}
