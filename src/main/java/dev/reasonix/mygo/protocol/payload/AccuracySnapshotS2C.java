package dev.reasonix.mygo.protocol.payload;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.accuracy.AccuracyComputation;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.RecoveryMode;
import dev.reasonix.mygo.protocol.SupportKind;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/** Full server-owned accuracy snapshot sent only for prediction and diagnostics. */
public record AccuracySnapshotS2C(
		AccuracySnapshot snapshot
) implements CustomPacketPayload {
	public static final Type<AccuracySnapshotS2C> TYPE =
			new Type<>(MyGo.id("accuracy_snapshot"));
	public static final StreamCodec<FriendlyByteBuf, AccuracySnapshotS2C> CODEC =
			CustomPacketPayload.codec(AccuracySnapshotS2C::write, AccuracySnapshotS2C::read);

	public AccuracySnapshotS2C {
		Objects.requireNonNull(snapshot, "snapshot");
	}

	private void write(FriendlyByteBuf output) {
		AccuracySnapshot value = snapshot;
		output.writeVarLong(value.moveSeq());
		output.writeVarLong(value.serverTick());
		output.writeVarLong(value.configRevision());
		output.writeVarLong(value.authorityEpoch());
		output.writeVarInt(value.carrierEntityId());
		output.writeDouble(value.velocityX());
		output.writeDouble(value.velocityY());
		output.writeDouble(value.velocityZ());
		output.writeDouble(value.processedInputX());
		output.writeDouble(value.processedInputZ());
		output.writeBoolean(value.airborne());
		output.writeBoolean(value.sneaking());
		output.writeVarInt(value.supportKind().wireId());
		output.writeVarInt(value.recoveryMode().wireId());
		output.writeDouble(value.speedCurveScale());
		output.writeDouble(value.instantFloorScale());
		output.writeDouble(value.recoveryScale());
		output.writeDouble(value.rawAccuracyRatio());
		output.writeDouble(value.accuracyRatio());
		writeComputation(output, value.computation());
	}

	private static AccuracySnapshotS2C read(FriendlyByteBuf input) {
		long moveSeq = input.readVarLong();
		long serverTick = input.readVarLong();
		long configRevision = input.readVarLong();
		long authorityEpoch = input.readVarLong();
		int carrierEntityId = input.readVarInt();
		double velocityX = input.readDouble();
		double velocityY = input.readDouble();
		double velocityZ = input.readDouble();
		double processedInputX = input.readDouble();
		double processedInputZ = input.readDouble();
		boolean airborne = input.readBoolean();
		boolean sneaking = input.readBoolean();
		SupportKind supportKind = SupportKind.fromWireId(input.readVarInt());
		RecoveryMode recoveryMode = RecoveryMode.fromWireId(input.readVarInt());
		double speedCurveScale = input.readDouble();
		double instantFloorScale = input.readDouble();
		double recoveryScale = input.readDouble();
		double rawAccuracyRatio = input.readDouble();
		double accuracyRatio = input.readDouble();
		AccuracyComputation computation = readComputation(input);
		return new AccuracySnapshotS2C(new AccuracySnapshot(
				moveSeq,
				serverTick,
				configRevision,
				authorityEpoch,
				carrierEntityId,
				velocityX,
				velocityY,
				velocityZ,
				processedInputX,
				processedInputZ,
				airborne,
				sneaking,
				supportKind,
				recoveryMode,
				speedCurveScale,
				instantFloorScale,
				recoveryScale,
				rawAccuracyRatio,
				accuracyRatio,
				computation
		));
	}

	private static void writeComputation(
			FriendlyByteBuf output,
			AccuracyComputation computation
	) {
		output.writeDouble(computation.horizontalSpeed());
		output.writeDouble(computation.movementScale());
		output.writeDouble(computation.movementSlope());
		output.writeDouble(computation.verticalAirScale());
		output.writeDouble(computation.liveAirSlope());
		output.writeDouble(computation.airStateSlope());
		output.writeDouble(computation.totalSlope());
		output.writeDouble(computation.totalHalfAngleRadians());
	}

	private static AccuracyComputation readComputation(FriendlyByteBuf input) {
		return new AccuracyComputation(
				input.readDouble(),
				input.readDouble(),
				input.readDouble(),
				input.readDouble(),
				input.readDouble(),
				input.readDouble(),
				input.readDouble(),
				input.readDouble()
		);
	}

	@Override
	public Type<AccuracySnapshotS2C> type() {
		return TYPE;
	}
}
