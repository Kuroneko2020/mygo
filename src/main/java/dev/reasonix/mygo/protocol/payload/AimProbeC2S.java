package dev.reasonix.mygo.protocol.payload;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.protocol.ActionKind;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/**
 * Read-only request for the stage-6 hidden-ray diagnostic. This packet never
 * authorizes, replaces, or retries a Minecraft action.
 */
public record AimProbeC2S(
		long probeId,
		long moveSeq,
		long configRevision,
		long authorityEpoch,
		ActionKind actionKind,
		float yaw,
		float pitch
) implements CustomPacketPayload {
	public static final Type<AimProbeC2S> TYPE =
			new Type<>(MyGo.id("aim_probe"));
	public static final StreamCodec<FriendlyByteBuf, AimProbeC2S> CODEC =
			CustomPacketPayload.codec(AimProbeC2S::write, AimProbeC2S::read);

	public AimProbeC2S {
		if (probeId < 0L) {
			throw new IllegalArgumentException("probeId must not be negative");
		}
		if (moveSeq < 0L) {
			throw new IllegalArgumentException("moveSeq must not be negative");
		}
		if (configRevision <= 0L) {
			throw new IllegalArgumentException("configRevision must be positive");
		}
		if (authorityEpoch <= 0L) {
			throw new IllegalArgumentException("authorityEpoch must be positive");
		}
		Objects.requireNonNull(actionKind, "actionKind");
		if (actionKind != ActionKind.PRIMARY_ACTION
				&& actionKind != ActionKind.SECONDARY_USE) {
			throw new IllegalArgumentException("unsupported diagnostic action kind");
		}
		if (!Float.isFinite(yaw)) {
			throw new IllegalArgumentException("yaw must be finite");
		}
		if (!Float.isFinite(pitch) || pitch < -90.0F || pitch > 90.0F) {
			throw new IllegalArgumentException("pitch must be finite and within [-90, 90]");
		}
	}

	private void write(FriendlyByteBuf output) {
		output.writeVarLong(probeId);
		output.writeVarLong(moveSeq);
		output.writeVarLong(configRevision);
		output.writeVarLong(authorityEpoch);
		output.writeVarInt(actionKind.wireId());
		output.writeFloat(yaw);
		output.writeFloat(pitch);
	}

	private static AimProbeC2S read(FriendlyByteBuf input) {
		return new AimProbeC2S(
				input.readVarLong(),
				input.readVarLong(),
				input.readVarLong(),
				input.readVarLong(),
				ActionKind.fromWireId(input.readVarInt()),
				input.readFloat(),
				input.readFloat()
		);
	}

	@Override
	public Type<AimProbeC2S> type() {
		return TYPE;
	}
}
