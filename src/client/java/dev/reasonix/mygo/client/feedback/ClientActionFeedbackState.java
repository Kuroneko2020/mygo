package dev.reasonix.mygo.client.feedback;

import dev.reasonix.mygo.config.ClientAppearanceConfig;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Client-only transient marker state. It owns no networking or rendering and
 * accepts only results already validated as belonging to the active authority.
 */
public final class ClientActionFeedbackState {
	public static final int MAX_MARKERS = 64;
	private static final long NANOS_PER_SECOND = 1_000_000_000L;

	private final ArrayDeque<Marker> markers = new ArrayDeque<>(MAX_MARKERS);
	private final SeenActionIds seenActionIds = new SeenActionIds();
	private long authorityEpoch;

	/**
	 * Starts a new authority epoch and drops every marker and deduplication key
	 * owned by the previous epoch.
	 */
	public synchronized void clearForAuthorityBoundary(long newAuthorityEpoch) {
		if (newAuthorityEpoch <= 0L) {
			throw new IllegalArgumentException("authority epoch must be positive");
		}
		clearTransientState();
		authorityEpoch = newAuthorityEpoch;
	}

	/** Drops all connection-owned state and leaves this instance unbound. */
	public synchronized void resetForSession() {
		clearTransientState();
		authorityEpoch = 0L;
	}

	/**
	 * Records one authoritative marker if its {@code (epoch, actionId)} identity
	 * has not been observed before. A replay may therefore be the first accepted
	 * result, while later copies cannot restart the marker lifetime.
	 */
	public synchronized boolean accept(
			long resultAuthorityEpoch,
			long actionId,
			MarkerKind kind,
			double offsetX,
			double offsetY,
			double lifetimeSeconds,
			long nowNanos
	) {
		if (resultAuthorityEpoch <= 0L) {
			throw new IllegalArgumentException("authority epoch must be positive");
		}
		if (actionId < 0L) {
			throw new IllegalArgumentException("actionId must not be negative");
		}
		Objects.requireNonNull(kind, "kind");
		requireFinite(offsetX, "offsetX");
		requireFinite(offsetY, "offsetY");
		long lifetimeNanos = lifetimeNanos(lifetimeSeconds);

		if (authorityEpoch == 0L || resultAuthorityEpoch != authorityEpoch) {
			return false;
		}
		if (!seenActionIds.add(actionId)) {
			return false;
		}

		tickInternal(nowNanos);
		while (markers.size() >= MAX_MARKERS) {
			markers.removeFirst();
		}
		markers.addLast(new Marker(
				resultAuthorityEpoch,
				actionId,
				kind,
				offsetX,
				offsetY,
				nowNanos,
				nowNanos + lifetimeNanos
		));
		return true;
	}

	public synchronized void tick(long nowNanos) {
		tickInternal(nowNanos);
	}

	/** Returns an immutable insertion-ordered view after expiring old markers. */
	public synchronized List<Marker> snapshot(long nowNanos) {
		tickInternal(nowNanos);
		return List.copyOf(new ArrayList<>(markers));
	}

	public synchronized int markerCount() {
		return markers.size();
	}

	public synchronized long authorityEpoch() {
		return authorityEpoch;
	}

	private void tickInternal(long nowNanos) {
		markers.removeIf(marker -> marker.expiredAt(nowNanos));
	}

	private void clearTransientState() {
		markers.clear();
		seenActionIds.clear();
	}

	private static long lifetimeNanos(double lifetimeSeconds) {
		if (!Double.isFinite(lifetimeSeconds)
				|| lifetimeSeconds <= 0.0
				|| lifetimeSeconds > ClientAppearanceConfig.MAX_ACTION_MARKER_DURATION_SECONDS) {
			throw new IllegalArgumentException(
					"marker lifetime must be finite, greater than zero, and at most "
							+ ClientAppearanceConfig.MAX_ACTION_MARKER_DURATION_SECONDS
			);
		}
		return Math.max(1L, Math.round(lifetimeSeconds * NANOS_PER_SECOND));
	}

	private static void requireFinite(double value, String name) {
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException(name + " must be finite");
		}
	}

	public record Marker(
			long authorityEpoch,
			long actionId,
			MarkerKind kind,
			double offsetX,
			double offsetY,
			long createdAtNanos,
			long expiresAtNanos
	) {
		public Marker {
			if (authorityEpoch <= 0L) {
				throw new IllegalArgumentException("authority epoch must be positive");
			}
			if (actionId < 0L) {
				throw new IllegalArgumentException("actionId must not be negative");
			}
			Objects.requireNonNull(kind, "kind");
			requireFinite(offsetX, "offsetX");
			requireFinite(offsetY, "offsetY");
		}

		public boolean expiredAt(long nowNanos) {
			return nowNanos - expiresAtNanos >= 0L;
		}
	}

	/** Exact compact membership for the normally contiguous action-id stream. */
	private static final class SeenActionIds {
		private final TreeMap<Long, Long> ranges = new TreeMap<>();

		boolean add(long actionId) {
			Map.Entry<Long, Long> lower = ranges.floorEntry(actionId);
			if (lower != null && actionId <= lower.getValue()) {
				return false;
			}

			Map.Entry<Long, Long> higher = ranges.ceilingEntry(actionId);
			boolean joinsLower = lower != null
					&& lower.getValue() != Long.MAX_VALUE
					&& lower.getValue() + 1L == actionId;
			boolean joinsHigher = higher != null
					&& actionId != Long.MAX_VALUE
					&& actionId + 1L == higher.getKey();

			if (joinsLower && joinsHigher) {
				ranges.put(lower.getKey(), higher.getValue());
				ranges.remove(higher.getKey());
			} else if (joinsLower) {
				ranges.put(lower.getKey(), actionId);
			} else if (joinsHigher) {
				long higherEnd = higher.getValue();
				ranges.remove(higher.getKey());
				ranges.put(actionId, higherEnd);
			} else {
				ranges.put(actionId, actionId);
			}
			return true;
		}

		void clear() {
			ranges.clear();
		}
	}
}
