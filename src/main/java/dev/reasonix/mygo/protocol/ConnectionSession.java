package dev.reasonix.mygo.protocol;

import dev.reasonix.mygo.config.GameplayConfig;

import java.util.Objects;

/** Immutable state attached to one Fabric connection across configuration and play. */
public record ConnectionSession(
		State state,
		RuntimeMode mode,
		int protocolMajor,
		int protocolMinor,
		ProtocolCapabilities negotiatedCapabilities,
		long sessionSeed,
		long configRevision,
		long authorityEpoch,
		GameplayConfig gameplayConfig
) {
	public ConnectionSession {
		Objects.requireNonNull(state, "state");
		Objects.requireNonNull(mode, "mode");
		Objects.requireNonNull(negotiatedCapabilities, "negotiatedCapabilities");
		Objects.requireNonNull(gameplayConfig, "gameplayConfig");
		if (protocolMajor < 0 || protocolMinor < 0) {
			throw new IllegalArgumentException("protocol versions must not be negative");
		}
		if (configRevision <= 0L) {
			throw new IllegalArgumentException("configRevision must be positive");
		}
		if (authorityEpoch <= 0L) {
			throw new IllegalArgumentException("authorityEpoch must be positive");
		}
		if (mode == RuntimeMode.FULL && !gameplayConfig.gameplayEnabled()) {
			throw new IllegalArgumentException("FULL mode requires enabled gameplay");
		}
		if (mode == RuntimeMode.VISUAL_ONLY && gameplayConfig.gameplayEnabled()) {
			throw new IllegalArgumentException(
					"VISUAL_ONLY connection session requires disabled server gameplay"
			);
		}
		if (mode == RuntimeMode.DISABLED) {
			throw new IllegalArgumentException("connection sessions never represent local DISABLED mode");
		}
		if (state == State.PENDING && !negotiatedCapabilities.equals(
				ProtocolCapabilities.NONE
		)) {
			throw new IllegalArgumentException(
					"pending sessions cannot claim negotiated capabilities"
			);
		}
	}

	public boolean accepted() {
		return state == State.ACCEPTED;
	}

	public boolean supports(ActionCapability capability) {
		return accepted() && negotiatedCapabilities.supports(capability);
	}

	public ConnectionSession accept(ProtocolCapabilities negotiated) {
		if (state != State.PENDING) {
			throw new IllegalStateException("only a pending session can be accepted");
		}
		return new ConnectionSession(
				State.ACCEPTED,
				mode,
				protocolMajor,
				protocolMinor,
				negotiated,
				sessionSeed,
				configRevision,
				authorityEpoch,
				gameplayConfig
		);
	}

	public enum State {
		PENDING,
		ACCEPTED
	}
}
