package dev.reasonix.mygo.protocol.payload;

import dev.reasonix.mygo.MyGo;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** One physical vanilla-bow release before local vanilla release execution. */
public record ReleaseUseAttemptC2S(
		long sessionSeed,
		long actionId,
		long moveSeq,
		long configRevision,
		long authorityEpoch,
		float clickYaw,
		float clickPitch
) implements CustomPacketPayload {
	public static final Type<ReleaseUseAttemptC2S> TYPE =
			new Type<>(MyGo.id("release_use_attempt"));
	public static final StreamCodec<FriendlyByteBuf, ReleaseUseAttemptC2S> CODEC =
			CustomPacketPayload.codec(ReleaseUseAttemptC2S::write, ReleaseUseAttemptC2S::read);

	public ReleaseUseAttemptC2S {
		if (actionId < 0L || moveSeq < 0L) {
			throw new IllegalArgumentException("actionId and moveSeq must not be negative");
		}
		if (configRevision <= 0L || authorityEpoch <= 0L) {
			throw new IllegalArgumentException("revision and epoch must be positive");
		}
		if (!Float.isFinite(clickYaw)) {
			throw new IllegalArgumentException("clickYaw must be finite");
		}
		if (!Float.isFinite(clickPitch) || clickPitch < -90.0F || clickPitch > 90.0F) {
			throw new IllegalArgumentException(
					"clickPitch must be finite and within [-90, 90]"
			);
		}
	}

	private void write(FriendlyByteBuf output) {
		output.writeLong(sessionSeed);
		output.writeVarLong(actionId);
		output.writeVarLong(moveSeq);
		output.writeVarLong(configRevision);
		output.writeVarLong(authorityEpoch);
		output.writeFloat(clickYaw);
		output.writeFloat(clickPitch);
	}

	private static ReleaseUseAttemptC2S read(FriendlyByteBuf input) {
		return new ReleaseUseAttemptC2S(
				input.readLong(), input.readVarLong(), input.readVarLong(),
				input.readVarLong(), input.readVarLong(), input.readFloat(),
				input.readFloat()
		);
	}

	@Override
	public Type<ReleaseUseAttemptC2S> type() {
		return TYPE;
	}
}
