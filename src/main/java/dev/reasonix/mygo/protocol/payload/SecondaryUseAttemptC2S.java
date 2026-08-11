package dev.reasonix.mygo.protocol.payload;

import dev.reasonix.mygo.MyGo;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * One whole physical right-click routed to the authoritative hidden aim.
 * {@code moveSeq} is the newest snapshot acknowledged by the client; the
 * server may safely resolve against a newer snapshot from the same authority
 * epoch because that state cannot be chosen or rewritten by the client. The
 * click-time yaw/pitch remain wire-compatible diagnostics; execution uses the
 * rotation vanilla accepted before this fenced custom packet.
 */
public record SecondaryUseAttemptC2S(
		long sessionSeed,
		long actionId,
		long moveSeq,
		long configRevision,
		long authorityEpoch,
		float yaw,
		float pitch
) implements CustomPacketPayload {
	public static final Type<SecondaryUseAttemptC2S> TYPE =
			new Type<>(MyGo.id("secondary_use_attempt"));
	public static final StreamCodec<FriendlyByteBuf, SecondaryUseAttemptC2S> CODEC =
			CustomPacketPayload.codec(SecondaryUseAttemptC2S::write, SecondaryUseAttemptC2S::read);

	public SecondaryUseAttemptC2S {
		if (actionId < 0L || moveSeq < 0L) {
			throw new IllegalArgumentException("actionId and moveSeq must not be negative");
		}
		if (configRevision <= 0L || authorityEpoch <= 0L) {
			throw new IllegalArgumentException("revision and epoch must be positive");
		}
		if (!Float.isFinite(yaw)) {
			throw new IllegalArgumentException("yaw must be finite");
		}
		if (!Float.isFinite(pitch) || pitch < -90.0F || pitch > 90.0F) {
			throw new IllegalArgumentException("pitch must be finite and within [-90, 90]");
		}
	}

	private void write(FriendlyByteBuf output) {
		output.writeLong(sessionSeed);
		output.writeVarLong(actionId);
		output.writeVarLong(moveSeq);
		output.writeVarLong(configRevision);
		output.writeVarLong(authorityEpoch);
		output.writeFloat(yaw);
		output.writeFloat(pitch);
	}

	private static SecondaryUseAttemptC2S read(FriendlyByteBuf input) {
		return new SecondaryUseAttemptC2S(
				input.readLong(),
				input.readVarLong(),
				input.readVarLong(),
				input.readVarLong(),
				input.readVarLong(),
				input.readFloat(),
				input.readFloat()
		);
	}

	@Override
	public Type<SecondaryUseAttemptC2S> type() {
		return TYPE;
	}
}
