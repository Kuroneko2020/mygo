package dev.reasonix.mygo.aim;

import dev.reasonix.mygo.accuracy.SpreadSample;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.AimToken;
import dev.reasonix.mygo.protocol.AimUnitSample;

import java.util.Objects;

/** Stateless client/server reconstruction of one token's relative aim offset. */
public final class HiddenAimResolver {
	private HiddenAimResolver() {
	}

	public static ResolvedAimOffset resolve(
			AimToken token,
			AccuracySnapshot snapshot,
			boolean randomizationEnabled
	) {
		AccuracySnapshot checkedSnapshot = Objects.requireNonNull(snapshot, "snapshot");
		return resolve(
				token,
				checkedSnapshot,
				checkedSnapshot.computation().totalSlope(),
				randomizationEnabled
		);
	}

	/**
	 * Resolves against a server-owned action-time slope while retaining the
	 * stored snapshot as the token identity. This avoids inventing a second
	 * snapshot with the same movement sequence for a read-only action preview.
	 */
	public static ResolvedAimOffset resolve(
			AimToken token,
			AccuracySnapshot snapshot,
			double sampledSlope,
			boolean randomizationEnabled
	) {
		AimToken checkedToken = Objects.requireNonNull(token, "token");
		AccuracySnapshot checkedSnapshot = Objects.requireNonNull(snapshot, "snapshot");
		requireMatchingIdentity(checkedToken, checkedSnapshot);
		if (!Double.isFinite(sampledSlope) || sampledSlope < 0.0) {
			throw new IllegalArgumentException(
					"sampledSlope must be finite and non-negative"
			);
		}

		SpreadSample relativeOffset = SpreadSample.ZERO;
		if (randomizationEnabled) {
			AimUnitSample unitSample = checkedToken.unitSample();
			relativeOffset = SpreadSample.fromUnitSamples(
					unitSample.radius01(),
					unitSample.angle01(),
					sampledSlope
			);
		}
		return new ResolvedAimOffset(
				checkedToken,
				sampledSlope,
				relativeOffset
		);
	}

	private static void requireMatchingIdentity(
			AimToken token,
			AccuracySnapshot snapshot
	) {
		if (token.moveSeq() != snapshot.moveSeq()) {
			throw new IllegalArgumentException("token moveSeq does not match snapshot");
		}
		if (token.configRevision() != snapshot.configRevision()) {
			throw new IllegalArgumentException(
					"token configRevision does not match snapshot"
			);
		}
		if (token.authorityEpoch() != snapshot.authorityEpoch()) {
			throw new IllegalArgumentException(
					"token authorityEpoch does not match snapshot"
			);
		}
	}
}
