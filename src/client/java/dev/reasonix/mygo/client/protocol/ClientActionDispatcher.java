package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.protocol.ProtocolLimits;

import java.util.ArrayDeque;
import java.util.Objects;

/**
 * One bounded FIFO for every client action that must cross the vanilla
 * movement/input fence before it receives a global action id.
 *
 * <p>A flush processes only the actions that were queued when that flush
 * began. An action enqueued by a dispatch callback waits for the next client
 * tick, so re-entrant producers cannot starve the render thread.</p>
 */
public final class ClientActionDispatcher {
	private final ArrayDeque<PendingAction> pending = new ArrayDeque<>();

	/**
	 * Queues one physical action without allocating its protocol identity yet.
	 *
	 * @return false when the shared bounded queue is already full
	 */
	public synchronized boolean enqueue(PendingAction action) {
		Objects.requireNonNull(action, "action");
		if (pending.size() >= ProtocolLimits.ACTION_REPLAY_WINDOW) {
			return false;
		}
		pending.addLast(action);
		return true;
	}

	/** Dispatches the flush-start batch in exact physical enqueue order. */
	public synchronized void flush() {
		int batchSize = pending.size();
		for (int index = 0; index < batchSize; index++) {
			PendingAction action = pending.pollFirst();
			if (action == null) {
				return;
			}
			action.dispatch();
		}
	}

	/** Drops actions that still belong to the previous authority tuple. */
	public synchronized void clearForAuthorityBoundary() {
		pending.clear();
	}

	/** Drops every connection-owned action at join, disconnect, or fallback. */
	public synchronized void resetForSession() {
		pending.clear();
	}

	public synchronized int pendingCount() {
		return pending.size();
	}

	@FunctionalInterface
	public interface PendingAction {
		/**
		 * Dispatches exactly one action. Implementations own their fail-closed
		 * error handling; if an exception escapes, unstarted FIFO entries remain
		 * queued for the next flush.
		 */
		void dispatch();
	}
}
