package dev.reasonix.mygo.protocol.payload;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.protocol.AimProbeFace;
import dev.reasonix.mygo.protocol.PrimaryMiningEndReason;
import dev.reasonix.mygo.protocol.PrimaryMiningLease;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/** Idempotent terminal lifecycle event for one exact primary-mining lease. */
public record PrimaryMiningEndedS2C(
		long sessionSeed,
		long actionId,
		long moveSeq,
		long configRevision,
		long authorityEpoch,
		int blockX,
		int blockY,
		int blockZ,
		AimProbeFace initialFace,
		PrimaryMiningEndReason reason,
		int retryDelayTicks
) implements CustomPacketPayload {
	public static final Type<PrimaryMiningEndedS2C> TYPE =
			new Type<>(MyGo.id("primary_mining_ended"));
	public static final StreamCodec<FriendlyByteBuf, PrimaryMiningEndedS2C> CODEC =
			CustomPacketPayload.codec(PrimaryMiningEndedS2C::write, PrimaryMiningEndedS2C::read);

	public PrimaryMiningEndedS2C {
		if (actionId < 0L || moveSeq < 0L) {
			throw new IllegalArgumentException("actionId and moveSeq must not be negative");
		}
		if (configRevision <= 0L || authorityEpoch <= 0L) {
			throw new IllegalArgumentException("revision and epoch must be positive");
		}
		if (Objects.requireNonNull(initialFace, "initialFace") == AimProbeFace.NONE) {
			throw new IllegalArgumentException("mining end requires the lease's block face");
		}
		Objects.requireNonNull(reason, "reason");
		if (retryDelayTicks < 0) {
			throw new IllegalArgumentException("retryDelayTicks must not be negative");
		}
	}

	public static PrimaryMiningEndedS2C from(
			PrimaryMiningLease lease,
			PrimaryMiningEndReason reason,
			int retryDelayTicks
	) {
		Objects.requireNonNull(lease, "lease");
		return new PrimaryMiningEndedS2C(
				lease.token().sessionSeed(),
				lease.token().actionId(),
				lease.token().moveSeq(),
				lease.token().configRevision(),
				lease.token().authorityEpoch(),
				lease.blockX(),
				lease.blockY(),
				lease.blockZ(),
				lease.initialFace(),
				reason,
				retryDelayTicks
		);
	}

	private void write(FriendlyByteBuf output) {
		output.writeLong(sessionSeed);
		output.writeVarLong(actionId);
		output.writeVarLong(moveSeq);
		output.writeVarLong(configRevision);
		output.writeVarLong(authorityEpoch);
		output.writeInt(blockX);
		output.writeInt(blockY);
		output.writeInt(blockZ);
		output.writeVarInt(initialFace.wireId());
		output.writeVarInt(reason.wireId());
		output.writeVarInt(retryDelayTicks);
	}

	private static PrimaryMiningEndedS2C read(FriendlyByteBuf input) {
		return new PrimaryMiningEndedS2C(
				input.readLong(), input.readVarLong(), input.readVarLong(),
				input.readVarLong(), input.readVarLong(), input.readInt(),
				input.readInt(), input.readInt(),
				AimProbeFace.fromWireId(input.readVarInt()),
				PrimaryMiningEndReason.fromWireId(input.readVarInt()),
				input.readVarInt()
		);
	}

	@Override
	public Type<PrimaryMiningEndedS2C> type() {
		return TYPE;
	}
}
