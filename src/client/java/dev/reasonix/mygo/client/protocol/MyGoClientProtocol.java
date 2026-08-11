package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.client.ClientAccuracyController;
import dev.reasonix.mygo.client.ClientCounterStopSoundController;
import dev.reasonix.mygo.client.ClientSecondaryUseController;
import dev.reasonix.mygo.client.ClientPrimaryActionController;
import dev.reasonix.mygo.client.ClientReleaseUseController;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.ClientHandshakeDecision;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.MyGoHandshake;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.payload.AccuracySnapshotS2C;
import dev.reasonix.mygo.protocol.payload.AuthorityBoundaryS2C;
import dev.reasonix.mygo.protocol.payload.CounterStopSuccessS2C;
import dev.reasonix.mygo.protocol.payload.AimProbeResultS2C;
import dev.reasonix.mygo.protocol.payload.HandshakeAckC2S;
import dev.reasonix.mygo.protocol.payload.HandshakeHelloS2C;
import dev.reasonix.mygo.protocol.payload.PrimaryActionResultS2C;
import dev.reasonix.mygo.protocol.payload.PrimaryMiningEndedS2C;
import dev.reasonix.mygo.protocol.payload.ReleaseUseResultS2C;
import dev.reasonix.mygo.protocol.payload.SecondaryUseResultS2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.context.PacketContextProvider;

/** Client half of the configuration handshake and connection-mode lifecycle. */
public final class MyGoClientProtocol {
	private static boolean registered;

	private MyGoClientProtocol() {
	}

	public static synchronized void register(
			ClientRuntimeState runtime,
			ClientAccuracyController accuracy,
			ClientServerAccuracyState serverAccuracy,
			ClientCounterStopSoundState counterStopSounds,
			ClientCounterStopSoundController counterStopSoundController,
			ClientAimProbeState aimProbes,
			ClientActionDispatcher actionDispatcher,
			ClientSecondaryUseController secondaryUses,
			ClientPrimaryActionController primaryActions,
			ClientReleaseUseController releaseUses
	) {
		if (registered) {
			return;
		}

		ClientConfigurationNetworking.registerGlobalReceiver(
				HandshakeHelloS2C.TYPE,
				MyGoClientProtocol::receiveHello
		);
		ClientPlayNetworking.registerGlobalReceiver(
				AccuracySnapshotS2C.TYPE,
				(payload, context) -> {
					ClientRuntimeState.Snapshot before = runtime.snapshot();
					if (serverAccuracy.accept(payload.snapshot(), before)) {
						boolean advanced = runtime.markActionAuthorityUnsynced(
								payload.snapshot().configRevision(),
								payload.snapshot().authorityEpoch()
						);
						accuracy.resetForAuthorityBoundary();
						counterStopSounds.clearForAuthorityBoundary();
						aimProbes.clearForAuthorityBoundary();
						actionDispatcher.clearForAuthorityBoundary();
						secondaryUses.clearForAuthorityBoundary(
								payload.snapshot().authorityEpoch()
						);
						primaryActions.clearForAuthorityBoundary(
								payload.snapshot().authorityEpoch()
						);
						releaseUses.clearForAuthorityBoundary(
								payload.snapshot().authorityEpoch()
						);
						if (advanced) {
							ClientAimProbeLog.logBoundary(
									payload.snapshot().configRevision(),
									before.authorityEpoch(),
									payload.snapshot().authorityEpoch(),
									ClientAimProbeLog.BoundarySource.SNAPSHOT_FALLBACK,
									aimProbes.nextProbeId()
							);
						}
					}
				}
		);
		ClientPlayNetworking.registerGlobalReceiver(
				AuthorityBoundaryS2C.TYPE,
				(payload, context) -> {
					ClientRuntimeState.Snapshot before = runtime.snapshot();
					if (serverAccuracy.beginAuthorityBoundary(
							payload.configRevision(),
							payload.authorityEpoch(),
							before
					)) {
						boolean advanced = runtime.applyActionAuthority(
								payload.configRevision(),
								payload.authorityEpoch(),
								payload.sessionSeed(),
								payload.initialActionId()
						);
						if (!advanced) {
							runtime.markActionAuthorityUnsynced(
									payload.configRevision(),
									payload.authorityEpoch()
							);
						}
						accuracy.resetForAuthorityBoundary();
						counterStopSounds.clearForAuthorityBoundary();
						aimProbes.clearForAuthorityBoundary();
						actionDispatcher.clearForAuthorityBoundary();
						secondaryUses.clearForAuthorityBoundary(
								payload.authorityEpoch()
						);
						primaryActions.clearForAuthorityBoundary(
								payload.authorityEpoch()
						);
						releaseUses.clearForAuthorityBoundary(
								payload.authorityEpoch()
						);
						if (advanced) {
							ClientAimProbeLog.logBoundary(
									payload.configRevision(),
									before.authorityEpoch(),
									payload.authorityEpoch(),
									ClientAimProbeLog.BoundarySource.PACKET,
									aimProbes.nextProbeId()
							);
						}
					}
				}
		);
		ClientPlayNetworking.registerGlobalReceiver(
				CounterStopSuccessS2C.TYPE,
				(payload, context) -> counterStopSoundController.accept(
						payload,
						runtime.view()
				)
		);
		ClientPlayNetworking.registerGlobalReceiver(
				AimProbeResultS2C.TYPE,
				(payload, context) -> {
					if (aimProbes.accept(payload, runtime.snapshot())) {
						aimProbes.latest().ifPresent(ClientAimProbeLog::logResult);
					}
				}
		);
		ClientPlayNetworking.registerGlobalReceiver(
				SecondaryUseResultS2C.TYPE,
				(payload, context) -> secondaryUses.receive(payload)
		);
		ClientPlayNetworking.registerGlobalReceiver(
				PrimaryActionResultS2C.TYPE,
				(payload, context) -> primaryActions.receive(payload)
		);
		ClientPlayNetworking.registerGlobalReceiver(
				PrimaryMiningEndedS2C.TYPE,
				(payload, context) -> primaryActions.receive(payload)
		);
		ClientPlayNetworking.registerGlobalReceiver(
				ReleaseUseResultS2C.TYPE,
				(payload, context) -> releaseUses.receive(payload)
		);
		ClientConfigurationConnectionEvents.INIT.register(
				(listener, client) -> {
					clearSession(listener);
					client.execute(() -> reset(
							runtime, accuracy, serverAccuracy, counterStopSounds, aimProbes,
							actionDispatcher, secondaryUses, primaryActions,
							releaseUses
					));
				}
		);
		ClientConfigurationConnectionEvents.DISCONNECT.register(
				(listener, client) -> {
					clearSession(listener);
					client.execute(() -> reset(
							runtime, accuracy, serverAccuracy, counterStopSounds, aimProbes,
							actionDispatcher, secondaryUses, primaryActions,
							releaseUses
					));
				}
		);
		ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> {
			serverAccuracy.clear();
			counterStopSounds.resetForSession();
			aimProbes.resetForSession();
			actionDispatcher.resetForSession();
			secondaryUses.resetForSession();
			primaryActions.resetForSession();
			releaseUses.resetForSession();
			ConnectionSession session = ((PacketContextProvider) listener)
					.getPacketContext()
					.get(MyGoProtocol.SESSION_KEY);
			if (session != null && session.accepted()) {
				runtime.activate(session);
				secondaryUses.clearForAuthorityBoundary(session.authorityEpoch());
				primaryActions.clearForAuthorityBoundary(session.authorityEpoch());
				releaseUses.clearForAuthorityBoundary(session.authorityEpoch());
				if (session.mode() == dev.reasonix.mygo.protocol.RuntimeMode.FULL) {
					accuracy.resetForSession(session.gameplayConfig().accuracy());
				} else {
					accuracy.resetForSession(GameplayConfig.defaults().accuracy());
				}
				MyGo.LOGGER.info(
						"MyGO runtime mode {} (revision {}, capabilities 0x{})",
						runtime.snapshot().mode(),
						session.configRevision(),
						Long.toHexString(session.negotiatedCapabilities().bits())
				);
			} else {
				reset(
						runtime, accuracy, serverAccuracy, counterStopSounds, aimProbes,
						actionDispatcher, secondaryUses, primaryActions,
						releaseUses
				);
				MyGo.LOGGER.info("MyGO runtime mode {}", runtime.snapshot().mode());
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register(
				(listener, client) -> {
					clearSession(listener);
					client.execute(() -> reset(
							runtime, accuracy, serverAccuracy, counterStopSounds, aimProbes,
							actionDispatcher, secondaryUses, primaryActions,
							releaseUses
					));
				}
		);
		registered = true;
	}

	private static void receiveHello(
			HandshakeHelloS2C hello,
			ClientConfigurationNetworking.Context context
	) {
		ClientHandshakeDecision decision = MyGoHandshake.validateHello(
				hello,
				MyGoProtocol.CLIENT_CAPABILITIES
		);
		decision.session().ifPresent(session -> context.packetContext().set(
				MyGoProtocol.SESSION_KEY,
				session
		));
		context.responseSender().sendPacket(new HandshakeAckC2S(
				MyGoProtocol.PROTOCOL_MAJOR,
				MyGoProtocol.PROTOCOL_MINOR,
				MyGoProtocol.CLIENT_CAPABILITIES.bits(),
				hello.sessionSeed(),
				hello.configRevision(),
				decision.result()
		));
		if (decision.result() != dev.reasonix.mygo.protocol.HandshakeResultCode.ACCEPTED) {
			MyGo.LOGGER.warn("Rejected MyGO server handshake: {}", decision.detail());
		}
	}

	private static void reset(
			ClientRuntimeState runtime,
			ClientAccuracyController accuracy,
			ClientServerAccuracyState serverAccuracy,
			ClientCounterStopSoundState counterStopSounds,
			ClientAimProbeState aimProbes,
			ClientActionDispatcher actionDispatcher,
			ClientSecondaryUseController secondaryUses,
			ClientPrimaryActionController primaryActions,
			ClientReleaseUseController releaseUses
	) {
		runtime.resetToFallback();
		accuracy.resetForSession(GameplayConfig.defaults().accuracy());
		serverAccuracy.clear();
		counterStopSounds.resetForSession();
		aimProbes.resetForSession();
		actionDispatcher.resetForSession();
		secondaryUses.resetForSession();
		primaryActions.resetForSession();
		releaseUses.resetForSession();
	}

	private static void clearSession(Object packetListener) {
		((PacketContextProvider) packetListener).getPacketContext().set(
				MyGoProtocol.SESSION_KEY,
				null
		);
	}
}
