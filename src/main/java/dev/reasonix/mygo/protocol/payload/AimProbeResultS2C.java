package dev.reasonix.mygo.protocol.payload;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.AimProbeFace;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeHitKind;
import dev.reasonix.mygo.protocol.AimProbeRegionStatus;
import dev.reasonix.mygo.protocol.AimProbeStatus;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/** Authoritative half of one non-destructive hidden-ray diagnostic comparison. */
public record AimProbeResultS2C(
		long probeId,
		long moveSeq,
		long configRevision,
		long authorityEpoch,
		ActionKind actionKind,
		AimProbeStatus status,
		boolean replayed,
		double offsetX,
		double offsetY,
		double directionX,
		double directionY,
		double directionZ,
		AimProbeHit hit
) implements CustomPacketPayload {
	private static final double UNIT_DIRECTION_TOLERANCE = 1.0e-6;

	public static final Type<AimProbeResultS2C> TYPE =
			new Type<>(MyGo.id("aim_probe_result"));
	public static final StreamCodec<FriendlyByteBuf, AimProbeResultS2C> CODEC =
			CustomPacketPayload.codec(AimProbeResultS2C::write, AimProbeResultS2C::read);

	public AimProbeResultS2C {
		if (probeId < 0L || moveSeq < 0L) {
			throw new IllegalArgumentException("probeId and moveSeq must not be negative");
		}
		if (configRevision <= 0L || authorityEpoch <= 0L) {
			throw new IllegalArgumentException("revision and epoch must be positive");
		}
		Objects.requireNonNull(actionKind, "actionKind");
		Objects.requireNonNull(status, "status");
		Objects.requireNonNull(hit, "hit");
		if (actionKind != ActionKind.PRIMARY_ACTION
				&& actionKind != ActionKind.SECONDARY_USE) {
			throw new IllegalArgumentException("unsupported diagnostic action kind");
		}
		requireFinite(offsetX, "offsetX");
		requireFinite(offsetY, "offsetY");
		requireFinite(directionX, "directionX");
		requireFinite(directionY, "directionY");
		requireFinite(directionZ, "directionZ");
		if (status == AimProbeStatus.OK) {
			double lengthSquared = directionX * directionX
					+ directionY * directionY
					+ directionZ * directionZ;
			if (Math.abs(lengthSquared - 1.0) > UNIT_DIRECTION_TOLERANCE) {
				throw new IllegalArgumentException("OK result direction must be unit length");
			}
			if (hit.kind() == AimProbeHitKind.NONE) {
				throw new IllegalArgumentException("OK result requires a ray hit fingerprint");
			}
		} else if (offsetX != 0.0
				|| offsetY != 0.0
				|| directionX != 0.0
				|| directionY != 0.0
				|| directionZ != 0.0
				|| !hit.equals(AimProbeHit.none())) {
			throw new IllegalArgumentException("non-OK result must use an empty diagnostic body");
		}
	}

	public static AimProbeResultS2C rejected(
			AimProbeC2S request,
			AimProbeStatus status
	) {
		Objects.requireNonNull(request, "request");
		if (Objects.requireNonNull(status, "status") == AimProbeStatus.OK) {
			throw new IllegalArgumentException("rejected result cannot be OK");
		}
		return new AimProbeResultS2C(
				request.probeId(),
				request.moveSeq(),
				request.configRevision(),
				request.authorityEpoch(),
				request.actionKind(),
				status,
				false,
				0.0,
				0.0,
				0.0,
				0.0,
				0.0,
				AimProbeHit.none()
		);
	}

	public AimProbeResultS2C asReplay() {
		if (replayed) {
			return this;
		}
		return new AimProbeResultS2C(
				probeId,
				moveSeq,
				configRevision,
				authorityEpoch,
				actionKind,
				status,
				true,
				offsetX,
				offsetY,
				directionX,
				directionY,
				directionZ,
				hit
		);
	}

	private void write(FriendlyByteBuf output) {
		output.writeVarLong(probeId);
		output.writeVarLong(moveSeq);
		output.writeVarLong(configRevision);
		output.writeVarLong(authorityEpoch);
		output.writeVarInt(actionKind.wireId());
		output.writeVarInt(status.wireId());
		output.writeBoolean(replayed);
		output.writeDouble(offsetX);
		output.writeDouble(offsetY);
		output.writeDouble(directionX);
		output.writeDouble(directionY);
		output.writeDouble(directionZ);
		writeHit(output, hit);
	}

	private static AimProbeResultS2C read(FriendlyByteBuf input) {
		return new AimProbeResultS2C(
				input.readVarLong(),
				input.readVarLong(),
				input.readVarLong(),
				input.readVarLong(),
				ActionKind.fromWireId(input.readVarInt()),
				AimProbeStatus.fromWireId(input.readVarInt()),
				input.readBoolean(),
				input.readDouble(),
				input.readDouble(),
				input.readDouble(),
				input.readDouble(),
				input.readDouble(),
				readHit(input)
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
				input.readInt(),
				input.readInt(),
				input.readInt(),
				AimProbeFace.fromWireId(input.readVarInt()),
				input.readLong(),
				input.readLong(),
				input.readDouble(),
				input.readDouble(),
				input.readDouble(),
				AimProbeRegionStatus.fromWireId(input.readVarInt())
		);
	}

	private static void requireFinite(double value, String name) {
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException(name + " must be finite");
		}
	}

	@Override
	public Type<AimProbeResultS2C> type() {
		return TYPE;
	}
}
