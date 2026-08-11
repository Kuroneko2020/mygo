package dev.reasonix.mygo.protocol.payload;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.protocol.PrimaryActionPhase;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/**
 * One ordinary primary-action attempt before entity/block/miss classification.
 * The request deliberately contains no client-selected target. {@code actionId}
 * is the global per-authority-epoch action sequence shared with other action
 * kinds; {@code moveSeq} selects the already-sent authoritative movement
 * snapshot. A later raw mining START/STOP keeps this identity and never
 * consumes another action id. A held mining attempt may name the exact earlier
 * action whose completed lease made a pipelined successor possible.
 */
public record PrimaryActionAttemptC2S(
		long sessionSeed,
		long actionId,
		long predecessorActionId,
		long moveSeq,
		long configRevision,
		long authorityEpoch,
		PrimaryActionPhase phase,
		float yaw,
		float pitch
) implements CustomPacketPayload {
	public static final long NO_PREDECESSOR = -1L;
	public static final Type<PrimaryActionAttemptC2S> TYPE =
			new Type<>(MyGo.id("primary_action_attempt"));
	public static final StreamCodec<FriendlyByteBuf, PrimaryActionAttemptC2S> CODEC =
			CustomPacketPayload.codec(PrimaryActionAttemptC2S::write, PrimaryActionAttemptC2S::read);

	public PrimaryActionAttemptC2S {
		if (actionId < 0L || moveSeq < 0L) {
			throw new IllegalArgumentException("actionId and moveSeq must not be negative");
		}
		if (configRevision <= 0L || authorityEpoch <= 0L) {
			throw new IllegalArgumentException("revision and epoch must be positive");
		}
		Objects.requireNonNull(phase, "phase");
		if (predecessorActionId < NO_PREDECESSOR) {
			throw new IllegalArgumentException("predecessorActionId must be -1 or non-negative");
		}
		if (predecessorActionId != NO_PREDECESSOR) {
			if (phase != PrimaryActionPhase.HELD_MINING_ATTEMPT) {
				throw new IllegalArgumentException(
						"only held mining attempts may name a predecessor"
				);
			}
			if (predecessorActionId >= actionId) {
				throw new IllegalArgumentException(
						"predecessorActionId must be earlier than actionId"
				);
			}
		}
		if (!Float.isFinite(yaw)) {
			throw new IllegalArgumentException("yaw must be finite");
		}
		if (!Float.isFinite(pitch) || pitch < -90.0F || pitch > 90.0F) {
			throw new IllegalArgumentException("pitch must be finite and within [-90, 90]");
		}
	}

	/** Compatibility constructor for ordinary, non-pipelined attempts. */
	public PrimaryActionAttemptC2S(
			long sessionSeed,
			long actionId,
			long moveSeq,
			long configRevision,
			long authorityEpoch,
			PrimaryActionPhase phase,
			float yaw,
			float pitch
	) {
		this(
				sessionSeed, actionId, NO_PREDECESSOR, moveSeq,
				configRevision, authorityEpoch, phase, yaw, pitch
		);
	}

	private void write(FriendlyByteBuf output) {
		output.writeLong(sessionSeed);
		output.writeVarLong(actionId);
		output.writeVarLong(predecessorActionId);
		output.writeVarLong(moveSeq);
		output.writeVarLong(configRevision);
		output.writeVarLong(authorityEpoch);
		output.writeVarInt(phase.wireId());
		output.writeFloat(yaw);
		output.writeFloat(pitch);
	}

	private static PrimaryActionAttemptC2S read(FriendlyByteBuf input) {
		return new PrimaryActionAttemptC2S(
				input.readLong(),
				input.readVarLong(),
				input.readVarLong(),
				input.readVarLong(),
				input.readVarLong(),
				input.readVarLong(),
				PrimaryActionPhase.fromWireId(input.readVarInt()),
				input.readFloat(),
				input.readFloat()
		);
	}

	@Override
	public Type<PrimaryActionAttemptC2S> type() {
		return TYPE;
	}
}
