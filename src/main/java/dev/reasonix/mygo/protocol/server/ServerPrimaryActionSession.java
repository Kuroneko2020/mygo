package dev.reasonix.mygo.protocol.server;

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

/**
 * Bounded primary-result replay cache plus the single pending/active mining
 * lease for one connection. Global action sequence authority remains in
 * {@link ServerAccuracySession}.
 */
public final class ServerPrimaryActionSession {
	private final Map<ActionKey, CachedAction> cachedResults = new LinkedHashMap<>();
	private PrimaryMiningLease pendingMining;
	private PrimaryMiningLease activeMining;

	/** Returns a cached result only for the exact original request. */
	public Optional<PrimaryActionResultS2C> cached(PrimaryActionAttemptC2S request) {
		Objects.requireNonNull(request, "request");
		CachedAction cached = cachedResults.get(ActionKey.from(request));
		if (cached == null || !cached.request().equals(request)) {
			return Optional.empty();
		}
		return Optional.of(cached.result());
	}

	/** Caches an entity/rejection/technical settlement with no long lease. */
	public void cacheTerminal(
			PrimaryActionAttemptC2S request,
			PrimaryActionResultS2C result
	) {
		validatePair(request, result);
		if (result.outcome() == ActionSettlementOutcome.AIM_ACCEPTED
				&& result.branch() == ActionExecutionBranch.BLOCK) {
			throw new IllegalArgumentException("accepted block result requires a pending lease");
		}
		cachePair(request, result);
	}

	/** Installs one accepted block permit before its matching vanilla START. */
	public PrimaryMiningLease rememberPending(
			PrimaryActionAttemptC2S request,
			PrimaryActionResultS2C result
	) {
		validatePair(request, result);
		PrimaryMiningLease lease = PrimaryMiningLease.from(request, result);
		CachedAction cached = cachedResults.get(ActionKey.from(request));
		if (cached != null) {
			if (!cached.equals(new CachedAction(request, result))) {
				throw new IllegalStateException(
						"an action identity already has a different request or result"
				);
			}
			if (lease.equals(pendingMining)) {
				return lease;
			}
			throw new IllegalStateException("a settled mining lease cannot be reopened");
		}
		if (activeMining != null) {
			throw new IllegalStateException("another primary mining lease is active");
		}
		if (pendingMining != null && !pendingMining.equals(lease)) {
			throw new IllegalStateException("another primary mining lease is pending");
		}
		cachePair(request, result);
		pendingMining = lease;
		return lease;
	}

	/** Promotes exactly the permit whose vanilla START passed server validation. */
	public boolean activate(PrimaryMiningLease expected) {
		Objects.requireNonNull(expected, "expected");
		if (!expected.equals(pendingMining)) {
			return false;
		}
		if (activeMining != null) {
			return false;
		}
		pendingMining = null;
		activeMining = expected;
		return true;
	}

	/** Ends an exact pending or active lease; stale events are harmless. */
	public boolean end(PrimaryMiningEndedS2C ended) {
		Objects.requireNonNull(ended, "ended");
		if (pendingMining != null && pendingMining.matches(ended)) {
			pendingMining = null;
			return true;
		}
		if (activeMining != null && activeMining.matches(ended)) {
			activeMining = null;
			return true;
		}
		return false;
	}

	public Optional<PrimaryMiningLease> pendingMining() {
		return Optional.ofNullable(pendingMining);
	}

	public Optional<PrimaryMiningLease> activeMining() {
		return Optional.ofNullable(activeMining);
	}

	public PrimaryMiningPhase miningPhase() {
		if (activeMining != null) {
			return PrimaryMiningPhase.ACTIVE;
		}
		return pendingMining != null
				? PrimaryMiningPhase.PENDING_START
				: PrimaryMiningPhase.NONE;
	}

	public int cachedResultCount() {
		return cachedResults.size();
	}

	public void clear() {
		cachedResults.clear();
		pendingMining = null;
		activeMining = null;
	}

	private void cachePair(
			PrimaryActionAttemptC2S request,
			PrimaryActionResultS2C result
	) {
		ActionKey key = ActionKey.from(request);
		CachedAction candidate = new CachedAction(request, result);
		CachedAction existing = cachedResults.putIfAbsent(key, candidate);
		if (existing != null && !existing.equals(candidate)) {
			throw new IllegalStateException("an action identity already has a different request or result");
		}
		while (cachedResults.size() > ProtocolLimits.ACTION_REPLAY_WINDOW) {
			ActionKey eldest = cachedResults.keySet().iterator().next();
			cachedResults.remove(eldest);
		}
	}

	private static void validatePair(
			PrimaryActionAttemptC2S request,
			PrimaryActionResultS2C result
	) {
		Objects.requireNonNull(request, "request");
		Objects.requireNonNull(result, "result");
		if (!result.matches(request)) {
			throw new IllegalArgumentException("result does not match request identity");
		}
		if (result.outcome() == ActionSettlementOutcome.AIM_ACCEPTED
				&& result.branch() == ActionExecutionBranch.ENTITY
				&& !request.phase().allowsEntityAttack()) {
			throw new IllegalArgumentException(
					"held mining attempts cannot settle as entity attacks"
			);
		}
	}

	private record CachedAction(
			PrimaryActionAttemptC2S request,
			PrimaryActionResultS2C result
	) {
		private CachedAction {
			Objects.requireNonNull(request, "request");
			Objects.requireNonNull(result, "result");
		}
	}

	private record ActionKey(long configRevision, long authorityEpoch, long actionId) {
		private static ActionKey from(PrimaryActionAttemptC2S request) {
			return new ActionKey(
					request.configRevision(),
					request.authorityEpoch(),
					request.actionId()
			);
		}
	}
}
