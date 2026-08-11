package dev.reasonix.mygo.protocol.payload;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.protocol.ActionExecutionBranch;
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
 * Replay-safe settlement of one primary aim attempt. An accepted BLOCK branch
 * is a permit for the matching vanilla START packet; it is not proof that the
 * long mining lease has already become active.
 */
public record PrimaryActionResultS2C(
		long actionId,
		long moveSeq,
		long configRevision,
		long authorityEpoch,
		ActionSettlementOutcome outcome,
		boolean replayed,
		long expectedNextActionId,
		ActionExecutionBranch branch,
		double sampledSlope,
		double offsetX,
		double offsetY,
		double directionX,
		double directionY,
		double directionZ,
		AimProbeHit hit
) implements CustomPacketPayload {
	private static final double UNIT_DIRECTION_TOLERANCE = 1.0e-6;
	private static final double SLOPE_EPSILON = 1.0e-12;

	public static final Type<PrimaryActionResultS2C> TYPE =
			new Type<>(MyGo.id("primary_action_result"));
	public static final StreamCodec<FriendlyByteBuf, PrimaryActionResultS2C> CODEC =
			CustomPacketPayload.codec(PrimaryActionResultS2C::write, PrimaryActionResultS2C::read);

	public PrimaryActionResultS2C {
		if (actionId < 0L || moveSeq < 0L || expectedNextActionId < 0L) {
			throw new IllegalArgumentException("action ids and moveSeq must not be negative");
		}
		if (configRevision <= 0L || authorityEpoch <= 0L) {
			throw new IllegalArgumentException("revision and epoch must be positive");
		}
		Objects.requireNonNull(outcome, "outcome");
		Objects.requireNonNull(branch, "branch");
		Objects.requireNonNull(hit, "hit");
		requireFinite(sampledSlope, "sampledSlope");
		requireFinite(offsetX, "offsetX");
		requireFinite(offsetY, "offsetY");
		requireFinite(directionX, "directionX");
		requireFinite(directionY, "directionY");
		requireFinite(directionZ, "directionZ");
		if (sampledSlope < 0.0) {
			throw new IllegalArgumentException("sampledSlope must not be negative");
		}

		if (outcome.hasResolvedAim()) {
			double lengthSquared = directionX * directionX
					+ directionY * directionY
					+ directionZ * directionZ;
			if (Math.abs(lengthSquared - 1.0) > UNIT_DIRECTION_TOLERANCE) {
				throw new IllegalArgumentException("resolved direction must be unit length");
			}
			if (Math.hypot(offsetX, offsetY) > sampledSlope + SLOPE_EPSILON) {
				throw new IllegalArgumentException("offset must remain within sampledSlope");
			}
			if (hit.kind() == AimProbeHitKind.NONE) {
				throw new IllegalArgumentException("resolved result requires a ray hit fingerprint");
			}
			validateResolvedShape(outcome, branch, hit);
		} else if (branch != ActionExecutionBranch.NONE
				|| sampledSlope != 0.0
				|| offsetX != 0.0
				|| offsetY != 0.0
				|| directionX != 0.0
				|| directionY != 0.0
				|| directionZ != 0.0
				|| !hit.equals(AimProbeHit.none())) {
			throw new IllegalArgumentException("unresolved result must use an empty aim body");
		}
	}

	public static PrimaryActionResultS2C technical(
			PrimaryActionAttemptC2S request,
			ActionSettlementOutcome outcome,
			long expectedNextActionId
	) {
		Objects.requireNonNull(request, "request");
		if (Objects.requireNonNull(outcome, "outcome").hasResolvedAim()) {
			throw new IllegalArgumentException("technical result cannot use a resolved-aim outcome");
		}
		return new PrimaryActionResultS2C(
				request.actionId(), request.moveSeq(), request.configRevision(),
				request.authorityEpoch(), outcome, false, expectedNextActionId,
				ActionExecutionBranch.NONE, 0.0, 0.0, 0.0,
				0.0, 0.0, 0.0, AimProbeHit.none()
		);
	}

	public boolean matches(PrimaryActionAttemptC2S request) {
		Objects.requireNonNull(request, "request");
		return actionId == request.actionId()
				&& moveSeq == request.moveSeq()
				&& configRevision == request.configRevision()
				&& authorityEpoch == request.authorityEpoch();
	}

	public PrimaryActionResultS2C asReplay() {
		if (replayed) {
			return this;
		}
		return new PrimaryActionResultS2C(
				actionId, moveSeq, configRevision, authorityEpoch, outcome, true,
				expectedNextActionId, branch, sampledSlope, offsetX, offsetY,
				directionX, directionY, directionZ, hit
		);
	}

	private static void validateResolvedShape(
			ActionSettlementOutcome outcome,
			ActionExecutionBranch branch,
			AimProbeHit hit
	) {
		if (outcome == ActionSettlementOutcome.AIM_ACCEPTED) {
			if (branch == ActionExecutionBranch.ENTITY) {
				if (hit.kind() != AimProbeHitKind.ENTITY) {
					throw new IllegalArgumentException("ENTITY branch requires an entity hit");
				}
			} else if (branch == ActionExecutionBranch.BLOCK) {
				if (hit.kind() != AimProbeHitKind.BLOCK
						|| hit.regionStatus() == AimProbeRegionStatus.OUTSIDE) {
					throw new IllegalArgumentException("BLOCK branch requires an accepted block hit");
				}
			} else {
				throw new IllegalArgumentException("accepted primary result requires ENTITY or BLOCK");
			}
		} else if (branch != ActionExecutionBranch.NONE) {
			throw new IllegalArgumentException("rejected primary result cannot carry an execution branch");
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
	}

	private void write(FriendlyByteBuf output) {
		output.writeVarLong(actionId);
		output.writeVarLong(moveSeq);
		output.writeVarLong(configRevision);
		output.writeVarLong(authorityEpoch);
		output.writeVarInt(outcome.wireId());
		output.writeBoolean(replayed);
		output.writeVarLong(expectedNextActionId);
		output.writeVarInt(branch.wireId());
		output.writeDouble(sampledSlope);
		output.writeDouble(offsetX);
		output.writeDouble(offsetY);
		output.writeDouble(directionX);
		output.writeDouble(directionY);
		output.writeDouble(directionZ);
		writeHit(output, hit);
	}

	private static PrimaryActionResultS2C read(FriendlyByteBuf input) {
		return new PrimaryActionResultS2C(
				input.readVarLong(), input.readVarLong(), input.readVarLong(),
				input.readVarLong(), ActionSettlementOutcome.fromWireId(input.readVarInt()),
				input.readBoolean(), input.readVarLong(),
				ActionExecutionBranch.fromWireId(input.readVarInt()),
				input.readDouble(), input.readDouble(), input.readDouble(),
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
	public Type<PrimaryActionResultS2C> type() {
		return TYPE;
	}
}
