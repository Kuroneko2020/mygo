package dev.reasonix.mygo.client;

import java.util.Locale;

import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.client.protocol.ClientAimProbeState;
import dev.reasonix.mygo.client.protocol.ClientServerAccuracyState;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.target.BlockTargetProfile;
import dev.reasonix.mygo.target.BlockTargetRegionMath;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

final class CalibrationHud {
	private static final Identifier ELEMENT_ID =
			Identifier.fromNamespaceAndPath("mygo", "calibration");
	private static final int TEXT_COLOR = 0xFF55FFFF;

	private CalibrationHud() {
	}

	static void register(
			ClientAccuracyController accuracy,
			ClientRuntimeState runtime,
			ClientServerAccuracyState serverAccuracy,
			ClientAimProbeState aimProbes
	) {
		HudElementRegistry.addLast(
				ELEMENT_ID,
				(graphics, deltaTracker) -> {
					Minecraft client = Minecraft.getInstance();

					ClientRuntimeState.View runtimeView = runtime.view();
					ClientRuntimeState.Snapshot runtimeSnapshot = runtimeView.snapshot();
					if (!client.getDebugOverlay().showDebugScreen()
							|| runtimeSnapshot.mode() != RuntimeMode.FULL
							|| !runtimeView.appearance().appearanceEnabled()) {
						return;
					}
					BlockTargetProfile targetProfile = runtimeSnapshot
							.gameplayConfig()
							.blockTarget();

					String movement = accuracy.sampleAvailable()
							? String.format(
									Locale.ROOT,
									"MyGO h=%.5f  target-r=%.3f  floor=%.3f  recovery=%.3f  move=%.3f",
									accuracy.computation().horizontalSpeed(),
									accuracy.rawAccuracyRatio(),
									accuracy.instantFloorScale(),
									accuracy.recoveryScale(),
									accuracy.computation().movementScale()
							)
							: "MyGO movement sample unavailable";
					String state = String.format(
							Locale.ROOT,
							"MyGO v=%+.5f  air=%s  total=%.5f  slow=%s  brake=%s  dot=%+.3f",
							accuracy.verticalSpeed(),
							accuracy.airborne(),
							accuracy.computation().totalSlope(),
							accuracy.movingSlowly(),
							accuracy.counterStopping(),
							accuracy.counterInputDot()
					);
					String references = String.format(
							Locale.ROOT,
							"MyGO measured refs: h=%.5f  jump-v=%.5f",
							ClientAccuracyController.VANILLA_REFERENCE_SPEED,
							ClientAccuracyController.VANILLA_JUMP_VERTICAL_REFERENCE
					);
					String observedPeaks = String.format(
							Locale.ROOT,
							"MyGO held peaks: ground-h=%.5f  rising-v=%.5f",
							accuracy.observedGroundPeakHorizontalSpeed(),
							accuracy.observedPositiveAirVerticalPeak()
					);
					double targetPressure = BlockTargetRegionMath.inaccuracyScale(
							accuracy.computation().totalSlope(),
							accuracy.profile().maxMovementSlope()
					);
					String targetRegion = runtimeSnapshot.fullCapability(
							ActionCapability.TARGET_REGION_PREVIEW
					)
							? String.format(
									Locale.ROOT,
									"MyGO target-preview: pressure=%.3f  side=%.3f  mode=%s",
									targetPressure,
									targetProfile.sideLengthRatio(targetPressure),
									targetProfile.mode()
							)
							: "MyGO target-preview: inactive outside negotiated FULL mode";
					String protocol = String.format(
							Locale.ROOT,
							"MyGO runtime=%s  revision=%d  caps=0x%s",
							runtimeSnapshot.mode(),
							runtimeSnapshot.configRevision(),
							Long.toHexString(runtimeSnapshot.capabilities().bits())
					);
					String server = serverAccuracy.latest()
							.map(CalibrationHud::serverLine)
							.orElse("MyGO server snapshot: waiting for authoritative sample");
					String probe = aimProbes.latest()
							.map(CalibrationHud::probeLine)
							.orElse("MyGO probe: press an eligible left/right action while F3 is open");
					String probeRay = aimProbes.latest()
							.map(CalibrationHud::probeRayLine)
							.orElse("MyGO probe ray: waiting; vanilla action remains untouched");
					int y = graphics.guiHeight() - 95;
					graphics.text(client.font, protocol, 4, y, TEXT_COLOR, true);
					graphics.text(client.font, movement, 4, y + 10, TEXT_COLOR, true);
					graphics.text(client.font, state, 4, y + 20, TEXT_COLOR, true);
					graphics.text(client.font, server, 4, y + 30, TEXT_COLOR, true);
					graphics.text(client.font, probe, 4, y + 40, TEXT_COLOR, true);
					graphics.text(client.font, probeRay, 4, y + 50, TEXT_COLOR, true);
					graphics.text(client.font, targetRegion, 4, y + 60, TEXT_COLOR, true);
					graphics.text(client.font, observedPeaks, 4, y + 70, TEXT_COLOR, true);
					graphics.text(client.font, references, 4, y + 80, TEXT_COLOR, true);
				}
		);
	}

	private static String serverLine(AccuracySnapshot snapshot) {
		return String.format(
				Locale.ROOT,
				"MyGO server epoch=%d seq=%d  h=%.5f  air=%s/%s  recovery=%.3f  move=%.3f",
				snapshot.authorityEpoch(),
				snapshot.moveSeq(),
				snapshot.computation().horizontalSpeed(),
				snapshot.airborne(),
				snapshot.supportKind(),
				snapshot.recoveryScale(),
				snapshot.computation().movementScale()
		);
	}

	private static String probeLine(ClientAimProbeState.Comparison comparison) {
		String localStatus = comparison.local()
				.map(value -> value.status().name())
				.orElse("MISSING");
		return String.format(
				Locale.ROOT,
				"MyGO probe id=%d seq=%d kind=%s C/S=%s/%s offΔ=%.8f dirΔ=%.8f%s",
				comparison.server().probeId(),
				comparison.server().moveSeq(),
				comparison.server().actionKind(),
				localStatus,
				comparison.server().status(),
				comparison.offsetDelta(),
				comparison.directionDelta(),
				comparison.server().replayed() ? " replay" : ""
		);
	}

	private static String probeRayLine(ClientAimProbeState.Comparison comparison) {
		String clientHit = comparison.local()
				.map(value -> hitLabel(value.hit()))
				.orElse("MISSING");
		String serverHit = hitLabel(comparison.server().hit());
		String targetMatch = comparison.local().isEmpty()
				? "n/a"
				: comparison.targetMatches() ? "match" : "mismatch";
		String regionMatch = comparison.local().isEmpty()
				? "n/a"
				: comparison.regionMatches() ? "match" : "mismatch";
		return String.format(
				Locale.ROOT,
				"MyGO ray C=%s  S=%s  target=%s region=%s; vanilla action untouched",
				clientHit,
				serverHit,
				targetMatch,
				regionMatch
		);
	}

	private static String hitLabel(dev.reasonix.mygo.protocol.AimProbeHit hit) {
		return switch (hit.kind()) {
			case NONE, MISS -> hit.kind().name();
			case ENTITY -> "ENTITY:" + hit.entityUuid().toString().substring(0, 8);
			case BLOCK, WORLD_BORDER -> String.format(
					Locale.ROOT,
					"%s:%d,%d,%d/%s/%s",
					hit.kind(),
					hit.blockX(),
					hit.blockY(),
					hit.blockZ(),
					hit.face(),
					hit.regionStatus()
			);
		};
	}
}
