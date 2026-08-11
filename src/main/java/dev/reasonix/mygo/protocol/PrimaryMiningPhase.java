package dev.reasonix.mygo.protocol;

/** Local lifecycle phase for the one primary-mining lease on a connection. */
public enum PrimaryMiningPhase {
	NONE,
	PENDING_START,
	ACTIVE
}
