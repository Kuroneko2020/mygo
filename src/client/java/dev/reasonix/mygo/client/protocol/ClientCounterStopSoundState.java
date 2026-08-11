package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.payload.CounterStopSuccessS2C;

import java.util.Objects;

/** Dedupe guard for counter-stop success events in the current ready authority. */
public final class ClientCounterStopSoundState {
	private long lastSuccessSequence = -1L;

	public synchronized boolean accept(
			CounterStopSuccessS2C candidate,
			ClientRuntimeState.Snapshot runtime
	) {
		Objects.requireNonNull(candidate, "candidate");
		Objects.requireNonNull(runtime, "runtime");
		if (!runtime.authorityReady()
				|| !runtime.fullCapability(ActionCapability.COUNTER_STOP_SOUND)
				|| candidate.configRevision() != runtime.configRevision()
				|| candidate.authorityEpoch() != runtime.authorityEpoch()
				|| candidate.successSequence() <= lastSuccessSequence) {
			return false;
		}
		lastSuccessSequence = candidate.successSequence();
		return true;
	}

	public synchronized void clearForAuthorityBoundary() {
		lastSuccessSequence = -1L;
	}

	public synchronized void resetForSession() {
		lastSuccessSequence = -1L;
	}
}
