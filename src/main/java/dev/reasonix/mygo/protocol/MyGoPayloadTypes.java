package dev.reasonix.mygo.protocol;

import dev.reasonix.mygo.protocol.payload.AccuracySnapshotS2C;
import dev.reasonix.mygo.protocol.payload.AuthorityBoundaryS2C;
import dev.reasonix.mygo.protocol.payload.CounterStopSuccessS2C;
import dev.reasonix.mygo.protocol.payload.AimProbeC2S;
import dev.reasonix.mygo.protocol.payload.AimProbeResultS2C;
import dev.reasonix.mygo.protocol.payload.HandshakeAckC2S;
import dev.reasonix.mygo.protocol.payload.HandshakeHelloS2C;
import dev.reasonix.mygo.protocol.payload.PrimaryActionAttemptC2S;
import dev.reasonix.mygo.protocol.payload.PrimaryActionResultS2C;
import dev.reasonix.mygo.protocol.payload.PrimaryMiningEndedS2C;
import dev.reasonix.mygo.protocol.payload.ReleaseUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.ReleaseUseResultS2C;
import dev.reasonix.mygo.protocol.payload.SecondaryUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.SecondaryUseResultS2C;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

/** Registers configuration payload codecs before either side installs receivers. */
public final class MyGoPayloadTypes {
	private static boolean registered;

	private MyGoPayloadTypes() {
	}

	public static synchronized void register() {
		if (registered) {
			return;
		}
		PayloadTypeRegistry.clientboundConfiguration().register(
				HandshakeHelloS2C.TYPE,
				HandshakeHelloS2C.CODEC
		);
		PayloadTypeRegistry.serverboundConfiguration().register(
				HandshakeAckC2S.TYPE,
				HandshakeAckC2S.CODEC
		);
		PayloadTypeRegistry.clientboundPlay().register(
				AccuracySnapshotS2C.TYPE,
				AccuracySnapshotS2C.CODEC
		);
		PayloadTypeRegistry.clientboundPlay().register(
				AuthorityBoundaryS2C.TYPE,
				AuthorityBoundaryS2C.CODEC
		);
		PayloadTypeRegistry.serverboundPlay().register(
				AimProbeC2S.TYPE,
				AimProbeC2S.CODEC
		);
		PayloadTypeRegistry.clientboundPlay().register(
				AimProbeResultS2C.TYPE,
				AimProbeResultS2C.CODEC
		);
		PayloadTypeRegistry.serverboundPlay().register(
				SecondaryUseAttemptC2S.TYPE,
				SecondaryUseAttemptC2S.CODEC
		);
		PayloadTypeRegistry.clientboundPlay().register(
				SecondaryUseResultS2C.TYPE,
				SecondaryUseResultS2C.CODEC
		);
		PayloadTypeRegistry.serverboundPlay().register(
				PrimaryActionAttemptC2S.TYPE,
				PrimaryActionAttemptC2S.CODEC
		);
		PayloadTypeRegistry.clientboundPlay().register(
				PrimaryActionResultS2C.TYPE,
				PrimaryActionResultS2C.CODEC
		);
		PayloadTypeRegistry.clientboundPlay().register(
				PrimaryMiningEndedS2C.TYPE,
				PrimaryMiningEndedS2C.CODEC
		);
		PayloadTypeRegistry.serverboundPlay().register(
				ReleaseUseAttemptC2S.TYPE,
				ReleaseUseAttemptC2S.CODEC
		);
		PayloadTypeRegistry.clientboundPlay().register(
				ReleaseUseResultS2C.TYPE,
				ReleaseUseResultS2C.CODEC
		);
		PayloadTypeRegistry.clientboundPlay().register(
				CounterStopSuccessS2C.TYPE,
				CounterStopSuccessS2C.CODEC
		);
		registered = true;
	}
}
