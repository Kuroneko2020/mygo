package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.protocol.ActionSequenceDecision;
import dev.reasonix.mygo.protocol.ActionSequenceTracker;
import dev.reasonix.mygo.protocol.ProtocolLimits;
import dev.reasonix.mygo.protocol.payload.AimProbeResultS2C;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Connection-scoped sequence and replay cache for read-only aim probes.
 * Probe ids remain monotonic across accuracy-epoch boundaries and reset only
 * with a new connection/session seed.
 */
public final class ServerAimProbeSession {
	private ActionSequenceTracker sequence = newSequence(0L);
	private final Map<Long, AimProbeResultS2C> cachedResults = new LinkedHashMap<>();

	public ActionSequenceDecision observe(long probeId) {
		return sequence.observe(probeId);
	}

	public Optional<AimProbeResultS2C> cached(long probeId) {
		return Optional.ofNullable(cachedResults.get(probeId));
	}

	/**
	 * Recovers only this non-authorizing diagnostic after a forward gap. Real
	 * action sequences must never use this rebase rule.
	 */
	public void resynchronizeAt(long probeId) {
		sequence = newSequence(probeId);
		cachedResults.clear();
	}

	public void cache(AimProbeResultS2C result) {
		if (result.probeId() > sequence.nextExpectedActionId()
				|| (result.probeId() == sequence.nextExpectedActionId()
				&& !sequence.exhausted())) {
			throw new IllegalArgumentException(
					"only an already accepted probe id may be cached"
			);
		}
		cachedResults.put(result.probeId(), result);
		while (cachedResults.size() > ProtocolLimits.ACTION_REPLAY_WINDOW) {
			Long eldest = cachedResults.keySet().iterator().next();
			cachedResults.remove(eldest);
		}
	}

	public long nextExpectedProbeId() {
		return sequence.nextExpectedActionId();
	}

	public int cachedResultCount() {
		return cachedResults.size();
	}

	private static ActionSequenceTracker newSequence(long initialProbeId) {
		return new ActionSequenceTracker(
				initialProbeId,
				ProtocolLimits.ACTION_REPLAY_WINDOW
		);
	}
}
