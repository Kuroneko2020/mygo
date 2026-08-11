package dev.reasonix.mygo.protocol;

import dev.reasonix.mygo.protocol.payload.PrimaryActionAttemptC2S;
import dev.reasonix.mygo.protocol.payload.PrimaryActionResultS2C;
import dev.reasonix.mygo.protocol.payload.PrimaryMiningEndedS2C;

import java.util.Objects;

/**
 * Dependency-light identity and locked relative aim for one block attempt.
 * Runtime-only tool, level, and vanilla destroy-state guards deliberately stay
 * outside this protocol value.
 */
public record PrimaryMiningLease(
		AimToken token,
		int blockX,
		int blockY,
		int blockZ,
		AimProbeFace initialFace,
		double sampledSlope,
		double offsetX,
		double offsetY
) {
	private static final double SLOPE_EPSILON = 1.0e-12;

	public PrimaryMiningLease {
		Objects.requireNonNull(token, "token");
		if (token.actionKind() != ActionKind.PRIMARY_ACTION) {
			throw new IllegalArgumentException("primary mining requires PRIMARY_ACTION");
		}
		if (Objects.requireNonNull(initialFace, "initialFace") == AimProbeFace.NONE) {
			throw new IllegalArgumentException("primary mining requires a block face");
		}
		requireFinite(sampledSlope, "sampledSlope");
		requireFinite(offsetX, "offsetX");
		requireFinite(offsetY, "offsetY");
		if (sampledSlope < 0.0) {
			throw new IllegalArgumentException("sampledSlope must not be negative");
		}
		double radius = Math.hypot(offsetX, offsetY);
		if (radius > sampledSlope + SLOPE_EPSILON) {
			throw new IllegalArgumentException("offset must remain within sampledSlope");
		}
	}

	public static PrimaryMiningLease from(
			PrimaryActionAttemptC2S request,
			PrimaryActionResultS2C result
	) {
		Objects.requireNonNull(request, "request");
		Objects.requireNonNull(result, "result");
		if (!result.matches(request)
				|| result.outcome() != ActionSettlementOutcome.AIM_ACCEPTED
				|| result.branch() != ActionExecutionBranch.BLOCK
				|| result.hit().kind() != AimProbeHitKind.BLOCK) {
			throw new IllegalArgumentException("result is not an accepted block permit");
		}
		AimProbeHit hit = result.hit();
		return new PrimaryMiningLease(
				new AimToken(
						request.sessionSeed(),
						request.actionId(),
						request.moveSeq(),
						ActionKind.PRIMARY_ACTION,
						request.configRevision(),
						request.authorityEpoch()
				),
				hit.blockX(),
				hit.blockY(),
				hit.blockZ(),
				hit.face(),
				result.sampledSlope(),
				result.offsetX(),
				result.offsetY()
		);
	}

	public boolean matches(PrimaryMiningEndedS2C ended) {
		Objects.requireNonNull(ended, "ended");
		return ended.sessionSeed() == token.sessionSeed()
				&& ended.actionId() == token.actionId()
				&& ended.moveSeq() == token.moveSeq()
				&& ended.configRevision() == token.configRevision()
				&& ended.authorityEpoch() == token.authorityEpoch()
				&& ended.blockX() == blockX
				&& ended.blockY() == blockY
				&& ended.blockZ() == blockZ
				&& ended.initialFace() == initialFace;
	}

	private static void requireFinite(double value, String name) {
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException(name + " must be finite");
		}
	}
}
