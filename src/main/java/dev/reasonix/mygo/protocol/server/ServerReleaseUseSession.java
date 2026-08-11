package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.protocol.ProtocolLimits;
import dev.reasonix.mygo.protocol.payload.ReleaseUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.ReleaseUseResultS2C;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Bounded exact-request replay cache for one server connection. */
public final class ServerReleaseUseSession {
	private final Map<ActionKey, CachedRelease> cachedResults = new LinkedHashMap<>();

	public Optional<ReleaseUseResultS2C> cached(ReleaseUseAttemptC2S request) {
		Objects.requireNonNull(request, "request");
		CachedRelease cached = cachedResults.get(ActionKey.from(request));
		if (cached == null || !cached.request().equals(request)) {
			return Optional.empty();
		}
		return Optional.of(cached.result());
	}

	public void cache(ReleaseUseAttemptC2S request, ReleaseUseResultS2C result) {
		Objects.requireNonNull(request, "request");
		Objects.requireNonNull(result, "result");
		if (!result.matches(request)) {
			throw new IllegalArgumentException("result does not match request identity");
		}
		ActionKey key = ActionKey.from(request);
		CachedRelease candidate = new CachedRelease(request, result);
		CachedRelease existing = cachedResults.putIfAbsent(key, candidate);
		if (existing != null && !existing.equals(candidate)) {
			throw new IllegalStateException(
					"an action identity already has a different request or result"
			);
		}
		while (cachedResults.size() > ProtocolLimits.ACTION_REPLAY_WINDOW) {
			ActionKey eldest = cachedResults.keySet().iterator().next();
			cachedResults.remove(eldest);
		}
	}

	public void clear() {
		cachedResults.clear();
	}

	public int cachedResultCount() {
		return cachedResults.size();
	}

	private record CachedRelease(
			ReleaseUseAttemptC2S request,
			ReleaseUseResultS2C result
	) {
		private CachedRelease {
			Objects.requireNonNull(request, "request");
			Objects.requireNonNull(result, "result");
		}
	}

	private record ActionKey(long configRevision, long authorityEpoch, long actionId) {
		private static ActionKey from(ReleaseUseAttemptC2S request) {
			return new ActionKey(
					request.configRevision(), request.authorityEpoch(), request.actionId()
			);
		}
	}
}
