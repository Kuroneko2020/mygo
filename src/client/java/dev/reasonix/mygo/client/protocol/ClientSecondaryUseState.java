package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ProtocolLimits;
import dev.reasonix.mygo.protocol.payload.SecondaryUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.SecondaryUseResultS2C;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Client-side identity guard for authoritative secondary-use settlements. */
public final class ClientSecondaryUseState {
	private final Map<Long, SecondaryUseAttemptC2S> pending = new LinkedHashMap<>();

	public synchronized void remember(SecondaryUseAttemptC2S request) {
		Objects.requireNonNull(request, "request");
		SecondaryUseAttemptC2S existing = pending.putIfAbsent(request.actionId(), request);
		if (existing != null && !existing.equals(request)) {
			throw new IllegalStateException("actionId already belongs to a different request");
		}
		while (pending.size() > ProtocolLimits.ACTION_REPLAY_WINDOW) {
			Long eldest = pending.keySet().iterator().next();
			pending.remove(eldest);
		}
	}

	/** Rejects mismatches without consuming the legitimate pending request. */
	public synchronized boolean accept(
			SecondaryUseResultS2C result,
			ClientRuntimeState.Snapshot runtime
	) {
		Objects.requireNonNull(result, "result");
		Objects.requireNonNull(runtime, "runtime");
		if (!runtime.authorityReady()
				|| !runtime.fullCapability(ActionCapability.SECONDARY_USE)
				|| !runtime.fullCapability(ActionCapability.ACTION_AUTHORITY_SYNC)
				|| result.configRevision() != runtime.configRevision()
				|| result.authorityEpoch() != runtime.authorityEpoch()) {
			return false;
		}

		SecondaryUseAttemptC2S request = pending.get(result.actionId());
		if (request == null
				|| result.moveSeq() != request.moveSeq()
				|| result.configRevision() != request.configRevision()
				|| result.authorityEpoch() != request.authorityEpoch()) {
			return false;
		}
		pending.remove(result.actionId());
		return true;
	}

	/** Removes only the exact request whose send did not complete. */
	public synchronized boolean forget(SecondaryUseAttemptC2S request) {
		Objects.requireNonNull(request, "request");
		SecondaryUseAttemptC2S existing = pending.get(request.actionId());
		if (!request.equals(existing)) {
			return false;
		}
		pending.remove(request.actionId());
		return true;
	}

	public synchronized void clearForAuthorityBoundary() {
		pending.clear();
	}

	public synchronized void resetForSession() {
		pending.clear();
	}

	public synchronized int pendingCount() {
		return pending.size();
	}
}
