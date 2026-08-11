package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.config.ClientAppearanceConfig;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.AimToken;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.ProtocolCapabilities;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.RuntimeModeResolver;

import java.util.Objects;
import java.util.Optional;

/** Render-thread snapshot of the current connection's negotiated MyGO mode. */
public final class ClientRuntimeState {
	private ConnectionSession activeSession;
	private boolean authorityReady;
	private long nextActionId = MyGoProtocol.INITIAL_ACTION_ID;
	private AimToken reservedAction;
	private volatile View view;

	public ClientRuntimeState(ClientAppearanceConfig appearance) {
		view = fallbackView(Objects.requireNonNull(appearance, "appearance"));
	}

	public ClientAppearanceConfig appearance() {
		return view.appearance();
	}

	public Snapshot snapshot() {
		return view.snapshot();
	}

	/** One atomic render-facing read of appearance and negotiated mode. */
	public View view() {
		return view;
	}

	public synchronized void activate(ConnectionSession session) {
		Objects.requireNonNull(session, "session");
		if (!session.accepted()) {
			throw new IllegalArgumentException("cannot activate a pending connection session");
		}
		activeSession = session;
		authorityReady = true;
		nextActionId = MyGoProtocol.INITIAL_ACTION_ID;
		reservedAction = null;
		view = negotiatedView(view.appearance(), session, true);
	}

	/** Applies client-owned presentation immediately without mutating gameplay. */
	public synchronized void applyAppearance(ClientAppearanceConfig appearance) {
		Objects.requireNonNull(appearance, "appearance");
		view = activeSession == null
				? fallbackView(appearance)
				: negotiatedView(appearance, activeSession, authorityReady);
	}

	public synchronized void resetToFallback() {
		activeSession = null;
		authorityReady = false;
		nextActionId = MyGoProtocol.INITIAL_ACTION_ID;
		reservedAction = null;
		view = fallbackView(view.appearance());
	}

	/**
	 * Records a newer accuracy epoch whose replacement seed has not arrived yet.
	 * Hidden-ray prediction and real action allocation remain disabled until the
	 * matching explicit authority payload is applied.
	 */
	public synchronized boolean markActionAuthorityUnsynced(
			long configRevision,
			long candidateAuthorityEpoch
	) {
		if (activeSession == null
				|| configRevision != activeSession.configRevision()
				|| candidateAuthorityEpoch <= activeSession.authorityEpoch()) {
			return false;
		}
		activeSession = withAuthority(
				activeSession,
				activeSession.sessionSeed(),
				candidateAuthorityEpoch
		);
		authorityReady = false;
		nextActionId = MyGoProtocol.INITIAL_ACTION_ID;
		reservedAction = null;
		view = negotiatedView(view.appearance(), activeSession, false);
		return true;
	}

	/**
	 * Fails closed after an action reached the network but its local sequence
	 * commit could not be proven. Only the exact ready authority may be
	 * invalidated; recovery requires a later explicit authority boundary.
	 */
	public synchronized boolean invalidateCurrentActionAuthority(
			long configRevision,
			long authorityEpoch
	) {
		if (activeSession == null
				|| !authorityReady
				|| configRevision != activeSession.configRevision()
				|| authorityEpoch != activeSession.authorityEpoch()) {
			return false;
		}
		authorityReady = false;
		nextActionId = MyGoProtocol.INITIAL_ACTION_ID;
		reservedAction = null;
		view = negotiatedView(view.appearance(), activeSession, false);
		return true;
	}

	/** Atomically installs the seed and reset sequence for one authority epoch. */
	public synchronized boolean applyActionAuthority(
			long configRevision,
			long candidateAuthorityEpoch,
			long candidateSessionSeed,
			long initialActionId
	) {
		if (initialActionId != MyGoProtocol.INITIAL_ACTION_ID) {
			throw new IllegalArgumentException("initialActionId must be zero");
		}
		if (activeSession == null
				|| configRevision != activeSession.configRevision()
				|| candidateAuthorityEpoch < activeSession.authorityEpoch()) {
			return false;
		}
		if (candidateAuthorityEpoch == activeSession.authorityEpoch()) {
			if (authorityReady || candidateSessionSeed == activeSession.sessionSeed()) {
				return false;
			}
		} else if (candidateSessionSeed == activeSession.sessionSeed()) {
			return false;
		}

		activeSession = withAuthority(
				activeSession,
				candidateSessionSeed,
				candidateAuthorityEpoch
		);
		authorityReady = true;
		nextActionId = initialActionId;
		reservedAction = null;
		view = negotiatedView(view.appearance(), activeSession, true);
		return true;
	}

	/** Allocates one coherent action identity or fails closed while unsynchronized. */
	public synchronized Optional<AimToken> allocateAction(
			ActionKind actionKind,
			long moveSeq
	) {
		Optional<AimToken> reserved = reserveAction(actionKind, moveSeq);
		reserved.ifPresent(this::commitReservedAction);
		return reserved;
	}

	/** Reserves an identity without consuming it until the packet send succeeds. */
	public synchronized Optional<AimToken> reserveAction(
			ActionKind actionKind,
			long moveSeq
	) {
		Objects.requireNonNull(actionKind, "actionKind");
		if (moveSeq < 0L) {
			throw new IllegalArgumentException("moveSeq must not be negative");
		}
		if (activeSession == null
				|| activeSession.mode() != RuntimeMode.FULL
				|| !authorityReady) {
			return Optional.empty();
		}
		if (reservedAction != null) {
			throw new IllegalStateException("an action identity is already reserved");
		}
		if (nextActionId == Long.MAX_VALUE) {
			throw new IllegalStateException("action sequence exhausted");
		}
		reservedAction = new AimToken(
				activeSession.sessionSeed(),
				nextActionId,
				moveSeq,
				actionKind,
				activeSession.configRevision(),
				activeSession.authorityEpoch()
		);
		return Optional.of(reservedAction);
	}

	/** Commits exactly the current reservation after a successful send call. */
	public synchronized void commitReservedAction(AimToken token) {
		if (reservedAction == null || !reservedAction.equals(token)) {
			throw new IllegalArgumentException("token is not the current action reservation");
		}
		if (nextActionId != token.actionId()) {
			throw new IllegalStateException("reserved action no longer matches the sequence");
		}
		nextActionId++;
		reservedAction = null;
	}

	/** Cancels only the exact unsent reservation and leaves its id reusable. */
	public synchronized boolean cancelReservedAction(AimToken token) {
		if (reservedAction == null || !reservedAction.equals(token)) {
			return false;
		}
		reservedAction = null;
		return true;
	}

	public synchronized long nextActionId() {
		return nextActionId;
	}

	private static ConnectionSession withAuthority(
			ConnectionSession activeSession,
			long sessionSeed,
			long authorityEpoch
	) {
		return new ConnectionSession(
				activeSession.state(),
				activeSession.mode(),
				activeSession.protocolMajor(),
				activeSession.protocolMinor(),
				activeSession.negotiatedCapabilities(),
				sessionSeed,
				activeSession.configRevision(),
				authorityEpoch,
				activeSession.gameplayConfig()
		);
	}

	private static View negotiatedView(
			ClientAppearanceConfig appearance,
			ConnectionSession session,
			boolean authorityReady
	) {
		RuntimeMode resolved = RuntimeModeResolver.resolve(
				true,
				session.gameplayConfig().gameplayEnabled(),
				appearance.appearanceEnabled()
		);
		return new View(
				appearance,
				new Snapshot(
						resolved,
						session.gameplayConfig(),
						session.negotiatedCapabilities(),
						session.configRevision(),
						session.authorityEpoch(),
						session.sessionSeed(),
						authorityReady
				)
		);
	}

	private static View fallbackView(ClientAppearanceConfig appearance) {
		RuntimeMode fallback = RuntimeModeResolver.resolve(
				false,
				false,
				appearance.appearanceEnabled()
		);
		return new View(
				appearance,
				new Snapshot(
						fallback,
						GameplayConfig.safeDisabledDefaults(),
						ProtocolCapabilities.NONE,
						0L,
						0L,
						0L,
						false
				)
		);
	}

	public record View(
			ClientAppearanceConfig appearance,
			Snapshot snapshot
	) {
		public View {
			Objects.requireNonNull(appearance, "appearance");
			Objects.requireNonNull(snapshot, "snapshot");
		}
	}

	public record Snapshot(
			RuntimeMode mode,
			GameplayConfig gameplayConfig,
			ProtocolCapabilities capabilities,
			long configRevision,
			long authorityEpoch,
			long sessionSeed,
			boolean authorityReady
	) {
		public Snapshot {
			Objects.requireNonNull(mode, "mode");
			Objects.requireNonNull(gameplayConfig, "gameplayConfig");
			Objects.requireNonNull(capabilities, "capabilities");
		}

		public boolean fullCapability(ActionCapability capability) {
			return mode == RuntimeMode.FULL && capabilities.supports(capability);
		}
	}
}
