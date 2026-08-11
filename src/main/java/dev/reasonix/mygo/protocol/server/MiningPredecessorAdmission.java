package dev.reasonix.mygo.protocol.server;

/** Result of checking and, when valid, claiming one mining predecessor. */
public enum MiningPredecessorAdmission {
	CLAIMED,
	CLAIM_REPLAY,
	REJECTED_BUSY,
	REJECTED_RETRY,
	REJECTED_MISMATCH
}
