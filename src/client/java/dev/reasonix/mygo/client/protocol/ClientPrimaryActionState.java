package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ActionExecutionBranch;
import dev.reasonix.mygo.protocol.ActionSettlementOutcome;
import dev.reasonix.mygo.protocol.PrimaryMiningLease;
import dev.reasonix.mygo.protocol.PrimaryMiningPhase;
import dev.reasonix.mygo.protocol.ProtocolLimits;
import dev.reasonix.mygo.protocol.payload.PrimaryActionAttemptC2S;
import dev.reasonix.mygo.protocol.payload.PrimaryActionResultS2C;
import dev.reasonix.mygo.protocol.payload.PrimaryMiningEndedS2C;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Client-side identity guard for pending primary attempts and one mining lease. */
public final class ClientPrimaryActionState {
	private final Map<Long, PrimaryActionAttemptC2S> pending = new LinkedHashMap<>();
	private PrimaryMiningLease pendingMining;
	private PrimaryMiningLease activeMining;

	public synchronized void remember(PrimaryActionAttemptC2S request) {
		Objects.requireNonNull(request, "request");
		PrimaryActionAttemptC2S existing = pending.putIfAbsent(
				request.actionId(),
				request
		);
		if (existing != null && !existing.equals(request)) {
			throw new IllegalStateException("actionId already belongs to a different request");
		}
		while (pending.size() > ProtocolLimits.ACTION_REPLAY_WINDOW) {
			Long eldest = pending.keySet().iterator().next();
			pending.remove(eldest);
		}
	}

	/**
	 * Accepts only the exact pending request. An accepted BLOCK branch installs
	 * a pending permit. Runtime promotes it only after issuing the matching raw
	 * vanilla START; releasing the key before then can cancel it exactly.
	 */
	public synchronized boolean accept(
			PrimaryActionResultS2C result,
			ClientRuntimeState.Snapshot runtime
	) {
		Objects.requireNonNull(result, "result");
		Objects.requireNonNull(runtime, "runtime");
		if (!routeReady(runtime)
				|| result.configRevision() != runtime.configRevision()
				|| result.authorityEpoch() != runtime.authorityEpoch()) {
			return false;
		}

		PrimaryActionAttemptC2S request = pending.get(result.actionId());
		if (request == null
				|| request.sessionSeed() != runtime.sessionSeed()
				|| !result.matches(request)) {
			return false;
		}

		PrimaryMiningLease candidate = null;
		if (result.outcome() == ActionSettlementOutcome.AIM_ACCEPTED
				&& result.branch() == ActionExecutionBranch.BLOCK) {
			candidate = PrimaryMiningLease.from(request, result);
			if ((pendingMining != null && !pendingMining.equals(candidate))
					|| (activeMining != null && !activeMining.equals(candidate))) {
				return false;
			}
		} else if (result.outcome() == ActionSettlementOutcome.AIM_ACCEPTED
				&& result.branch() == ActionExecutionBranch.ENTITY
				&& !request.phase().allowsEntityAttack()) {
			return false;
		}

		pending.remove(result.actionId());
		if (candidate != null) {
			pendingMining = candidate;
		}
		return true;
	}

	/**
	 * Consumes one exact terminal result without installing its BLOCK permit.
	 * Used only by fail-closed or already-canceled speculative settlements.
	 */
	public synchronized boolean consumeWithoutPermit(
			PrimaryActionResultS2C result,
			ClientRuntimeState.Snapshot runtime
	) {
		Objects.requireNonNull(result, "result");
		Objects.requireNonNull(runtime, "runtime");
		if (!routeReady(runtime)
				|| result.configRevision() != runtime.configRevision()
				|| result.authorityEpoch() != runtime.authorityEpoch()) {
			return false;
		}

		PrimaryActionAttemptC2S request = pending.get(result.actionId());
		if (request == null
				|| request.sessionSeed() != runtime.sessionSeed()
				|| !result.matches(request)) {
			return false;
		}
		pending.remove(result.actionId());
		return true;
	}

	/**
	 * Consumes only the terminal result for an exact request known to have
	 * reached the network before local authority synchronization failed. This
	 * path never installs a BLOCK permit and deliberately does not require a
	 * ready authority snapshot.
	 */
	public synchronized boolean consumeUnsyncedTerminal(
			PrimaryActionResultS2C result,
			PrimaryActionAttemptC2S expectedRequest
	) {
		Objects.requireNonNull(result, "result");
		Objects.requireNonNull(expectedRequest, "expectedRequest");
		PrimaryActionAttemptC2S remembered = pending.get(result.actionId());
		if (!expectedRequest.equals(remembered) || !result.matches(expectedRequest)) {
			return false;
		}
		pending.remove(result.actionId());
		return true;
	}

	/** Promotes exactly the permit for which client vanilla START was issued. */
	public synchronized boolean activatePending(PrimaryMiningLease expected) {
		Objects.requireNonNull(expected, "expected");
		if (!expected.equals(pendingMining) || activeMining != null) {
			return false;
		}
		pendingMining = null;
		activeMining = expected;
		return true;
	}

	/** Applies only an end event for the exact current lease. */
	public synchronized boolean acceptEnd(
			PrimaryMiningEndedS2C ended,
			ClientRuntimeState.Snapshot runtime
	) {
		Objects.requireNonNull(ended, "ended");
		Objects.requireNonNull(runtime, "runtime");
		if (!routeReady(runtime)
				|| ended.sessionSeed() != runtime.sessionSeed()
				|| ended.configRevision() != runtime.configRevision()
				|| ended.authorityEpoch() != runtime.authorityEpoch()
				|| ((pendingMining == null || !pendingMining.matches(ended))
				&& (activeMining == null || !activeMining.matches(ended)))) {
			return false;
		}
		if (pendingMining != null && pendingMining.matches(ended)) {
			pendingMining = null;
		} else {
			activeMining = null;
		}
		return true;
	}

	/** Removes only the exact request whose send did not complete. */
	public synchronized boolean forget(PrimaryActionAttemptC2S request) {
		Objects.requireNonNull(request, "request");
		PrimaryActionAttemptC2S existing = pending.get(request.actionId());
		if (!request.equals(existing)) {
			return false;
		}
		pending.remove(request.actionId());
		return true;
	}

	/** Clears one locally aborted lease without affecting a newer one. */
	public synchronized boolean clearActive(PrimaryMiningLease expected) {
		Objects.requireNonNull(expected, "expected");
		if (!expected.equals(activeMining)) {
			return false;
		}
		activeMining = null;
		return true;
	}

	/** Clears one unstarted permit without touching a newer or active lease. */
	public synchronized boolean clearPending(PrimaryMiningLease expected) {
		Objects.requireNonNull(expected, "expected");
		if (!expected.equals(pendingMining)) {
			return false;
		}
		pendingMining = null;
		return true;
	}

	public synchronized Optional<PrimaryMiningLease> pendingMining() {
		return Optional.ofNullable(pendingMining);
	}

	public synchronized Optional<PrimaryMiningLease> activeMining() {
		return Optional.ofNullable(activeMining);
	}

	public synchronized PrimaryMiningPhase miningPhase() {
		if (activeMining != null) {
			return PrimaryMiningPhase.ACTIVE;
		}
		return pendingMining == null
				? PrimaryMiningPhase.NONE
				: PrimaryMiningPhase.PENDING_START;
	}

	public synchronized int pendingCount() {
		return pending.size();
	}

	public synchronized void clearForAuthorityBoundary() {
		pending.clear();
		pendingMining = null;
		activeMining = null;
	}

	public synchronized void resetForSession() {
		pending.clear();
		pendingMining = null;
		activeMining = null;
	}

	private static boolean routeReady(ClientRuntimeState.Snapshot runtime) {
		return runtime.authorityReady()
				&& runtime.fullCapability(ActionCapability.PRIMARY_ATTACK)
				&& runtime.fullCapability(ActionCapability.MINING)
				&& runtime.fullCapability(ActionCapability.ACTION_AUTHORITY_SYNC);
	}
}
