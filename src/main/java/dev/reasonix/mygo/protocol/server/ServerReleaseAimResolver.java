package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.aim.AimViewBasis;
import dev.reasonix.mygo.aim.HiddenAimResolver;
import dev.reasonix.mygo.aim.ResolvedAimOffset;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.AimToken;

import java.util.Objects;
import java.util.Optional;

/** Resolves release-time hidden aim without raycasting or trusting request view. */
public final class ServerReleaseAimResolver {
	private ServerReleaseAimResolver() {
	}

	public static Optional<Resolution> resolve(
			ServerAccuracySession accuracy,
			AimToken token,
			AuthoritativeMovementSample currentSample,
			float authoritativeYaw,
			float authoritativePitch,
			boolean randomizationEnabled
	) {
		ServerAccuracySession checkedAccuracy = Objects.requireNonNull(
				accuracy, "accuracy"
		);
		AimToken checkedToken = Objects.requireNonNull(token, "token");
		AuthoritativeMovementSample checkedSample = Objects.requireNonNull(
				currentSample, "currentSample"
		);
		ResolvedActionAccuracy actionAccuracy = checkedAccuracy.resolveActionAccuracy(
				checkedToken.moveSeq(), checkedSample.serverTick(),
				checkedToken.authorityEpoch(), checkedSample
		).orElse(null);
		if (actionAccuracy == null) {
			return Optional.empty();
		}

		AccuracySnapshot snapshot = actionAccuracy.identitySnapshot();
		double sampledSlope = actionAccuracy.step().computation().totalSlope();
		AimToken resolvedToken = new AimToken(
				checkedToken.sessionSeed(), checkedToken.actionId(), snapshot.moveSeq(),
				checkedToken.actionKind(), checkedToken.configRevision(),
				checkedToken.authorityEpoch()
		);
		ResolvedAimOffset offset = HiddenAimResolver.resolve(
				resolvedToken, snapshot, sampledSlope, randomizationEnabled
		);
		AimViewBasis view = AimViewBasis.fromMinecraftYawPitch(
				authoritativeYaw, authoritativePitch
		);
		return Optional.of(new Resolution(
				snapshot, offset, view, actionAccuracy.source()
		));
	}

	public record Resolution(
			AccuracySnapshot identitySnapshot,
			ResolvedAimOffset aimOffset,
			AimViewBasis authoritativeView,
			ResolvedActionAccuracy.Source source
	) {
		public Resolution {
			Objects.requireNonNull(identitySnapshot, "identitySnapshot");
			Objects.requireNonNull(aimOffset, "aimOffset");
			Objects.requireNonNull(authoritativeView, "authoritativeView");
			Objects.requireNonNull(source, "source");
		}
	}
}
