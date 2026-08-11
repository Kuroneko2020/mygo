package dev.reasonix.mygo.client.feedback;

import java.util.Map;
import java.util.TreeMap;

/** Session-scoped Style 5 pulse derived only from authoritative action results. */
public final class ClientCrosshairPulseState {
	public static final double MAX_PULSE_PIXELS = 6.0;
	public static final long PULSE_DURATION_NANOS = 120_000_000L;

	private final SeenActionIds seenActionIds = new SeenActionIds();
	private long authorityEpoch;
	private long pulseStartedAtNanos;
	private boolean active;

	public synchronized void clearForAuthorityBoundary(long newAuthorityEpoch) {
		if (newAuthorityEpoch <= 0L) {
			throw new IllegalArgumentException("authority epoch must be positive");
		}
		clearTransientState();
		authorityEpoch = newAuthorityEpoch;
	}

	public synchronized void resetForSession() {
		clearTransientState();
		authorityEpoch = 0L;
	}

	public synchronized boolean accept(
			long resultAuthorityEpoch,
			long actionId,
			long nowNanos
	) {
		if (resultAuthorityEpoch <= 0L) {
			throw new IllegalArgumentException("authority epoch must be positive");
		}
		if (actionId < 0L) {
			throw new IllegalArgumentException("actionId must not be negative");
		}
		if (authorityEpoch == 0L || resultAuthorityEpoch != authorityEpoch) {
			return false;
		}
		if (!seenActionIds.add(actionId)) {
			return false;
		}
		pulseStartedAtNanos = nowNanos;
		active = true;
		return true;
	}

	public synchronized double pulsePixels(long nowNanos) {
		if (!active) {
			return 0.0;
		}
		long elapsed = nowNanos - pulseStartedAtNanos;
		if (elapsed <= 0L) {
			return MAX_PULSE_PIXELS;
		}
		if (elapsed >= PULSE_DURATION_NANOS) {
			active = false;
			return 0.0;
		}
		return MAX_PULSE_PIXELS
				* (1.0 - (double) elapsed / PULSE_DURATION_NANOS);
	}

	private void clearTransientState() {
		seenActionIds.clear();
		active = false;
		pulseStartedAtNanos = 0L;
	}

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
