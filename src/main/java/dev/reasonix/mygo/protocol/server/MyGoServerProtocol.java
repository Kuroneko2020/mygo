package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.config.GameplayConfigState;
import dev.reasonix.mygo.config.MyGoConfigJson;
import dev.reasonix.mygo.config.MyGoConfigs;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.HandshakeExchange;
import dev.reasonix.mygo.protocol.MyGoHandshake;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.ProtocolCapabilities;
import dev.reasonix.mygo.protocol.payload.HandshakeAckC2S;
import dev.reasonix.mygo.protocol.payload.HandshakeHelloS2C;
import net.fabricmc.fabric.api.networking.v1.FabricServerConfigurationPacketListenerImpl;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.context.PacketContextProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;

import java.security.SecureRandom;

/** Fabric configuration-stage server handshake shared by integrated and dedicated servers. */
public final class MyGoServerProtocol {
	private static final SecureRandom SESSION_RANDOM = new SecureRandom();
	private static boolean registered;

	private MyGoServerProtocol() {
	}

	public static synchronized void register() {
		if (registered) {
			return;
		}
		ServerConfigurationConnectionEvents.CONFIGURE.register(
				MyGoServerProtocol::configure
		);
		ServerConfigurationConnectionEvents.DISCONNECT.register(
				(listener, server) -> clearSession(listener)
		);
		ServerConfigurationNetworking.registerGlobalReceiver(
				HandshakeAckC2S.TYPE,
				MyGoServerProtocol::receiveAck
		);
		registered = true;
	}

	private static void configure(
			ServerConfigurationPacketListenerImpl listener,
			net.minecraft.server.MinecraftServer server
	) {
		clearSession(listener);
		GameplayConfigState.Snapshot snapshot = MyGoConfigs.gameplaySnapshot();
		GameplayConfig gameplay = snapshot.config();

		if (!ServerConfigurationNetworking.canSend(listener, HandshakeHelloS2C.TYPE)) {
			if (gameplay.gameplayEnabled()) {
				listener.disconnect(Component.literal(
						"This server requires Minecraft MyGO 26.2 on the client."
				));
			}
			return;
		}

		ProtocolCapabilities required = requiredCapabilities(gameplay);
		HandshakeHelloS2C hello = new HandshakeHelloS2C(
				MyGoProtocol.PROTOCOL_MAJOR,
				MyGoProtocol.PROTOCOL_MINOR,
				MyGoProtocol.SERVER_CAPABILITIES.bits(),
				required.bits(),
				SESSION_RANDOM.nextLong(),
				snapshot.revision(),
				MyGoConfigJson.encodeGameplay(gameplay)
		);
		ConnectionSession pending = MyGoHandshake.pendingServerSession(hello, gameplay);
		HandshakeExchange exchange = new HandshakeExchange(pending);
		((PacketContextProvider) listener).getPacketContext().set(
				MyGoProtocol.HANDSHAKE_KEY,
				exchange
		);
		((FabricServerConfigurationPacketListenerImpl) listener).addTask(
				new MyGoHandshakeTask(listener, hello, exchange)
		);
		MyGo.LOGGER.debug(
				"Started MyGO configuration handshake revision {} for {}",
				snapshot.revision(),
				listener
		);
	}

	private static void receiveAck(
			HandshakeAckC2S ack,
			ServerConfigurationNetworking.Context context
	) {
		HandshakeExchange exchange = context.packetContext().get(
				MyGoProtocol.HANDSHAKE_KEY
		);
		if (exchange == null) {
			context.responseSender().disconnect(Component.literal(
					"Unexpected MyGO handshake acknowledgement."
			));
			return;
		}
		ConnectionSession pending = exchange.pendingSession();
		ProtocolCapabilities required = requiredCapabilities(pending.gameplayConfig());
		MyGoHandshake.ServerAckDecision decision = MyGoHandshake.validateAck(
				pending,
				required,
				MyGoProtocol.SERVER_CAPABILITIES,
				ack
		);
		if (!decision.accepted()) {
			if (!exchange.tryReject()) {
				return;
			}
			context.packetContext().set(MyGoProtocol.HANDSHAKE_KEY, null);
			context.packetContext().set(MyGoProtocol.SESSION_KEY, null);
			MyGo.LOGGER.warn("Rejected MyGO handshake acknowledgement: {}", decision.detail());
			context.responseSender().disconnect(Component.literal(
					"MyGO connection negotiation failed: " + decision.detail()
			));
			return;
		}
		if (!exchange.tryAccept(decision.session())) {
			return;
		}

		context.packetContext().set(MyGoProtocol.SESSION_KEY, decision.session());
		context.packetContext().set(MyGoProtocol.HANDSHAKE_KEY, null);
		((FabricServerConfigurationPacketListenerImpl) context.packetListener())
				.completeTask(MyGoHandshakeTask.TYPE);
	}

	private static ProtocolCapabilities requiredCapabilities(GameplayConfig gameplay) {
		return gameplay.gameplayEnabled()
				? ProtocolCapabilities.STAGE9C_REQUIRED
				: ProtocolCapabilities.NONE;
	}

	private static void clearSession(ServerConfigurationPacketListenerImpl listener) {
		((PacketContextProvider) listener).getPacketContext().set(
				MyGoProtocol.SESSION_KEY,
				null
		);
		((PacketContextProvider) listener).getPacketContext().set(
				MyGoProtocol.HANDSHAKE_KEY,
				null
		);
	}
}
