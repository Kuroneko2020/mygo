package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.accuracy.AccuracyProfile;
import dev.reasonix.mygo.accuracy.AccuracyState;
import dev.reasonix.mygo.accuracy.AccuracyStateMachine;
import dev.reasonix.mygo.accuracy.AccuracyStateStep;
import dev.reasonix.mygo.accuracy.CounterStopDetection;
import dev.reasonix.mygo.accuracy.CounterStopDetector;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.AccuracySnapshotBuffer;
import dev.reasonix.mygo.protocol.ActionAdmission;
import dev.reasonix.mygo.protocol.ActionAdmissionStatus;
import dev.reasonix.mygo.protocol.ActionSequenceDecision;
import dev.reasonix.mygo.protocol.ActionSequenceTracker;
import dev.reasonix.mygo.protocol.AimToken;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.ProtocolLimits;
import dev.reasonix.mygo.protocol.RecoveryMode;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.SnapshotLookup;

import java.security.SecureRandom;
import java.util.Objects;
import java.util.Optional;
import java.util.function.LongSupplier;

/**
 * Per-connection server authority for movement snapshots, the rotating aim
 * seed, and the strict action sequence. It never executes Minecraft actions.
 */
public final class ServerAccuracySession {
	private static final double SECONDS_PER_TICK = 1.0 / 20.0;
	private static final SecureRandom AUTHORITY_RANDOM = new SecureRandom();
	private static final long SEED_COLLISION_FALLBACK = 0x9E3779B97F4A7C15L;

	private final ConnectionSession connection;
	private final CounterStopDetector counterStopDetector = new CounterStopDetector();
	private final AccuracySnapshotBuffer snapshots = new AccuracySnapshotBuffer(
			ProtocolLimits.SNAPSHOT_BUFFER_CAPACITY,
			ProtocolLimits.SNAPSHOT_TTL_TICKS
	);
	private final ActionSequenceTracker actionSequence = new ActionSequenceTracker(
			MyGoProtocol.INITIAL_ACTION_ID,
			ProtocolLimits.ACTION_REPLAY_WINDOW
	);
	private final LongSupplier sessionSeedSource;

	private AccuracyState accuracyState = AccuracyState.EMPTY;
	private AuthoritativeMovementSample baseline;
	private AccuracyStateStep canonicalStep;
	private long authorityEpoch;
	private long sessionSeed;
	private long nextMoveSeq;

	public ServerAccuracySession(ConnectionSession connection) {
		this(connection, AUTHORITY_RANDOM::nextLong);
	}

	public ServerAccuracySession(
			ConnectionSession connection,
			LongSupplier sessionSeedSource
	) {
		this.connection = Objects.requireNonNull(connection, "connection");
		this.sessionSeedSource = Objects.requireNonNull(
				sessionSeedSource,
				"sessionSeedSource"
		);
		if (!connection.accepted()) {
			throw new IllegalArgumentException("server accuracy requires an accepted connection");
		}
		authorityEpoch = connection.authorityEpoch();
		sessionSeed = connection.sessionSeed();
	}

	public Optional<AccuracySnapshot> observe(AuthoritativeMovementSample sample) {
		Objects.requireNonNull(sample, "sample");
		if (connection.mode() != RuntimeMode.FULL) {
			return Optional.empty();
		}
		if (requiresBoundary(sample)) {
			resetForBoundary(sample, baseline != null);
			return Optional.empty();
		}

		long elapsedTicks = sample.serverTick() - baseline.serverTick();
		double velocityX = sample.appliedMovementX();
		double velocityY = sample.appliedMovementY();
		double velocityZ = sample.appliedMovementZ();
		double elapsedSeconds = elapsedTicks * SECONDS_PER_TICK;
		AccuracyProfile profile = connection.gameplayConfig().accuracy();
		AccuracyStateStep step = computeStep(
				accuracyState,
				counterStopDetector,
				sample,
				elapsedSeconds,
				profile
		);
		accuracyState = step.state();

		long moveSeq = allocateMoveSeq();
		AccuracySnapshot snapshot = new AccuracySnapshot(
				moveSeq,
				sample.serverTick(),
				connection.configRevision(),
				authorityEpoch,
				sample.carrierEntityId(),
				velocityX,
				velocityY,
				velocityZ,
				sample.processedInputX(),
				sample.processedInputZ(),
				sample.airborne(),
				sample.movingSlowly(),
				sample.supportKind(),
				step.recoveryMode(),
				step.speedCurveScale(),
				step.instantFloorScale(),
				step.state().recoveryScale(),
				step.rawAccuracyRatio(),
				step.accuracyRatio(),
				step.computation()
		);
		snapshots.add(snapshot);
		canonicalStep = step;
		baseline = sample;
		return Optional.of(snapshot);
	}

	/**
	 * Resolves current action accuracy without advancing canonical movement
	 * state. The returned identity is always an already-stored snapshot. A
	 * changed same-tick sample previews from the current canonical state without
	 * advancing recovery time; a baseline+1 sample previews one normal 50 ms
	 * step from current state.
	 */
	public Optional<ResolvedActionAccuracy> resolveActionAccuracy(
			long acknowledgedMoveSeq,
			long currentServerTick,
			long expectedAuthorityEpoch,
			AuthoritativeMovementSample sample
	) {
		Objects.requireNonNull(sample, "sample");
		if (currentServerTick < 0L) {
			throw new IllegalArgumentException("currentServerTick must not be negative");
		}
		if (connection.mode() != RuntimeMode.FULL
				|| baseline == null
				|| sample.serverTick() != currentServerTick
				|| !sameAuthorityIdentity(sample, baseline)) {
			return Optional.empty();
		}

		SnapshotLookup identityLookup = findLatestSnapshotAtOrAfter(
				acknowledgedMoveSeq,
				currentServerTick,
				expectedAuthorityEpoch
		);
		if (identityLookup.status() != SnapshotLookup.Status.FOUND) {
			return Optional.empty();
		}
		AccuracySnapshot identitySnapshot = identityLookup.snapshot().orElseThrow();

		AccuracyStateStep step;
		ResolvedActionAccuracy.Source source;
		if (sample.serverTick() == baseline.serverTick()) {
			if (canonicalStep == null
					|| identitySnapshot.serverTick() != baseline.serverTick()) {
				return Optional.empty();
			}
			if (sameAccuracyInputs(sample, baseline)) {
				step = canonicalStep;
				source = ResolvedActionAccuracy.Source.CURRENT_TICK_CANONICAL;
			} else {
				step = computeStep(
						accuracyState,
						counterStopDetector.copy(),
						sample,
						0.0,
						connection.gameplayConfig().accuracy()
				);
				source = ResolvedActionAccuracy.Source.CURRENT_TICK_REFINEMENT;
			}
		} else if (sample.serverTick() == baseline.serverTick() + 1L) {
			step = computeStep(
					accuracyState,
					counterStopDetector.copy(),
					sample,
					SECONDS_PER_TICK,
					connection.gameplayConfig().accuracy()
			);
			source = ResolvedActionAccuracy.Source.NEXT_TICK_PREVIEW;
		} else {
			return Optional.empty();
		}
		return Optional.of(new ResolvedActionAccuracy(identitySnapshot, step, source));
	}

	public SnapshotLookup findSnapshot(
			long moveSeq,
			long currentServerTick,
			long expectedAuthorityEpoch
	) {
		if (expectedAuthorityEpoch != authorityEpoch) {
			return SnapshotLookup.missing(SnapshotLookup.Status.AUTHORITY_MISMATCH);
		}
		return snapshots.find(moveSeq, currentServerTick, connection.configRevision());
	}

	/**
	 * Resolves an action against the newest authoritative sample currently
	 * available, provided it is not older than the snapshot acknowledged by the
	 * client. The client acknowledgement is a floor, not an authority override.
	 */
	public SnapshotLookup findLatestSnapshotAtOrAfter(
			long acknowledgedMoveSeq,
			long currentServerTick,
			long expectedAuthorityEpoch
	) {
		if (acknowledgedMoveSeq < 0L) {
			throw new IllegalArgumentException("acknowledgedMoveSeq must not be negative");
		}
		if (expectedAuthorityEpoch != authorityEpoch) {
			return SnapshotLookup.missing(SnapshotLookup.Status.AUTHORITY_MISMATCH);
		}
		long latestMoveSeq = snapshots.latestMoveSeq();
		if (latestMoveSeq < acknowledgedMoveSeq) {
			return SnapshotLookup.missing(SnapshotLookup.Status.MISSING);
		}
		return snapshots.find(
				latestMoveSeq,
				currentServerTick,
				connection.configRevision()
		);
	}

	public int snapshotCount() {
		return snapshots.size();
	}

	public long authorityEpoch() {
		return authorityEpoch;
	}

	public long configRevision() {
		return connection.configRevision();
	}

	public long sessionSeed() {
		return sessionSeed;
	}

	public ActionAdmission admitAction(AimToken candidate) {
		if (connection.mode() != RuntimeMode.FULL) {
			throw new IllegalStateException("action protocol is inactive outside FULL mode");
		}
		Objects.requireNonNull(candidate, "candidate");
		if (candidate.sessionSeed() != sessionSeed
				|| candidate.configRevision() != connection.configRevision()
				|| candidate.authorityEpoch() != authorityEpoch) {
			return ActionAdmission.withoutToken(ActionAdmissionStatus.REJECT_AUTHORITY);
		}

		ActionSequenceDecision sequence = actionSequence.observe(candidate.actionId());
		return switch (sequence) {
			case ACCEPT_NEW -> ActionAdmission.accepted(candidate);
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

	public long nextExpectedActionId() {
		return actionSequence.nextExpectedActionId();
	}

	public GameplayConfig gameplayConfig() {
		return connection.gameplayConfig();
	}

	public long nextMoveSeq() {
		return nextMoveSeq;
	}

	boolean counterStopSoundPhysicsReady() {
		return canonicalStep != null && accuracyState.airStateSlope() == 0.0;
	}

	/**
	 * Invalidates every snapshot before an explicit teleport, correction, or
	 * respawn boundary. Repeated hooks are idempotent until a new baseline has
	 * been observed.
	 */
	public boolean invalidateAuthorityBoundary() {
		if (baseline == null) {
			return false;
		}
		resetForBoundary(null, true);
		return true;
	}

	private boolean requiresBoundary(AuthoritativeMovementSample sample) {
		return baseline == null
				|| sample.serverTick() < baseline.serverTick()
				|| sample.serverTick() != baseline.serverTick() + 1L
				|| sample.playerEntityId() != baseline.playerEntityId()
				|| sample.carrierEntityId() != baseline.carrierEntityId()
				|| !sample.levelKey().equals(baseline.levelKey());
	}

	private static boolean sameAuthorityIdentity(
			AuthoritativeMovementSample left,
			AuthoritativeMovementSample right
	) {
		return left.playerEntityId() == right.playerEntityId()
				&& left.carrierEntityId() == right.carrierEntityId()
				&& left.levelKey().equals(right.levelKey());
	}

	private static boolean sameAccuracyInputs(
			AuthoritativeMovementSample left,
			AuthoritativeMovementSample right
	) {
		return left.appliedMovementX() == right.appliedMovementX()
				&& left.appliedMovementY() == right.appliedMovementY()
				&& left.appliedMovementZ() == right.appliedMovementZ()
				&& left.processedInputX() == right.processedInputX()
				&& left.processedInputZ() == right.processedInputZ()
				&& left.counterStopEligible() == right.counterStopEligible()
				&& left.airborne() == right.airborne()
				&& left.movingSlowly() == right.movingSlowly();
	}

	private void resetForBoundary(
			AuthoritativeMovementSample replacementBaseline,
			boolean rotateEpoch
	) {
		if (rotateEpoch) {
			if (authorityEpoch == Long.MAX_VALUE) {
				throw new IllegalStateException("authority epoch exhausted");
			}
			authorityEpoch++;
			sessionSeed = nextDistinctSessionSeed();
			actionSequence.reset();
		}
		snapshots.clear();
		accuracyState = AccuracyState.EMPTY;
		canonicalStep = null;
		nextMoveSeq = 0L;
		counterStopDetector.reset();
		baseline = replacementBaseline;
	}

	private long nextDistinctSessionSeed() {
		for (int attempt = 0; attempt < 16; attempt++) {
			long candidate = sessionSeedSource.getAsLong();
			if (candidate != sessionSeed) {
				return candidate;
			}
		}
		return sessionSeed ^ SEED_COLLISION_FALLBACK;
	}

	private long allocateMoveSeq() {
		if (nextMoveSeq == Long.MAX_VALUE) {
			throw new IllegalStateException("move sequence exhausted");
		}
		return nextMoveSeq++;
	}

	private static AccuracyStateStep computeStep(
			AccuracyState startingState,
			CounterStopDetector detector,
			AuthoritativeMovementSample sample,
			double elapsedSeconds,
			AccuracyProfile profile
	) {
		CounterStopDetection counterStop = detector.update(
				sample.appliedMovementX(),
				sample.appliedMovementZ(),
				sample.processedInputX(),
				sample.processedInputZ(),
				sample.counterStopEligible(),
				profile
		);
		AccuracyStateStep step = AccuracyStateMachine.step(
				startingState,
				sample.appliedMovementX(),
				sample.appliedMovementZ(),
				sample.appliedMovementY(),
				sample.airborne(),
				sample.movingSlowly(),
				counterStop.active()
						? RecoveryMode.COUNTER_STOP
						: RecoveryMode.NATURAL,
				elapsedSeconds,
				profile
		);
		if (step.counterStopSnap() || step.state().recoveryScale() == 0.0) {
			detector.acknowledgePrecisionSnap();
		}
		return step;
	}

}
