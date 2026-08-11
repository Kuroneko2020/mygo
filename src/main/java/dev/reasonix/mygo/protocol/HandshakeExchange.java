package dev.reasonix.mygo.protocol;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Single-terminal handshake gate shared by the task timeout and ACK receiver.
 * Exactly one side can transition out of PENDING.
 */
public final class HandshakeExchange {
	private final ConnectionSession pendingSession;
	private final AtomicReference<Terminal> terminal = new AtomicReference<>(
			new Terminal(State.PENDING, null)
	);

	public HandshakeExchange(ConnectionSession pendingSession) {
		this.pendingSession = Objects.requireNonNull(pendingSession, "pendingSession");
		if (pendingSession.state() != ConnectionSession.State.PENDING) {
			throw new IllegalArgumentException("exchange requires a pending session");
		}
	}

	public ConnectionSession pendingSession() {
		return pendingSession;
	}

	public State state() {
		return terminal.get().state();
	}

	public Optional<ConnectionSession> acceptedSession() {
		return Optional.ofNullable(terminal.get().acceptedSession());
	}

	public boolean tryAccept(ConnectionSession acceptedSession) {
		Objects.requireNonNull(acceptedSession, "acceptedSession");
		if (!acceptedSession.accepted()) {
			throw new IllegalArgumentException("terminal session must be accepted");
		}
		Terminal current = terminal.get();
		return current.state() == State.PENDING
				&& terminal.compareAndSet(
						current,
						new Terminal(State.ACCEPTED, acceptedSession)
				);
	}

	public boolean tryTimeout() {
		Terminal current = terminal.get();
		return current.state() == State.PENDING
				&& terminal.compareAndSet(
						current,
						new Terminal(State.TIMED_OUT, null)
				);
	}

	public boolean tryReject() {
		Terminal current = terminal.get();
		return current.state() == State.PENDING
				&& terminal.compareAndSet(
						current,
						new Terminal(State.REJECTED, null)
				);
	}

	public enum State {
		PENDING,
		ACCEPTED,
		REJECTED,
		TIMED_OUT
	}

	private record Terminal(State state, ConnectionSession acceptedSession) {
	}
}
