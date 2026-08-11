package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeHitKind;
import dev.reasonix.mygo.protocol.ProtocolLimits;
import dev.reasonix.mygo.protocol.payload.PrimaryActionAttemptC2S;
import dev.reasonix.mygo.protocol.payload.PrimaryActionResultS2C;
import dev.reasonix.mygo.protocol.payload.PrimaryMiningEndedS2C;

import java.util.Locale;
import java.util.Objects;

/** Stable F3-only records for Stage 8 primary-action acceptance. */
public final class ClientPrimaryActionLog {
	private static final String PREFIX = "MYGO_PRIMARY v=1";

	private ClientPrimaryActionLog() {
	}

	public static void logSent(
			PrimaryActionAttemptC2S request,
			AccuracySnapshot snapshot
	) {
		MyGo.LOGGER.info("{}", formatSent(request, snapshot));
	}

	public static void logResult(PrimaryActionResultS2C result) {
		MyGo.LOGGER.info("{}", formatResult(result));
	}

	public static void logMiningEnded(PrimaryMiningEndedS2C ended) {
		MyGo.LOGGER.info("{}", formatMiningEnded(ended));
	}

	static String formatSent(
			PrimaryActionAttemptC2S request,
			AccuracySnapshot snapshot
	) {
		PrimaryActionAttemptC2S checked = Objects.requireNonNull(request, "request");
		AccuracySnapshot movement = Objects.requireNonNull(snapshot, "snapshot");
		if (checked.moveSeq() != movement.moveSeq()
				|| checked.configRevision() != movement.configRevision()
				|| checked.authorityEpoch() != movement.authorityEpoch()) {
			throw new IllegalArgumentException("action and snapshot identities must match");
		}
		String motion = movement.airborne()
				? "AIRBORNE"
				: movement.computation().horizontalSpeed()
						<= ProtocolLimits.WIRE_FLOAT_EPSILON
						? "GROUND_STILL"
						: "GROUND_MOVING";
		return String.format(
				Locale.ROOT,
				PREFIX + " event=SENT action=%d move=%d rev=%d epoch=%d"
						+ " phase=%s pipeline=%s predecessor=%s"
						+ " motion=%s h=%.5f air=%s support=%s slope=%.5f",
				checked.actionId(), checked.moveSeq(), checked.configRevision(),
				checked.authorityEpoch(), checked.phase(),
				checked.predecessorActionId() != PrimaryActionAttemptC2S.NO_PREDECESSOR,
				checked.predecessorActionId() == PrimaryActionAttemptC2S.NO_PREDECESSOR
						? "NA"
						: Long.toString(checked.predecessorActionId()),
				motion,
				movement.computation().horizontalSpeed(), movement.airborne(),
				movement.supportKind(), movement.computation().totalSlope()
		);
	}

	static String formatResult(PrimaryActionResultS2C result) {
		PrimaryActionResultS2C checked = Objects.requireNonNull(result, "result");
		boolean resolved = checked.outcome().hasResolvedAim();
		return String.format(
				Locale.ROOT,
				PREFIX + " event=RESULT action=%d move=%d rev=%d epoch=%d"
						+ " outcome=%s replay=%s expectedNext=%d branch=%s"
						+ " sampledSlope=%s offset=%s direction=%s target=%s region=%s",
				checked.actionId(), checked.moveSeq(), checked.configRevision(),
				checked.authorityEpoch(), checked.outcome(), checked.replayed(),
				checked.expectedNextActionId(), checked.branch(),
				resolved ? number(checked.sampledSlope()) : "NA",
				resolved ? pair(checked.offsetX(), checked.offsetY()) : "NA",
				resolved ? triple(
						checked.directionX(), checked.directionY(), checked.directionZ()
				) : "NA",
				resolved ? target(checked.hit()) : "NA",
				resolved && checked.hit().kind() == AimProbeHitKind.BLOCK
						? checked.hit().regionStatus().name()
						: "NA"
		);
	}

	static String formatMiningEnded(PrimaryMiningEndedS2C ended) {
		PrimaryMiningEndedS2C checked = Objects.requireNonNull(ended, "ended");
		return String.format(
				Locale.ROOT,
				PREFIX + " event=MINING_END action=%d move=%d rev=%d epoch=%d"
						+ " target=BLOCK@%d,%d,%d/%s reason=%s retry=%d",
				checked.actionId(), checked.moveSeq(), checked.configRevision(),
				checked.authorityEpoch(), checked.blockX(), checked.blockY(),
				checked.blockZ(), checked.initialFace(), checked.reason(),
				checked.retryDelayTicks()
		);
	}

	private static String target(AimProbeHit hit) {
		return switch (hit.kind()) {
			case NONE -> "NA";
			case MISS -> "MISS";
			case ENTITY -> "ENTITY@" + hit.entityUuid();
			case BLOCK -> blockTarget("BLOCK", hit);
			case WORLD_BORDER -> blockTarget("WORLD_BORDER", hit);
		};
	}

	private static String blockTarget(String kind, AimProbeHit hit) {
		return String.format(
				Locale.ROOT,
				"%s@%d,%d,%d/%s",
				kind, hit.blockX(), hit.blockY(), hit.blockZ(), hit.face()
		);
	}

	private static String number(double value) {
		return String.format(Locale.ROOT, "%.8f", value);
	}

	private static String pair(double x, double y) {
		return String.format(Locale.ROOT, "%.8f,%.8f", x, y);
	}

	private static String triple(double x, double y, double z) {
		return String.format(Locale.ROOT, "%.8f,%.8f,%.8f", x, y, z);
	}
}
