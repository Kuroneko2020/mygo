package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.protocol.AccuracySnapshot;

import java.util.Optional;

/** Latest validated server snapshot exposed to the F3 diagnostic overlay. */
public final class ClientServerAccuracyState {
	private AccuracySnapshot latest;
	private long authorityEpoch;

	/** Returns true when this snapshot advances the server authority epoch. */
	public synchronized boolean accept(
			AccuracySnapshot candidate,
			ClientRuntimeState.Snapshot runtime
	) {
		if (candidate.configRevision() != runtime.configRevision()) {
			return false;
		}
		long authorityFloor = Math.max(authorityEpoch, runtime.authorityEpoch());
		if (candidate.authorityEpoch() < authorityFloor) {
			return false;
		}
		if (latest != null) {
			if (candidate.authorityEpoch() < latest.authorityEpoch()) {
				return false;
			}
			if (candidate.authorityEpoch() == latest.authorityEpoch()
					&& candidate.moveSeq() <= latest.moveSeq()) {
				return false;
			}
		}
		boolean advanced = candidate.authorityEpoch() > authorityFloor;
		authorityEpoch = Math.max(authorityFloor, candidate.authorityEpoch());
		latest = candidate;
		return advanced;
	}

	/** Clears the previous snapshot before samples from a new authority epoch arrive. */
	public synchronized boolean beginAuthorityBoundary(
			long configRevision,
			long candidateAuthorityEpoch,
			ClientRuntimeState.Snapshot runtime
	) {
		if (configRevision != runtime.configRevision()
				|| candidateAuthorityEpoch <= 0L) {
			return false;
		}
		long authorityFloor = Math.max(authorityEpoch, runtime.authorityEpoch());
		boolean completesSnapshotFallback = !runtime.authorityReady()
				&& candidateAuthorityEpoch == runtime.authorityEpoch()
				&& candidateAuthorityEpoch == authorityFloor;
		if (candidateAuthorityEpoch < authorityFloor
				|| (candidateAuthorityEpoch == authorityFloor
				&& !completesSnapshotFallback)) {
			return false;
		}
		authorityEpoch = candidateAuthorityEpoch;
		latest = null;
		return true;
	}

	public synchronized Optional<AccuracySnapshot> latest() {
		return Optional.ofNullable(latest);
	}

	public synchronized void clear() {
		latest = null;
		authorityEpoch = 0L;
	}
}
