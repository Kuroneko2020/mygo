package dev.reasonix.mygo.protocol;

/** Authoritative classification before a hidden ray may use an action token. */
public enum ActionAdmissionStatus {
	ACCEPT_NEW,
	REPLAY_CACHED,
	REJECT_AUTHORITY,
	REJECT_STALE,
	REJECT_GAP,
	REJECT_EXHAUSTED
}
