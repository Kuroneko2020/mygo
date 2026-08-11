package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeHitKind;
import dev.reasonix.mygo.protocol.ProtocolLimits;
import dev.reasonix.mygo.protocol.payload.SecondaryUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.SecondaryUseResultS2C;

import java.util.Locale;
import java.util.Objects;

/** Stable F3-only records for ordered real-machine Stage 7A acceptance. */
public final class ClientSecondaryUseLog {
	private static final String PREFIX = "MYGO_ACTION v=1";

	private ClientSecondaryUseLog() {
	}

	public static void logSent(
			SecondaryUseAttemptC2S request,
			AccuracySnapshot snapshot
	) {
		MyGo.LOGGER.info("{}", formatSent(request, snapshot));
	}

	public static void logResult(SecondaryUseResultS2C result) {
		MyGo.LOGGER.info("{}", formatResult(result));
	}

	static String formatSent(
			SecondaryUseAttemptC2S request,
			AccuracySnapshot snapshot
	) {
		SecondaryUseAttemptC2S checkedRequest = Objects.requireNonNull(
				request,
				"request"
		);
		AccuracySnapshot checkedSnapshot = Objects.requireNonNull(snapshot, "snapshot");
		if (checkedRequest.moveSeq() != checkedSnapshot.moveSeq()
				|| checkedRequest.configRevision() != checkedSnapshot.configRevision()
				|| checkedRequest.authorityEpoch() != checkedSnapshot.authorityEpoch()) {
			throw new IllegalArgumentException("action and snapshot identities must match");
		}
		String motion = checkedSnapshot.airborne()
				? "AIRBORNE"
				: checkedSnapshot.computation().horizontalSpeed()
						<= ProtocolLimits.WIRE_FLOAT_EPSILON
						? "GROUND_STILL"
						: "GROUND_MOVING";
		return String.format(
				Locale.ROOT,
				PREFIX + " event=SENT action=%d move=%d rev=%d epoch=%d"
						+ " motion=%s h=%.5f air=%s support=%s slope=%.5f",
				checkedRequest.actionId(),
				checkedRequest.moveSeq(),
				checkedRequest.configRevision(),
				checkedRequest.authorityEpoch(),
				motion,
				checkedSnapshot.computation().horizontalSpeed(),
				checkedSnapshot.airborne(),
				checkedSnapshot.supportKind(),
				checkedSnapshot.computation().totalSlope()
		);
	}

	static String formatResult(SecondaryUseResultS2C result) {
		SecondaryUseResultS2C checked = Objects.requireNonNull(result, "result");
		boolean resolved = checked.outcome().hasResolvedAim();
		return String.format(
				Locale.ROOT,
				PREFIX + " event=RESULT action=%d move=%d rev=%d epoch=%d"
						+ " outcome=%s replay=%s expectedNext=%d hand=%s branch=%s"
						+ " clientSwing=%s offset=%s direction=%s target=%s region=%s",
				checked.actionId(),
				checked.moveSeq(),
				checked.configRevision(),
				checked.authorityEpoch(),
				checked.outcome(),
				checked.replayed(),
				checked.expectedNextActionId(),
				checked.hand(),
				checked.branch(),
				checked.clientSwing(),
				resolved ? pair(checked.offsetX(), checked.offsetY()) : "NA",
				resolved ? triple(
						checked.directionX(), checked.directionY(), checked.directionZ()
				) : "NA",
				target(checked),
				region(checked)
		);
	}

	private static String target(SecondaryUseResultS2C result) {
		if (!result.outcome().hasResolvedAim()) {
			return "NA";
		}
		AimProbeHit hit = result.hit();
		return switch (hit.kind()) {
			case NONE -> "NA";
			case MISS -> "MISS";
			case ENTITY -> "ENTITY@" + hit.entityUuid();
			case BLOCK -> blockTarget("BLOCK", hit);
			case WORLD_BORDER -> blockTarget("WORLD_BORDER", hit);
		};
	}

	private static String region(SecondaryUseResultS2C result) {
		return result.outcome().hasResolvedAim()
				&& result.hit().kind() == AimProbeHitKind.BLOCK
				? result.hit().regionStatus().name()
				: "NA";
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

	private static String pair(double x, double y) {
		return String.format(Locale.ROOT, "%.8f,%.8f", x, y);
	}

	private static String triple(double x, double y, double z) {
		return String.format(Locale.ROOT, "%.8f,%.8f,%.8f", x, y, z);
	}
}
