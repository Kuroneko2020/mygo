package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.protocol.HandshakeExchange;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.payload.HandshakeHelloS2C;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;

import java.util.Objects;
import java.util.function.Consumer;

/** Blocks world entry until a matching MyGO acknowledgement arrives. */
public final class MyGoHandshakeTask implements ConfigurationTask {
	public static final Type TYPE = new Type("mygo:handshake");

	private final ServerConfigurationPacketListenerImpl listener;
	private final HandshakeHelloS2C hello;
	private final HandshakeExchange exchange;
	private int elapsedTicks;

	public MyGoHandshakeTask(
			ServerConfigurationPacketListenerImpl listener,
			HandshakeHelloS2C hello,
			HandshakeExchange exchange
	) {
		this.listener = Objects.requireNonNull(listener, "listener");
		this.hello = Objects.requireNonNull(hello, "hello");
		this.exchange = Objects.requireNonNull(exchange, "exchange");
	}

	@Override
	public void start(Consumer<Packet<?>> sender) {
		sender.accept(ServerConfigurationNetworking.createClientboundPacket(hello));
	}

	@Override
	public boolean tick() {
		if (++elapsedTicks >= MyGoProtocol.HANDSHAKE_TIMEOUT_TICKS
				&& exchange.tryTimeout()) {
			listener.disconnect(Component.literal(
					"MyGO handshake timed out. Please install a compatible MyGO client."
			));
		}
		return false;
	}

	@Override
	public Type type() {
		return TYPE;
	}
}
