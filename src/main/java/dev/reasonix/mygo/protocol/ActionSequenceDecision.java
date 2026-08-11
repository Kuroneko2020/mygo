package dev.reasonix.mygo.protocol;

/** Result of observing one action id at the authoritative sequence boundary. */
public enum ActionSequenceDecision {
	ACCEPT_NEW,
	REPLAY_CACHED,
	REJECT_STALE,
	REJECT_GAP,
	REJECT_EXHAUSTED
}
