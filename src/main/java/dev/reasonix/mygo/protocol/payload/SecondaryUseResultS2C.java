package dev.reasonix.mygo.protocol.payload;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.protocol.ActionExecutionBranch;
import dev.reasonix.mygo.protocol.ActionExecutionHand;
import dev.reasonix.mygo.protocol.ActionSettlementOutcome;
import dev.reasonix.mygo.protocol.AimProbeFace;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeHitKind;
import dev.reasonix.mygo.protocol.AimProbeRegionStatus;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/**
 * Terminal, replay-safe settlement of one authoritative right-click.
 * {@code moveSeq} echoes the request's acknowledged snapshot identity; the
 * resolved aim body may use a newer server-owned snapshot from the same epoch.
 */
public record SecondaryUseResultS2C(
		long actionId,
		long moveSeq,
		long configRevision,
		long authorityEpoch,
		ActionSettlementOutcome outcome,
		boolean replayed,
		long expectedNextActionId,
		ActionExecutionHand hand,
		ActionExecutionBranch branch,
		boolean clientSwing,
		double offsetX,
		double offsetY,
		double directionX,
		double directionY,
		double directionZ,
		AimProbeHit hit
) implements CustomPacketPayload {
	private static final double UNIT_DIRECTION_TOLERANCE = 1.0e-6;

	public static final Type<SecondaryUseResultS2C> TYPE =
			new Type<>(MyGo.id("secondary_use_result"));
	public static final StreamCodec<FriendlyByteBuf, SecondaryUseResultS2C> CODEC =
			CustomPacketPayload.codec(SecondaryUseResultS2C::write, SecondaryUseResultS2C::read);

	public SecondaryUseResultS2C {
		if (actionId < 0L || moveSeq < 0L || expectedNextActionId < 0L) {
			throw new IllegalArgumentException("action ids and moveSeq must not be negative");
		}
		if (configRevision <= 0L || authorityEpoch <= 0L) {
			throw new IllegalArgumentException("revision and epoch must be positive");
		}
		Objects.requireNonNull(outcome, "outcome");
		if (outcome.isPrimaryOnly()) {
			throw new IllegalArgumentException(
					"primary-only outcome is invalid for secondary use"
			);
		}
		Objects.requireNonNull(hand, "hand");
		Objects.requireNonNull(branch, "branch");
		Objects.requireNonNull(hit, "hit");
		requireFinite(offsetX, "offsetX");
		requireFinite(offsetY, "offsetY");
		requireFinite(directionX, "directionX");
		requireFinite(directionY, "directionY");
		requireFinite(directionZ, "directionZ");

		if (outcome.hasResolvedAim()) {
			double lengthSquared = directionX * directionX
					+ directionY * directionY
					+ directionZ * directionZ;
			if (Math.abs(lengthSquared - 1.0) > UNIT_DIRECTION_TOLERANCE) {
				throw new IllegalArgumentException("resolved direction must be unit length");
			}
			if (hit.kind() == AimProbeHitKind.NONE) {
				throw new IllegalArgumentException("resolved result requires a ray hit fingerprint");
			}
			if (outcome == ActionSettlementOutcome.REJECTED_MISS
					&& hit.kind() != AimProbeHitKind.MISS) {
				throw new IllegalArgumentException("REJECTED_MISS requires a miss fingerprint");
			}
			if (outcome == ActionSettlementOutcome.REJECTED_REGION
					&& (hit.kind() != AimProbeHitKind.BLOCK
					|| hit.regionStatus() != AimProbeRegionStatus.OUTSIDE)) {
				throw new IllegalArgumentException("REJECTED_REGION requires an outside block hit");
			}
		} else if (offsetX != 0.0
				|| offsetY != 0.0
				|| directionX != 0.0
				|| directionY != 0.0
				|| directionZ != 0.0
				|| !hit.equals(AimProbeHit.none())) {
			throw new IllegalArgumentException("unresolved result must use an empty aim body");
		}

		if (outcome == ActionSettlementOutcome.AIM_ACCEPTED) {
			if (hand == ActionExecutionHand.NONE || branch == ActionExecutionBranch.NONE) {
				throw new IllegalArgumentException("accepted action requires a consuming hand and branch");
			}
		} else if (hand != ActionExecutionHand.NONE
				|| branch != ActionExecutionBranch.NONE
				|| clientSwing) {
			throw new IllegalArgumentException("only an accepted action may carry execution details");
		}
	}

	public static SecondaryUseResultS2C technical(
			SecondaryUseAttemptC2S request,
			ActionSettlementOutcome outcome,
			long expectedNextActionId
	) {
		Objects.requireNonNull(request, "request");
		if (Objects.requireNonNull(outcome, "outcome").hasResolvedAim()) {
			throw new IllegalArgumentException("technical result cannot use a resolved-aim outcome");
		}
		return new SecondaryUseResultS2C(
				request.actionId(), request.moveSeq(), request.configRevision(),
				request.authorityEpoch(), outcome, false, expectedNextActionId,
				ActionExecutionHand.NONE, ActionExecutionBranch.NONE, false,
				0.0, 0.0, 0.0, 0.0, 0.0, AimProbeHit.none()
		);
	}

	public SecondaryUseResultS2C asReplay() {
		if (replayed) {
			return this;
		}
		return new SecondaryUseResultS2C(
				actionId, moveSeq, configRevision, authorityEpoch, outcome, true,
				expectedNextActionId, hand, branch, clientSwing, offsetX, offsetY,
				directionX, directionY, directionZ, hit
		);
	}

	private void write(FriendlyByteBuf output) {
		output.writeVarLong(actionId);
		output.writeVarLong(moveSeq);
		output.writeVarLong(configRevision);
		output.writeVarLong(authorityEpoch);
		output.writeVarInt(outcome.wireId());
		output.writeBoolean(replayed);
		output.writeVarLong(expectedNextActionId);
		output.writeVarInt(hand.wireId());
		output.writeVarInt(branch.wireId());
		output.writeBoolean(clientSwing);
		output.writeDouble(offsetX);
		output.writeDouble(offsetY);
		output.writeDouble(directionX);
		output.writeDouble(directionY);
		output.writeDouble(directionZ);
		writeHit(output, hit);
	}

	private static SecondaryUseResultS2C read(FriendlyByteBuf input) {
		return new SecondaryUseResultS2C(
				input.readVarLong(), input.readVarLong(), input.readVarLong(),
				input.readVarLong(), ActionSettlementOutcome.fromWireId(input.readVarInt()),
				input.readBoolean(), input.readVarLong(),
				ActionExecutionHand.fromWireId(input.readVarInt()),
				ActionExecutionBranch.fromWireId(input.readVarInt()),
				input.readBoolean(), input.readDouble(), input.readDouble(),
				input.readDouble(), input.readDouble(), input.readDouble(), readHit(input)
		);
	}

	private static void writeHit(FriendlyByteBuf output, AimProbeHit hit) {
		output.writeVarInt(hit.kind().wireId());
		output.writeInt(hit.blockX());
		output.writeInt(hit.blockY());
		output.writeInt(hit.blockZ());
		output.writeVarInt(hit.face().wireId());
		output.writeLong(hit.entityUuidMost());
		output.writeLong(hit.entityUuidLeast());
		output.writeDouble(hit.hitX());
		output.writeDouble(hit.hitY());
		output.writeDouble(hit.hitZ());
		output.writeVarInt(hit.regionStatus().wireId());
	}

	private static AimProbeHit readHit(FriendlyByteBuf input) {
		return new AimProbeHit(
				AimProbeHitKind.fromWireId(input.readVarInt()),
				input.readInt(), input.readInt(), input.readInt(),
				AimProbeFace.fromWireId(input.readVarInt()),
				input.readLong(), input.readLong(),
				input.readDouble(), input.readDouble(), input.readDouble(),
				AimProbeRegionStatus.fromWireId(input.readVarInt())
		);
	}

	private static void requireFinite(double value, String name) {
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException(name + " must be finite");
		}
	}

	@Override
	public Type<SecondaryUseResultS2C> type() {
		return TYPE;
	}
}
