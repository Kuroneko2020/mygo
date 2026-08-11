package dev.reasonix.mygo.protocol.payload;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.protocol.ReleaseUseOutcome;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/** Replay-safe settlement for one authoritative vanilla-bow release. */
public record ReleaseUseResultS2C(
		long actionId,
		long moveSeq,
		long configRevision,
		long authorityEpoch,
		ReleaseUseOutcome outcome,
		boolean replayed,
		long expectedNextActionId,
		int projectileCount,
		double sampledSlope,
		double offsetX,
		double offsetY,
		double directionX,
		double directionY,
		double directionZ
) implements CustomPacketPayload {
	private static final double UNIT_DIRECTION_TOLERANCE = 1.0e-6;
	private static final double SLOPE_EPSILON = 1.0e-12;

	public static final Type<ReleaseUseResultS2C> TYPE =
			new Type<>(MyGo.id("release_use_result"));
	public static final StreamCodec<FriendlyByteBuf, ReleaseUseResultS2C> CODEC =
			CustomPacketPayload.codec(ReleaseUseResultS2C::write, ReleaseUseResultS2C::read);

	public ReleaseUseResultS2C {
		if (actionId < 0L || moveSeq < 0L || expectedNextActionId < 0L) {
			throw new IllegalArgumentException("action ids and moveSeq must not be negative");
		}
		if (configRevision <= 0L || authorityEpoch <= 0L) {
			throw new IllegalArgumentException("revision and epoch must be positive");
		}
		Objects.requireNonNull(outcome, "outcome");
		if (projectileCount < 0) {
			throw new IllegalArgumentException("projectileCount must not be negative");
		}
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
			if (outcome == ReleaseUseOutcome.FIRED && projectileCount <= 0) {
				throw new IllegalArgumentException("FIRED requires at least one projectile");
			}
			if (outcome == ReleaseUseOutcome.NOT_FIRED && projectileCount != 0) {
				throw new IllegalArgumentException("NOT_FIRED requires zero projectiles");
			}
		} else if (projectileCount != 0
				|| sampledSlope != 0.0
				|| offsetX != 0.0
				|| offsetY != 0.0
				|| directionX != 0.0
				|| directionY != 0.0
				|| directionZ != 0.0) {
			throw new IllegalArgumentException("technical result must use an empty aim body");
		}
	}

	public static ReleaseUseResultS2C technical(
			ReleaseUseAttemptC2S request,
			ReleaseUseOutcome outcome,
			long expectedNextActionId
	) {
		Objects.requireNonNull(request, "request");
		if (Objects.requireNonNull(outcome, "outcome").hasResolvedAim()) {
			throw new IllegalArgumentException("technical result cannot use a resolved-aim outcome");
		}
		return new ReleaseUseResultS2C(
				request.actionId(), request.moveSeq(), request.configRevision(),
				request.authorityEpoch(), outcome, false, expectedNextActionId,
				0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0
		);
	}

	public boolean matches(ReleaseUseAttemptC2S request) {
		Objects.requireNonNull(request, "request");
		return actionId == request.actionId()
				&& moveSeq == request.moveSeq()
				&& configRevision == request.configRevision()
				&& authorityEpoch == request.authorityEpoch();
	}

	public ReleaseUseResultS2C asReplay() {
		if (replayed) {
			return this;
		}
		return new ReleaseUseResultS2C(
				actionId, moveSeq, configRevision, authorityEpoch, outcome, true,
				expectedNextActionId, projectileCount, sampledSlope, offsetX, offsetY,
				directionX, directionY, directionZ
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
		output.writeVarInt(projectileCount);
		output.writeDouble(sampledSlope);
		output.writeDouble(offsetX);
		output.writeDouble(offsetY);
		output.writeDouble(directionX);
		output.writeDouble(directionY);
		output.writeDouble(directionZ);
	}

	private static ReleaseUseResultS2C read(FriendlyByteBuf input) {
		return new ReleaseUseResultS2C(
				input.readVarLong(), input.readVarLong(), input.readVarLong(),
				input.readVarLong(), ReleaseUseOutcome.fromWireId(input.readVarInt()),
				input.readBoolean(), input.readVarLong(), input.readVarInt(),
				input.readDouble(), input.readDouble(), input.readDouble(),
				input.readDouble(), input.readDouble(), input.readDouble()
		);
	}

	private static void requireFinite(double value, String name) {
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException(name + " must be finite");
		}
	}

	@Override
	public Type<ReleaseUseResultS2C> type() {
		return TYPE;
	}
}
