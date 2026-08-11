package dev.reasonix.mygo.protocol.payload;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.protocol.HandshakeResultCode;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/** Client response that binds an acknowledgement to one seed and config revision. */
public record HandshakeAckC2S(
		int protocolMajor,
		int protocolMinor,
		long clientCapabilities,
		long echoedSessionSeed,
		long echoedConfigRevision,
		HandshakeResultCode result
) implements CustomPacketPayload {
	public static final Type<HandshakeAckC2S> TYPE =
			new Type<>(MyGo.id("handshake_ack"));
	public static final StreamCodec<FriendlyByteBuf, HandshakeAckC2S> CODEC =
			CustomPacketPayload.codec(HandshakeAckC2S::write, HandshakeAckC2S::read);

	public HandshakeAckC2S {
		Objects.requireNonNull(result, "result");
	}

	private void write(FriendlyByteBuf output) {
		output.writeVarInt(protocolMajor);
		output.writeVarInt(protocolMinor);
		output.writeLong(clientCapabilities);
		output.writeLong(echoedSessionSeed);
		output.writeLong(echoedConfigRevision);
		output.writeVarInt(result.wireId());
	}

	private static HandshakeAckC2S read(FriendlyByteBuf input) {
		return new HandshakeAckC2S(
				input.readVarInt(),
				input.readVarInt(),
				input.readLong(),
				input.readLong(),
				input.readLong(),
				HandshakeResultCode.fromWireId(input.readVarInt())
		);
	}

	@Override
	public Type<HandshakeAckC2S> type() {
		return TYPE;
	}
}
