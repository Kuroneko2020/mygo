package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ProtocolLimits;
import dev.reasonix.mygo.protocol.payload.ReleaseUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.ReleaseUseResultS2C;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Client-side exact identity guard for pending release-use transactions. */
public final class ClientReleaseUseState {
	private final Map<Long, ReleaseUseAttemptC2S> pending = new LinkedHashMap<>();

	public synchronized void remember(ReleaseUseAttemptC2S request) {
		Objects.requireNonNull(request, "request");
		ReleaseUseAttemptC2S existing = pending.putIfAbsent(request.actionId(), request);
		if (existing != null && !existing.equals(request)) {
			throw new IllegalStateException("actionId already belongs to a different request");
		}
		while (pending.size() > ProtocolLimits.ACTION_REPLAY_WINDOW) {
			Long eldest = pending.keySet().iterator().next();
			pending.remove(eldest);
		}
	}

	public synchronized boolean accept(
			ReleaseUseResultS2C result,
			ClientRuntimeState.Snapshot runtime
	) {
		Objects.requireNonNull(result, "result");
		Objects.requireNonNull(runtime, "runtime");
		if (!runtime.authorityReady()
				|| !runtime.fullCapability(ActionCapability.RELEASE_USE)
				|| !runtime.fullCapability(ActionCapability.ACTION_AUTHORITY_SYNC)
				|| result.configRevision() != runtime.configRevision()
				|| result.authorityEpoch() != runtime.authorityEpoch()) {
			return false;
		}

		ReleaseUseAttemptC2S request = pending.get(result.actionId());
		if (request == null
				|| request.sessionSeed() != runtime.sessionSeed()
				|| !result.matches(request)) {
			return false;
		}
		pending.remove(result.actionId());
		return true;
	}

	public synchronized boolean forget(ReleaseUseAttemptC2S request) {
		Objects.requireNonNull(request, "request");
		ReleaseUseAttemptC2S existing = pending.get(request.actionId());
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
