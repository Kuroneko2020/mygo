package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.ProtocolLimits;
import dev.reasonix.mygo.protocol.payload.ReleaseUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.ReleaseUseResultS2C;

import java.util.Locale;
import java.util.Objects;

/** Stable F3-only records for Stage 9B release-use acceptance. */
public final class ClientReleaseUseLog {
	private static final String PREFIX = "MYGO_RELEASE v=1";

	private ClientReleaseUseLog() {
	}

	public static void logSent(
			ReleaseUseAttemptC2S request,
			AccuracySnapshot snapshot
	) {
		MyGo.LOGGER.info("{}", formatSent(request, snapshot));
	}

	public static void logResult(ReleaseUseResultS2C result) {
		MyGo.LOGGER.info("{}", formatResult(result));
	}

	static String formatSent(
			ReleaseUseAttemptC2S request,
			AccuracySnapshot snapshot
	) {
		ReleaseUseAttemptC2S checkedRequest = Objects.requireNonNull(
				request, "request"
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
						+ " clickYaw=%.5f clickPitch=%.5f"
						+ " motion=%s h=%.5f air=%s support=%s slope=%.5f",
				checkedRequest.actionId(), checkedRequest.moveSeq(),
				checkedRequest.configRevision(), checkedRequest.authorityEpoch(),
				checkedRequest.clickYaw(), checkedRequest.clickPitch(), motion,
				checkedSnapshot.computation().horizontalSpeed(), checkedSnapshot.airborne(),
				checkedSnapshot.supportKind(), checkedSnapshot.computation().totalSlope()
		);
	}

	static String formatResult(ReleaseUseResultS2C result) {
		ReleaseUseResultS2C checked = Objects.requireNonNull(result, "result");
		boolean resolved = checked.outcome().hasResolvedAim();
		return String.format(
				Locale.ROOT,
				PREFIX + " event=RESULT action=%d move=%d rev=%d epoch=%d"
						+ " outcome=%s replay=%s expectedNext=%d projectiles=%d"
						+ " slope=%s offset=%s direction=%s",
				checked.actionId(), checked.moveSeq(), checked.configRevision(),
				checked.authorityEpoch(), checked.outcome(), checked.replayed(),
				checked.expectedNextActionId(), checked.projectileCount(),
				resolved ? number(checked.sampledSlope()) : "NA",
				resolved ? pair(checked.offsetX(), checked.offsetY()) : "NA",
				resolved ? triple(
						checked.directionX(), checked.directionY(), checked.directionZ()
				) : "NA"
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
