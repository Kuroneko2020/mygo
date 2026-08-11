package dev.reasonix.mygo.protocol;

/**
 * Strict monotonically increasing action-id state with a bounded idempotent
 * replay window. Result caching is deliberately owned by the later action
 * layer; this class only classifies sequence positions.
 */
public final class ActionSequenceTracker {
	private final long initialActionId;
	private final int replayWindow;
	private long nextExpectedActionId;
	private boolean exhausted;

	public ActionSequenceTracker(long initialActionId, int replayWindow) {
		if (initialActionId < 0L) {
			throw new IllegalArgumentException("initialActionId must not be negative");
		}
		if (replayWindow < 0) {
			throw new IllegalArgumentException("replayWindow must not be negative");
		}
		this.initialActionId = initialActionId;
		this.replayWindow = replayWindow;
		this.nextExpectedActionId = initialActionId;
	}

	public ActionSequenceDecision observe(long actionId) {
		if (actionId < 0L) {
			return ActionSequenceDecision.REJECT_STALE;
		}
		if (exhausted) {
			return ActionSequenceDecision.REJECT_EXHAUSTED;
		}
		if (actionId == nextExpectedActionId) {
			if (nextExpectedActionId == Long.MAX_VALUE) {
				exhausted = true;
			} else {
				nextExpectedActionId++;
			}
			return ActionSequenceDecision.ACCEPT_NEW;
		}
		if (actionId > nextExpectedActionId) {
			return ActionSequenceDecision.REJECT_GAP;
		}

		long distance = nextExpectedActionId - actionId;
		return distance <= replayWindow
				? ActionSequenceDecision.REPLAY_CACHED
				: ActionSequenceDecision.REJECT_STALE;
	}

	public long nextExpectedActionId() {
		return nextExpectedActionId;
	}

	public boolean exhausted() {
		return exhausted;
	}

	public void reset() {
		nextExpectedActionId = initialActionId;
		exhausted = false;
	}
}
