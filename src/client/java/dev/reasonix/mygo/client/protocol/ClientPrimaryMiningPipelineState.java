package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.protocol.AimProbeFace;
import dev.reasonix.mygo.protocol.PrimaryMiningEndReason;
import dev.reasonix.mygo.protocol.PrimaryMiningLease;

import java.util.Objects;
import java.util.Optional;

/**
 * Dependency-light lifecycle for at most one speculative mining successor.
 *
 * <p>This class owns identities and ordering only. It deliberately knows
 * nothing about Minecraft objects, inventory stacks, networking, raycasts, or
 * vanilla destroy calls. The controller performs those side effects after a
 * transition has accepted the exact identity.</p>
 */
public final class ClientPrimaryMiningPipelineState {
	private PrimaryMiningLease predecessor;
	private boolean predecessorEnded;
	private boolean readyAfterNextTick;
	private boolean dispatchReady;
	private boolean blockedUntilEnd;
	private boolean retryWhenEndArrives;
	private boolean busyWaiting;
	private boolean failedClosed;
	private boolean pipelineSuppressed;

	private SuccessorPhase successorPhase = SuccessorPhase.NONE;
	private ActionIdentity successorIdentity;
	private MiningTarget successorTarget;
	private boolean speculativeStarted;
	private boolean speculativeCompleted;

	/** Only this completion cause may remove the successful survival delay. */
	public enum CompletionCause {
		SURVIVAL_SUCCESS,
		CREATIVE,
		FAILED,
		UNFINISHED_TARGET_SWITCH
	}

	public enum ArmResult {
		ARMED,
		ALREADY_ARMED,
		IGNORED,
		BLOCKED
	}

	public enum ReserveResult {
		RESERVED,
		NOT_READY,
		OCCUPIED,
		INVALID_IDENTITY
	}

	public enum SendResult {
		SENT,
		IGNORED
	}

	public enum CancelResult {
		QUEUED_REMOVED,
		SENT_RETAINED,
		IGNORED
	}

	public enum EndResult {
		IGNORED_END,
		PREDECESSOR_ENDED,
		PREDECESSOR_FAILED,
		RETRY_AFTER_NEXT_TICK
	}

	public enum ResultDisposition {
		IGNORED,
		BUSY_WAIT,
		CANCELED_CONSUMED,
		TERMINAL_REJECTED,
		FAIL_CLOSED,
		ACCEPTED_WITHOUT_SPECULATION,
		MATCHED_SPECULATION,
		MATCHED_COMPLETED_SPECULATION,
		PREDICTION_MISMATCH
	}

	public enum SuccessorPhase {
		NONE,
		QUEUED,
		SENT_REQUEST,
		CANCELED_SENT
	}

	/** Exact request identity, excluding any transport or view implementation. */
	public record ActionIdentity(
			long sessionSeed,
			long actionId,
			long moveSeq,
			long configRevision,
			long authorityEpoch
	) {
		public ActionIdentity {
			if (actionId < 0L || moveSeq < 0L) {
				throw new IllegalArgumentException(
						"actionId and moveSeq must not be negative"
				);
			}
			if (configRevision <= 0L || authorityEpoch <= 0L) {
				throw new IllegalArgumentException(
						"revision and epoch must be positive"
				);
			}
		}

		public static ActionIdentity from(PrimaryMiningLease lease) {
			Objects.requireNonNull(lease, "lease");
			return new ActionIdentity(
					lease.token().sessionSeed(),
					lease.token().actionId(),
					lease.token().moveSeq(),
					lease.token().configRevision(),
					lease.token().authorityEpoch()
			);
		}
	}

	/** Local predicted block fingerprint; no BlockPos dependency is retained. */
	public record MiningTarget(
			int blockX,
			int blockY,
			int blockZ,
			AimProbeFace face
	) {
		public MiningTarget {
			if (Objects.requireNonNull(face, "face") == AimProbeFace.NONE) {
				throw new IllegalArgumentException("mining target requires a block face");
			}
		}

		public static MiningTarget from(PrimaryMiningLease lease) {
			Objects.requireNonNull(lease, "lease");
			return new MiningTarget(
					lease.blockX(), lease.blockY(), lease.blockZ(), lease.initialFace()
			);
		}

		public boolean matches(PrimaryMiningLease lease) {
			return equals(from(lease));
		}

		public boolean sameBlock(PrimaryMiningLease lease) {
			Objects.requireNonNull(lease, "lease");
			return blockX == lease.blockX()
					&& blockY == lease.blockY()
					&& blockZ == lease.blockZ();
		}
	}

	/** Exact predecessor settlement without depending on a network payload. */
	public record MiningEnd(
			PrimaryMiningLease lease,
			PrimaryMiningEndReason reason,
			int retryDelayTicks
	) {
		public MiningEnd {
			Objects.requireNonNull(lease, "lease");
			Objects.requireNonNull(reason, "reason");
			if (retryDelayTicks < 0) {
				throw new IllegalArgumentException(
						"retryDelayTicks must not be negative"
				);
			}
		}

		public boolean permitsImmediateSuccessor() {
			return reason == PrimaryMiningEndReason.BROKEN && retryDelayTicks == 0;
		}
	}

	/**
	 * Arms exactly one ordinary survival completion. The next request cannot be
	 * reserved until {@link #advanceClientTick()} observes a later tick.
	 */
	public synchronized ArmResult armCompletion(
			PrimaryMiningLease completed,
			CompletionCause cause
	) {
		Objects.requireNonNull(completed, "completed");
		Objects.requireNonNull(cause, "cause");
		if (cause != CompletionCause.SURVIVAL_SUCCESS) {
			return ArmResult.IGNORED;
		}
		if (predecessor != null) {
			return predecessor.equals(completed)
					? ArmResult.ALREADY_ARMED
					: ArmResult.BLOCKED;
		}
		if (successorPhase != SuccessorPhase.NONE || failedClosed) {
			return ArmResult.BLOCKED;
		}

		predecessor = completed;
		predecessorEnded = false;
		readyAfterNextTick = true;
		dispatchReady = false;
		blockedUntilEnd = false;
		retryWhenEndArrives = false;
		busyWaiting = false;
		pipelineSuppressed = false;
		return ArmResult.ARMED;
	}

	/** Advances only local eligibility; it never creates or sends a request. */
	public synchronized void advanceClientTick() {
		if (readyAfterNextTick
				&& !blockedUntilEnd
				&& !busyWaiting
				&& !failedClosed
				&& !pipelineSuppressed
				&& predecessor != null
				&& successorPhase == SuccessorPhase.NONE) {
			readyAfterNextTick = false;
			dispatchReady = true;
		}
	}

	/** Reserves the sole successor slot without performing any side effect. */
	public synchronized ReserveResult reserveSuccessor(
			ActionIdentity identity,
			MiningTarget target
	) {
		Objects.requireNonNull(identity, "identity");
		Objects.requireNonNull(target, "target");
		if (successorPhase != SuccessorPhase.NONE) {
			return ReserveResult.OCCUPIED;
		}
		if (!dispatchReady
				|| predecessor == null
				|| blockedUntilEnd
				|| busyWaiting
				|| failedClosed
				|| pipelineSuppressed) {
			return ReserveResult.NOT_READY;
		}
		if (!mayFollowPredecessor(identity, target)) {
			return ReserveResult.INVALID_IDENTITY;
		}

		dispatchReady = false;
		successorIdentity = identity;
		successorTarget = target;
		successorPhase = SuccessorPhase.QUEUED;
		speculativeStarted = false;
		speculativeCompleted = false;
		return ReserveResult.RESERVED;
	}

	/** Marks the exact queued request as sent and therefore non-forgettable. */
	public synchronized SendResult markSent(ActionIdentity identity) {
		Objects.requireNonNull(identity, "identity");
		if (successorPhase != SuccessorPhase.QUEUED
				|| !identity.equals(successorIdentity)) {
			return SendResult.IGNORED;
		}
		successorPhase = SuccessorPhase.SENT_REQUEST;
		return SendResult.SENT;
	}

	/** Records that raw START followed the already-sent custom request. */
	public synchronized boolean markSpeculativeStarted(ActionIdentity identity) {
		Objects.requireNonNull(identity, "identity");
		if (successorPhase != SuccessorPhase.SENT_REQUEST
				|| !identity.equals(successorIdentity)
				|| successorTarget == null
				|| speculativeStarted) {
			return false;
		}
		speculativeStarted = true;
		return true;
	}

	/**
	 * Records local completion of the speculative block. A second successor is
	 * still forbidden until this request receives both its result and exact END.
	 */
	public synchronized boolean markSpeculativeCompleted(ActionIdentity identity) {
		Objects.requireNonNull(identity, "identity");
		if (successorPhase != SuccessorPhase.SENT_REQUEST
				|| !identity.equals(successorIdentity)
				|| !speculativeStarted
				|| speculativeCompleted) {
			return false;
		}
		speculativeCompleted = true;
		return true;
	}

	/**
	 * Drops an unsent reservation, but retains a sent identity until its terminal
	 * result so a late permit cannot revive canceled mining.
	 */
	public synchronized CancelResult cancelSuccessor(ActionIdentity identity) {
		Objects.requireNonNull(identity, "identity");
		if (!identity.equals(successorIdentity)) {
			return CancelResult.IGNORED;
		}
		pipelineSuppressed = true;
		dispatchReady = false;
		readyAfterNextTick = false;
		if (successorPhase == SuccessorPhase.QUEUED) {
			clearSuccessor();
			return CancelResult.QUEUED_REMOVED;
		}
		if (successorPhase == SuccessorPhase.SENT_REQUEST) {
			successorPhase = SuccessorPhase.CANCELED_SENT;
			return CancelResult.SENT_RETAINED;
		}
		return CancelResult.IGNORED;
	}

	/**
	 * Rolls back only an exact queued request whose transport send never
	 * completed, restoring the already-earned single dispatch opportunity.
	 */
	public synchronized boolean forgetUnsentSuccessor(ActionIdentity identity) {
		Objects.requireNonNull(identity, "identity");
		if (successorPhase != SuccessorPhase.QUEUED
				|| !identity.equals(successorIdentity)) {
			return false;
		}
		clearSuccessor();
		dispatchReady = predecessor != null
				&& !blockedUntilEnd
				&& !busyWaiting
				&& !failedClosed
				&& !pipelineSuppressed;
		return true;
	}

	/** Cancels an armed pipeline before it has obtained a successor action id. */
	public synchronized boolean suppressUnreservedSuccessor(
			PrimaryMiningLease expectedPredecessor
	) {
		Objects.requireNonNull(expectedPredecessor, "expectedPredecessor");
		if (!expectedPredecessor.equals(predecessor)
				|| successorPhase != SuccessorPhase.NONE) {
			return false;
		}
		pipelineSuppressed = true;
		dispatchReady = false;
		readyAfterNextTick = false;
		blockedUntilEnd = true;
		if (predecessorEnded) {
			clearAll();
		}
		return true;
	}

	/** Consumes an exact terminal non-BLOCK result. */
	public synchronized ResultDisposition acceptRejectedResult(ActionIdentity identity) {
		Objects.requireNonNull(identity, "identity");
		if (!isSentIdentity(identity)) {
			return ResultDisposition.IGNORED;
		}
		boolean canceled = successorPhase == SuccessorPhase.CANCELED_SENT;
		clearSuccessor();
		pipelineSuppressed = true;
		dispatchReady = false;
		readyAfterNextTick = false;
		ResultDisposition disposition = canceled
				? ResultDisposition.CANCELED_CONSUMED
				: ResultDisposition.TERMINAL_REJECTED;
		if (predecessorEnded) {
			clearAll();
		}
		return disposition;
	}

	/**
	 * Latches a transient predecessor-busy result. No tick can re-arm it; only
	 * the exact predecessor END may release one later retry opportunity.
	 */
	public synchronized ResultDisposition acceptBusyResult(ActionIdentity identity) {
		Objects.requireNonNull(identity, "identity");
		if (!isSentIdentity(identity)) {
			return ResultDisposition.IGNORED;
		}
		if (successorPhase == SuccessorPhase.CANCELED_SENT) {
			clearSuccessor();
			pipelineSuppressed = true;
			if (predecessorEnded) {
				clearAll();
			}
			return ResultDisposition.CANCELED_CONSUMED;
		}

		clearSuccessor();
		dispatchReady = false;
		readyAfterNextTick = false;
		if (predecessorEnded) {
			failedClosed = true;
			pipelineSuppressed = true;
			blockedUntilEnd = true;
			return ResultDisposition.FAIL_CLOSED;
		}
		busyWaiting = true;
		blockedUntilEnd = true;
		retryWhenEndArrives = true;
		return ResultDisposition.BUSY_WAIT;
	}

	/**
	 * Accepts a BLOCK result only after the exact predecessor ended. A result
	 * arriving first would otherwise install two accepted mining leases.
	 */
	public synchronized ResultDisposition acceptBlockResult(
			ActionIdentity identity,
			PrimaryMiningLease acceptedSuccessor
	) {
		Objects.requireNonNull(identity, "identity");
		Objects.requireNonNull(acceptedSuccessor, "acceptedSuccessor");
		if (!isSentIdentity(identity)
				|| !identity.equals(ActionIdentity.from(acceptedSuccessor))) {
			return ResultDisposition.IGNORED;
		}
		if (successorPhase == SuccessorPhase.CANCELED_SENT) {
			clearSuccessor();
			pipelineSuppressed = true;
			if (predecessorEnded) {
				clearAll();
			}
			return ResultDisposition.CANCELED_CONSUMED;
		}
		if (!predecessorEnded || pipelineSuppressed || failedClosed) {
			clearSuccessor();
			dispatchReady = false;
			readyAfterNextTick = false;
			failedClosed = true;
			pipelineSuppressed = true;
			return ResultDisposition.FAIL_CLOSED;
		}

		boolean started = speculativeStarted;
		boolean completed = speculativeCompleted;
		if (!successorTarget.matches(acceptedSuccessor)) {
			clearAll();
			return ResultDisposition.PREDICTION_MISMATCH;
		}
		if (completed) {
			installCompletedSuccessor(acceptedSuccessor);
			return ResultDisposition.MATCHED_COMPLETED_SPECULATION;
		}

		clearAll();
		return started
				? ResultDisposition.MATCHED_SPECULATION
				: ResultDisposition.ACCEPTED_WITHOUT_SPECULATION;
	}

	/** Applies only the full identity of the currently retained predecessor. */
	public synchronized EndResult acceptEnd(MiningEnd end) {
		Objects.requireNonNull(end, "end");
		if (predecessor == null
				|| predecessorEnded
				|| !predecessor.equals(end.lease())) {
			return EndResult.IGNORED_END;
		}

		predecessorEnded = true;
		if (!end.permitsImmediateSuccessor()) {
			pipelineSuppressed = true;
			dispatchReady = false;
			readyAfterNextTick = false;
			blockedUntilEnd = true;
			retryWhenEndArrives = false;
			busyWaiting = false;
			if (successorPhase == SuccessorPhase.QUEUED) {
				clearSuccessor();
			} else if (successorPhase == SuccessorPhase.SENT_REQUEST) {
				successorPhase = SuccessorPhase.CANCELED_SENT;
			}
			if (successorPhase == SuccessorPhase.NONE) {
				clearAll();
			}
			return EndResult.PREDECESSOR_FAILED;
		}
		if (pipelineSuppressed && successorPhase == SuccessorPhase.NONE) {
			clearAll();
			return EndResult.PREDECESSOR_ENDED;
		}

		if (retryWhenEndArrives && !pipelineSuppressed && !failedClosed) {
			retryWhenEndArrives = false;
			busyWaiting = false;
			blockedUntilEnd = false;
			readyAfterNextTick = true;
			return EndResult.RETRY_AFTER_NEXT_TICK;
		}
		busyWaiting = false;
		return EndResult.PREDECESSOR_ENDED;
	}

	public synchronized Optional<PrimaryMiningLease> predecessor() {
		return Optional.ofNullable(predecessor);
	}

	public synchronized boolean predecessorEnded() {
		return predecessorEnded;
	}

	public synchronized SuccessorPhase successorPhase() {
		return successorPhase;
	}

	public synchronized Optional<ActionIdentity> successorIdentity() {
		return Optional.ofNullable(successorIdentity);
	}

	public synchronized Optional<MiningTarget> successorTarget() {
		return Optional.ofNullable(successorTarget);
	}

	public synchronized boolean speculativeStarted() {
		return speculativeStarted;
	}

	public synchronized boolean speculativeCompleted() {
		return speculativeCompleted;
	}

	public synchronized boolean dispatchReady() {
		return dispatchReady;
	}

	public synchronized boolean busyWaiting() {
		return busyWaiting;
	}

	public synchronized boolean failedClosed() {
		return failedClosed;
	}

	public synchronized void clearForAuthorityBoundary() {
		clearAll();
	}

	public synchronized void resetForSession() {
		clearAll();
	}

	private boolean mayFollowPredecessor(
			ActionIdentity identity,
			MiningTarget target
	) {
		ActionIdentity old = ActionIdentity.from(predecessor);
		return identity.sessionSeed() == old.sessionSeed()
				&& identity.configRevision() == old.configRevision()
				&& identity.authorityEpoch() == old.authorityEpoch()
				&& identity.actionId() > old.actionId()
				&& !target.sameBlock(predecessor);
	}

	private boolean isSentIdentity(ActionIdentity identity) {
		return (successorPhase == SuccessorPhase.SENT_REQUEST
				|| successorPhase == SuccessorPhase.CANCELED_SENT)
				&& identity.equals(successorIdentity);
	}

	private void installCompletedSuccessor(PrimaryMiningLease acceptedSuccessor) {
		predecessor = acceptedSuccessor;
		predecessorEnded = false;
		clearSuccessor();
		readyAfterNextTick = false;
		dispatchReady = false;
		blockedUntilEnd = true;
		retryWhenEndArrives = true;
		busyWaiting = false;
		failedClosed = false;
		pipelineSuppressed = false;
	}

	private void clearSuccessor() {
		successorPhase = SuccessorPhase.NONE;
		successorIdentity = null;
		successorTarget = null;
		speculativeStarted = false;
		speculativeCompleted = false;
	}

	private void clearAll() {
		predecessor = null;
		predecessorEnded = false;
		readyAfterNextTick = false;
		dispatchReady = false;
		blockedUntilEnd = false;
		retryWhenEndArrives = false;
		busyWaiting = false;
		failedClosed = false;
		pipelineSuppressed = false;
		clearSuccessor();
	}
}
