package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.protocol.PrimaryMiningEndReason;

import java.util.Objects;

/**
 * Per-session state for the latest mining lease and its one-shot successor
 * claim. It is intentionally independent from the global action replay cache,
 * so intervening non-mining action IDs cannot evict the predecessor.
 */
public final class ServerMiningPredecessorState {
	private LastMiningPredecessor lastMining;
	private BusyLatch busyLatch;

	/** Remembers the newest pending or active mining lease. */
	public void rememberMining(
			long actionId,
			long configRevision,
			long authorityEpoch
	) {
		MiningIdentity identity = identity(actionId, configRevision, authorityEpoch);
		if (lastMining != null && lastMining.identity().equals(identity)) {
			return;
		}
		lastMining = LastMiningPredecessor.active(identity);
		busyLatch = null;
	}

	/**
	 * Records an exact terminal END. Stale or duplicate END events are harmless.
	 * The retry deadline is inclusive: a retry of zero is eligible in the END
	 * tick, while a retry of five is eligible at {@code currentTick + 5}.
	 */
	public boolean recordEnd(
			long actionId,
			long configRevision,
			long authorityEpoch,
			PrimaryMiningEndReason reason,
			long currentTick,
			int retryAfterTicks
	) {
		Objects.requireNonNull(reason, "reason");
		if (currentTick < 0L) {
			throw new IllegalArgumentException("currentTick must be non-negative");
		}
		if (retryAfterTicks < 0) {
			throw new IllegalArgumentException("retryAfterTicks must be non-negative");
		}

		MiningIdentity identity = identity(actionId, configRevision, authorityEpoch);
		if (lastMining == null
				|| !lastMining.identity().equals(identity)
				|| lastMining.ended()) {
			return false;
		}

		long retryUntilTick = Math.addExact(currentTick, retryAfterTicks);
		lastMining = lastMining.ended(reason, retryUntilTick);
		if (busyLatch != null && busyLatch.predecessor().equals(identity)) {
			busyLatch = busyLatch.release();
		}
		return true;
	}

	/**
	 * Checks one newly admitted mining action and atomically claims its exact
	 * predecessor before downstream ray resolution.
	 */
	public MiningPredecessorAdmission admit(
			long successorActionId,
			long predecessorActionId,
			long configRevision,
			long authorityEpoch,
			long currentTick
	) {
		if (currentTick < 0L) {
			throw new IllegalArgumentException("currentTick must be non-negative");
		}
		if (successorActionId < 0L || predecessorActionId < 0L
				|| successorActionId <= predecessorActionId
				|| configRevision < 0L || authorityEpoch < 0L) {
			return MiningPredecessorAdmission.REJECTED_MISMATCH;
		}

		MiningIdentity requested = new MiningIdentity(
				predecessorActionId, configRevision, authorityEpoch
		);
		if (lastMining == null || !lastMining.identity().equals(requested)) {
			return MiningPredecessorAdmission.REJECTED_MISMATCH;
		}

		if (busyLatch != null && busyLatch.predecessor().equals(requested)) {
			if (!busyLatch.released()
					|| busyLatch.rejectedSuccessorActionId() == successorActionId) {
				return MiningPredecessorAdmission.REJECTED_BUSY;
			}
		}

		if (!lastMining.ended()) {
			if (busyLatch == null) {
				busyLatch = new BusyLatch(requested, successorActionId, false);
			}
			return MiningPredecessorAdmission.REJECTED_BUSY;
		}

		if (lastMining.claimedByActionId() != null) {
			return lastMining.claimedByActionId() == successorActionId
					? MiningPredecessorAdmission.CLAIM_REPLAY
					: MiningPredecessorAdmission.REJECTED_MISMATCH;
		}

		if (lastMining.endReason() != PrimaryMiningEndReason.BROKEN
				|| currentTick < lastMining.retryUntilTick()) {
			return MiningPredecessorAdmission.REJECTED_RETRY;
		}

		lastMining = lastMining.claim(successorActionId);
		return MiningPredecessorAdmission.CLAIMED;
	}

	/** Clears both predecessor and BUSY identity at an authority/session boundary. */
	public void clear() {
		lastMining = null;
		busyLatch = null;
	}

	private static MiningIdentity identity(
			long actionId,
			long configRevision,
			long authorityEpoch
	) {
		if (actionId < 0L || configRevision < 0L || authorityEpoch < 0L) {
			throw new IllegalArgumentException("mining identity values must be non-negative");
		}
		return new MiningIdentity(actionId, configRevision, authorityEpoch);
	}

	private record MiningIdentity(
			long actionId,
			long configRevision,
			long authorityEpoch
	) {
	}

	private record BusyLatch(
			MiningIdentity predecessor,
			long rejectedSuccessorActionId,
			boolean released
	) {
		private BusyLatch {
			Objects.requireNonNull(predecessor, "predecessor");
		}

		private BusyLatch release() {
			return released
					? this
					: new BusyLatch(predecessor, rejectedSuccessorActionId, true);
		}
	}

	private record LastMiningPredecessor(
			MiningIdentity identity,
			PrimaryMiningEndReason endReason,
			long retryUntilTick,
			Long claimedByActionId
	) {
		private LastMiningPredecessor {
			Objects.requireNonNull(identity, "identity");
		}

		private static LastMiningPredecessor active(MiningIdentity identity) {
			return new LastMiningPredecessor(identity, null, 0L, null);
		}

		private boolean ended() {
			return endReason != null;
		}

		private LastMiningPredecessor ended(
				PrimaryMiningEndReason reason,
				long retryUntilTick
		) {
			return new LastMiningPredecessor(
					identity, Objects.requireNonNull(reason, "reason"),
					retryUntilTick, null
			);
		}

		private LastMiningPredecessor claim(long successorActionId) {
			return new LastMiningPredecessor(
					identity, endReason, retryUntilTick, successorActionId
			);
		}
	}
}
