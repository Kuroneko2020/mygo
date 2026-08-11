package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.accuracy.Direction3;
import dev.reasonix.mygo.accuracy.SpreadSample;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeStatus;
import dev.reasonix.mygo.protocol.payload.AimProbeResultS2C;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Client-only pending predictions and the latest F3 comparison. */
public final class ClientAimProbeState {
	private static final int MAX_PENDING = 64;

	private final Map<Long, LocalPrediction> pending = new LinkedHashMap<>();
	private long nextProbeId;
	private Comparison latest;

	public synchronized long allocateProbeId() {
		if (nextProbeId == Long.MAX_VALUE) {
			throw new IllegalStateException("aim probe sequence exhausted");
		}
		return nextProbeId++;
	}

	public synchronized void remember(LocalPrediction prediction) {
		LocalPrediction checked = Objects.requireNonNull(prediction, "prediction");
		if (checked.probeId() >= nextProbeId) {
			throw new IllegalArgumentException("prediction probe id has not been allocated");
		}
		pending.put(checked.probeId(), checked);
		while (pending.size() > MAX_PENDING) {
			Long eldest = pending.keySet().iterator().next();
			pending.remove(eldest);
		}
	}

	public synchronized boolean accept(
			AimProbeResultS2C server,
			ClientRuntimeState.Snapshot runtime
	) {
		Objects.requireNonNull(server, "server");
		Objects.requireNonNull(runtime, "runtime");
		if (!runtime.authorityReady()
				|| server.configRevision() != runtime.configRevision()
				|| server.authorityEpoch() != runtime.authorityEpoch()
				|| server.probeId() >= nextProbeId) {
			return false;
		}
		LocalPrediction local = pending.get(server.probeId());
		if (local != null && !local.identityMatches(server)) {
			return false;
		}
		pending.remove(server.probeId());
		latest = Comparison.of(local, server);
		return true;
	}

	/** Drops comparisons from the previous epoch without reusing probe ids. */
	public synchronized void clearForAuthorityBoundary() {
		pending.clear();
		latest = null;
	}

	/** A new connection owns a new seed, so its independent probe sequence restarts. */
	public synchronized void resetForSession() {
		pending.clear();
		latest = null;
		nextProbeId = 0L;
	}

	public synchronized Optional<Comparison> latest() {
		return Optional.ofNullable(latest);
	}

	public synchronized long nextProbeId() {
		return nextProbeId;
	}

	public synchronized int pendingCount() {
		return pending.size();
	}

	public record LocalPrediction(
			long probeId,
			long moveSeq,
			long configRevision,
			long authorityEpoch,
			ActionKind actionKind,
			AimProbeStatus status,
			SpreadSample offset,
			Direction3 direction,
			AimProbeHit hit
	) {
		public LocalPrediction {
			if (probeId < 0L || moveSeq < 0L) {
				throw new IllegalArgumentException("probeId and moveSeq must not be negative");
			}
			if (configRevision <= 0L || authorityEpoch <= 0L) {
				throw new IllegalArgumentException("revision and epoch must be positive");
			}
			Objects.requireNonNull(actionKind, "actionKind");
			Objects.requireNonNull(status, "status");
			Objects.requireNonNull(offset, "offset");
			Objects.requireNonNull(direction, "direction");
			Objects.requireNonNull(hit, "hit");
		}

		public static LocalPrediction rejected(
				long probeId,
				long moveSeq,
				long configRevision,
				long authorityEpoch,
				ActionKind actionKind,
				AimProbeStatus status
		) {
			if (status == AimProbeStatus.OK) {
				throw new IllegalArgumentException("rejected prediction cannot be OK");
			}
			return new LocalPrediction(
					probeId,
					moveSeq,
					configRevision,
					authorityEpoch,
					actionKind,
					status,
					SpreadSample.ZERO,
					new Direction3(0.0, 0.0, 0.0),
					AimProbeHit.none()
			);
		}

		boolean identityMatches(AimProbeResultS2C server) {
			return probeId == server.probeId()
					&& moveSeq == server.moveSeq()
					&& configRevision == server.configRevision()
					&& authorityEpoch == server.authorityEpoch()
					&& actionKind == server.actionKind();
		}
	}

	public record Comparison(
			Optional<LocalPrediction> local,
			AimProbeResultS2C server,
			double offsetDelta,
			double directionDelta,
			boolean targetMatches,
			boolean regionMatches
	) {
		public Comparison {
			Objects.requireNonNull(local, "local");
			Objects.requireNonNull(server, "server");
			if (!Double.isFinite(offsetDelta) || !Double.isFinite(directionDelta)) {
				throw new IllegalArgumentException("comparison deltas must be finite");
			}
		}

		static Comparison of(
				LocalPrediction local,
				AimProbeResultS2C server
		) {
			if (local == null) {
				return new Comparison(
						Optional.empty(),
						server,
						0.0,
						0.0,
						false,
						false
				);
			}
			double offsetDelta = Math.hypot(
					local.offset().offsetX() - server.offsetX(),
					local.offset().offsetY() - server.offsetY()
			);
			double directionDelta = Math.sqrt(
					square(local.direction().x() - server.directionX())
							+ square(local.direction().y() - server.directionY())
							+ square(local.direction().z() - server.directionZ())
			);
			return new Comparison(
					Optional.of(local),
					server,
					offsetDelta,
					directionDelta,
					local.hit().sameTarget(server.hit()),
					local.hit().regionStatus() == server.hit().regionStatus()
			);
		}

		public boolean statusMatches() {
			return local.map(value -> value.status() == server.status()).orElse(false);
		}

		private static double square(double value) {
			return value * value;
		}
	}
}
