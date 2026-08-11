package dev.reasonix.mygo.protocol;

import java.util.Objects;
import java.util.Optional;

/**
 * Pure bounded state for one negotiated authority epoch. Minecraft lifecycle
 * hooks call {@link #resetForBoundary(long, long, RuntimeMode)} on reconnect,
 * respawn, dimension change, or reconfiguration.
 */
public final class ProtocolSessionState {
	private final ActionSequenceTracker actionSequence = new ActionSequenceTracker(
			0L,
			ProtocolLimits.ACTION_REPLAY_WINDOW
	);
	private final AccuracySnapshotBuffer snapshots = new AccuracySnapshotBuffer(
			ProtocolLimits.SNAPSHOT_BUFFER_CAPACITY,
			ProtocolLimits.SNAPSHOT_TTL_TICKS
	);

	private long sessionSeed;
	private long configRevision;
	private RuntimeMode mode;
	private AimToken activeLongAction;
	private AimToken lastAdmittedToken;
	private long generation;

	public ProtocolSessionState(
			long sessionSeed,
			long configRevision,
			RuntimeMode mode
	) {
		requirePositive(configRevision, "configRevision");
		this.sessionSeed = sessionSeed;
		this.configRevision = configRevision;
		this.mode = Objects.requireNonNull(mode, "mode");
		this.generation = 1L;
	}

	public synchronized void resetForBoundary(
			long replacementSeed,
			long replacementRevision,
			RuntimeMode replacementMode
	) {
		requirePositive(replacementRevision, "replacementRevision");
		Objects.requireNonNull(replacementMode, "replacementMode");
		if (replacementSeed == sessionSeed) {
			throw new IllegalArgumentException(
					"replacementSeed must rotate when the action sequence resets"
			);
		}
		if (generation == Long.MAX_VALUE) {
			throw new IllegalStateException("protocol session generation exhausted");
		}
		sessionSeed = replacementSeed;
		configRevision = replacementRevision;
		mode = replacementMode;
		generation++;
		clearBoundState();
	}

	/** Clears bound state only when revision or authoritative mode changed. */
	public synchronized boolean updateAuthority(
			long replacementSeed,
			long replacementRevision,
			RuntimeMode replacementMode
	) {
		requirePositive(replacementRevision, "replacementRevision");
		Objects.requireNonNull(replacementMode, "replacementMode");
		if (replacementRevision == configRevision && replacementMode == mode) {
			if (replacementSeed != sessionSeed) {
				throw new IllegalArgumentException(
						"session seed cannot rotate without an authority boundary"
				);
			}
			return false;
		}
		resetForBoundary(replacementSeed, replacementRevision, replacementMode);
		return true;
	}

	public synchronized void addSnapshot(AccuracySnapshot snapshot) {
		requireFull();
		Objects.requireNonNull(snapshot, "snapshot");
		if (snapshot.configRevision() != configRevision) {
			throw new IllegalArgumentException("snapshot config revision is stale");
		}
		if (snapshot.authorityEpoch() != generation) {
			throw new IllegalArgumentException("snapshot authority epoch is stale");
		}
		snapshots.add(snapshot);
	}

	public synchronized SnapshotLookup findSnapshot(long moveSeq, long currentServerTick) {
		requireFull();
		return snapshots.find(moveSeq, currentServerTick, configRevision);
	}

	public synchronized ActionAdmission admitAction(AimToken candidate) {
		requireFull();
		Objects.requireNonNull(candidate, "candidate");
		if (candidate.sessionSeed() != sessionSeed
				|| candidate.configRevision() != configRevision
				|| candidate.authorityEpoch() != generation) {
			return ActionAdmission.withoutToken(
					ActionAdmissionStatus.REJECT_AUTHORITY
			);
		}

		ActionSequenceDecision sequence = actionSequence.observe(candidate.actionId());
		return switch (sequence) {
			case ACCEPT_NEW -> {
				lastAdmittedToken = candidate;
				yield ActionAdmission.accepted(candidate);
			}
			case REPLAY_CACHED -> ActionAdmission.withoutToken(
					ActionAdmissionStatus.REPLAY_CACHED
			);
			case REJECT_STALE -> ActionAdmission.withoutToken(
					ActionAdmissionStatus.REJECT_STALE
			);
			case REJECT_GAP -> ActionAdmission.withoutToken(
					ActionAdmissionStatus.REJECT_GAP
			);
			case REJECT_EXHAUSTED -> ActionAdmission.withoutToken(
					ActionAdmissionStatus.REJECT_EXHAUSTED
			);
		};
	}

	public synchronized void lockLongAction(AimToken token) {
		requireFull();
		Objects.requireNonNull(token, "token");
		if (token.sessionSeed() != sessionSeed
				|| token.configRevision() != configRevision) {
			throw new IllegalArgumentException("long action token is stale");
		}
		if (token.authorityEpoch() != generation) {
			throw new IllegalArgumentException("long action token belongs to an old boundary");
		}
		if (!token.equals(lastAdmittedToken)) {
			throw new IllegalArgumentException(
					"long action token was not the latest accepted admission"
			);
		}
		if (activeLongAction != null) {
			lastAdmittedToken = null;
			throw new IllegalStateException("another long action is already active");
		}
		activeLongAction = token;
		lastAdmittedToken = null;
	}

	public synchronized boolean clearLongAction(AimToken expectedToken) {
		Objects.requireNonNull(expectedToken, "expectedToken");
		if (!expectedToken.equals(activeLongAction)) {
			return false;
		}
		activeLongAction = null;
		return true;
	}

	public synchronized Optional<AimToken> activeLongAction() {
		return Optional.ofNullable(activeLongAction);
	}

	public synchronized long sessionSeed() {
		return sessionSeed;
	}

	public synchronized long configRevision() {
		return configRevision;
	}

	public synchronized RuntimeMode mode() {
		return mode;
	}

	public synchronized long generation() {
		return generation;
	}

	public synchronized int snapshotCount() {
		return snapshots.size();
	}

	public synchronized long nextExpectedActionId() {
		return actionSequence.nextExpectedActionId();
	}

	private void clearBoundState() {
		snapshots.clear();
		actionSequence.reset();
		activeLongAction = null;
		lastAdmittedToken = null;
	}

	private void requireFull() {
		if (mode != RuntimeMode.FULL) {
			throw new IllegalStateException("action protocol is inactive outside FULL mode");
		}
	}

	private static void requirePositive(long value, String name) {
		if (value <= 0L) {
			throw new IllegalArgumentException(name + " must be positive");
		}
	}
}
