package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.protocol.ProtocolLimits;
import dev.reasonix.mygo.protocol.payload.SecondaryUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.SecondaryUseResultS2C;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** Bounded terminal-result cache; sequence authority remains in ServerAccuracySession. */
public final class ServerSecondaryUseSession {
	private final Map<ActionKey, SecondaryUseResultS2C> cachedResults = new LinkedHashMap<>();

	public Optional<SecondaryUseResultS2C> cached(SecondaryUseAttemptC2S request) {
		return Optional.ofNullable(cachedResults.get(new ActionKey(
				request.configRevision(), request.authorityEpoch(), request.actionId()
		)));
	}

	public void cache(SecondaryUseResultS2C result) {
		ActionKey key = new ActionKey(
				result.configRevision(), result.authorityEpoch(), result.actionId()
		);
		SecondaryUseResultS2C existing = cachedResults.putIfAbsent(key, result);
		if (existing != null && !existing.equals(result)) {
			throw new IllegalStateException("an action identity already has a different terminal result");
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

	private record ActionKey(long configRevision, long authorityEpoch, long actionId) {
	}
}
