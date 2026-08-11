package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeHitKind;
import dev.reasonix.mygo.protocol.AimProbeStatus;
import dev.reasonix.mygo.protocol.ProtocolLimits;
import dev.reasonix.mygo.protocol.payload.AimProbeC2S;

import java.util.Locale;
import java.util.Objects;

/** Stable INFO-level records consumed after an ordered real-machine test. */
public final class ClientAimProbeLog {
	private static final String PREFIX = "MYGO_DIAG v=1";

	private ClientAimProbeLog() {
	}

	public static void logSent(
			AimProbeC2S request,
			AccuracySnapshot snapshot,
			ClientAimProbeState.LocalPrediction local
	) {
		MyGo.LOGGER.info("{}", formatSent(request, snapshot, local));
	}

	public static void logResult(ClientAimProbeState.Comparison comparison) {
		MyGo.LOGGER.info("{}", formatResult(comparison));
	}

	public static void logBoundary(
			long revision,
			long fromEpoch,
			long toEpoch,
			BoundarySource source,
			long nextProbeId
	) {
		MyGo.LOGGER.info(
				"{}",
				formatBoundary(revision, fromEpoch, toEpoch, source, nextProbeId)
		);
	}

	static String formatSent(
			AimProbeC2S request,
			AccuracySnapshot snapshot,
			ClientAimProbeState.LocalPrediction local
	) {
		AimProbeC2S checkedRequest = Objects.requireNonNull(request, "request");
		AccuracySnapshot checkedSnapshot = Objects.requireNonNull(snapshot, "snapshot");
		ClientAimProbeState.LocalPrediction checkedLocal = Objects.requireNonNull(
				local,
				"local"
		);
		if (checkedRequest.probeId() != checkedLocal.probeId()
				|| checkedRequest.moveSeq() != checkedSnapshot.moveSeq()
				|| checkedRequest.moveSeq() != checkedLocal.moveSeq()
				|| checkedRequest.configRevision() != checkedSnapshot.configRevision()
				|| checkedRequest.configRevision() != checkedLocal.configRevision()
				|| checkedRequest.authorityEpoch() != checkedSnapshot.authorityEpoch()
				|| checkedRequest.authorityEpoch() != checkedLocal.authorityEpoch()
				|| checkedRequest.actionKind() != checkedLocal.actionKind()) {
			throw new IllegalArgumentException("sent diagnostic identities must match");
		}
		String motion = checkedSnapshot.airborne()
				? "AIRBORNE"
				: checkedSnapshot.computation().horizontalSpeed()
						<= ProtocolLimits.WIRE_FLOAT_EPSILON
						? "GROUND_STILL"
						: "GROUND_MOVING";
		return String.format(
				Locale.ROOT,
				PREFIX + " event=SENT probe=%d move=%d rev=%d epoch=%d kind=%s"
						+ " motion=%s h=%.5f air=%s support=%s slope=%.5f"
						+ " cStatus=%s cTarget=%s cRegion=%s",
				checkedRequest.probeId(),
				checkedRequest.moveSeq(),
				checkedRequest.configRevision(),
				checkedRequest.authorityEpoch(),
				checkedRequest.actionKind(),
				motion,
				checkedSnapshot.computation().horizontalSpeed(),
				checkedSnapshot.airborne(),
				checkedSnapshot.supportKind(),
				checkedSnapshot.computation().totalSlope(),
				checkedLocal.status(),
				target(checkedLocal.status(), checkedLocal.hit()),
				region(checkedLocal.status(), checkedLocal.hit())
		);
	}

	static String formatResult(ClientAimProbeState.Comparison comparison) {
		ClientAimProbeState.Comparison checked = Objects.requireNonNull(
				comparison,
				"comparison"
		);
		ClientAimProbeState.LocalPrediction local = checked.local().orElse(null);
		AimProbeStatus clientStatus = local == null ? null : local.status();
		AimProbeStatus serverStatus = checked.server().status();
		boolean comparable = clientStatus == AimProbeStatus.OK
				&& serverStatus == AimProbeStatus.OK;
		boolean regionComparable = comparable
				&& local.hit().kind() == AimProbeHitKind.BLOCK
				&& checked.server().hit().kind() == AimProbeHitKind.BLOCK;
		return String.format(
				Locale.ROOT,
				PREFIX + " event=RESULT probe=%d move=%d rev=%d epoch=%d kind=%s"
						+ " cStatus=%s sStatus=%s replay=%s offDelta=%s dirDelta=%s"
						+ " cTarget=%s sTarget=%s cRegion=%s sRegion=%s"
						+ " targetMatch=%s regionMatch=%s",
				checked.server().probeId(),
				checked.server().moveSeq(),
				checked.server().configRevision(),
				checked.server().authorityEpoch(),
				checked.server().actionKind(),
				clientStatus == null ? "MISSING" : clientStatus,
				serverStatus,
				checked.server().replayed(),
				comparable ? fixed8(checked.offsetDelta()) : "NA",
				comparable ? fixed8(checked.directionDelta()) : "NA",
				local == null ? "NA" : target(clientStatus, local.hit()),
				target(serverStatus, checked.server().hit()),
				local == null ? "NA" : region(clientStatus, local.hit()),
				region(serverStatus, checked.server().hit()),
				comparable ? Boolean.toString(checked.targetMatches()) : "NA",
				regionComparable ? Boolean.toString(checked.regionMatches()) : "NA"
		);
	}

	static String formatBoundary(
			long revision,
			long fromEpoch,
			long toEpoch,
			BoundarySource source,
			long nextProbeId
	) {
		if (revision <= 0L || fromEpoch <= 0L || toEpoch <= fromEpoch) {
			throw new IllegalArgumentException("boundary identity must strictly advance");
		}
		if (nextProbeId < 0L) {
			throw new IllegalArgumentException("nextProbeId must not be negative");
		}
		return String.format(
				Locale.ROOT,
				PREFIX + " event=BOUNDARY rev=%d fromEpoch=%d toEpoch=%d"
						+ " source=%s nextProbe=%d",
				revision,
				fromEpoch,
				toEpoch,
				Objects.requireNonNull(source, "source"),
				nextProbeId
		);
	}

	private static String target(AimProbeStatus status, AimProbeHit hit) {
		if (status != AimProbeStatus.OK) {
			return "NA";
		}
		AimProbeHit checked = Objects.requireNonNull(hit, "hit");
		return switch (checked.kind()) {
			case NONE -> "NA";
			case MISS -> "MISS";
			case ENTITY -> "ENTITY@" + checked.entityUuid();
			case BLOCK -> blockTarget("BLOCK", checked);
			case WORLD_BORDER -> blockTarget("WORLD_BORDER", checked);
		};
	}

	private static String region(AimProbeStatus status, AimProbeHit hit) {
		if (status != AimProbeStatus.OK
				|| Objects.requireNonNull(hit, "hit").kind() != AimProbeHitKind.BLOCK) {
			return "NA";
		}
		return hit.regionStatus().name();
	}

	private static String blockTarget(String kind, AimProbeHit hit) {
		return String.format(
				Locale.ROOT,
				"%s@%d,%d,%d/%s",
				kind,
				hit.blockX(),
				hit.blockY(),
				hit.blockZ(),
				hit.face()
		);
	}

	private static String fixed8(double value) {
		return String.format(Locale.ROOT, "%.8f", value);
	}

	public enum BoundarySource {
		PACKET,
		SNAPSHOT_FALLBACK
	}
}
