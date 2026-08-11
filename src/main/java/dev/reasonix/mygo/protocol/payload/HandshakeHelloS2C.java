package dev.reasonix.mygo.protocol.payload;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/** Server-owned configuration envelope sent during Fabric's CONFIGURATION phase. */
public record HandshakeHelloS2C(
		int protocolMajor,
		int protocolMinor,
		long serverCapabilities,
		long requiredClientCapabilities,
		long sessionSeed,
		long configRevision,
		String gameplayConfigJson
) implements CustomPacketPayload {
	public static final Type<HandshakeHelloS2C> TYPE =
			new Type<>(MyGo.id("handshake_hello"));
	public static final StreamCodec<FriendlyByteBuf, HandshakeHelloS2C> CODEC =
			CustomPacketPayload.codec(HandshakeHelloS2C::write, HandshakeHelloS2C::read);

	public HandshakeHelloS2C {
		Objects.requireNonNull(gameplayConfigJson, "gameplayConfigJson");
		if (gameplayConfigJson.length() > MyGoProtocol.MAX_CONFIG_JSON_LENGTH) {
			throw new IllegalArgumentException("gameplay configuration exceeds wire limit");
		}
	}

	private void write(FriendlyByteBuf output) {
		output.writeVarInt(protocolMajor);
		output.writeVarInt(protocolMinor);
		output.writeLong(serverCapabilities);
		output.writeLong(requiredClientCapabilities);
		output.writeLong(sessionSeed);
		output.writeLong(configRevision);
		output.writeUtf(gameplayConfigJson, MyGoProtocol.MAX_CONFIG_JSON_LENGTH);
	}

	private static HandshakeHelloS2C read(FriendlyByteBuf input) {
		return new HandshakeHelloS2C(
				input.readVarInt(),
				input.readVarInt(),
				input.readLong(),
				input.readLong(),
				input.readLong(),
				input.readLong(),
				input.readUtf(MyGoProtocol.MAX_CONFIG_JSON_LENGTH)
		);
	}

	@Override
	public Type<HandshakeHelloS2C> type() {
		return TYPE;
	}
}
