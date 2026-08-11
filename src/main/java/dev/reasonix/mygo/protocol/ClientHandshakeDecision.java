package dev.reasonix.mygo.protocol;

import java.util.Objects;
import java.util.Optional;

/** Pure validation result used before the client acknowledges server configuration. */
public record ClientHandshakeDecision(
		HandshakeResultCode result,
		Optional<ConnectionSession> session,
		String detail
) {
	public ClientHandshakeDecision {
		Objects.requireNonNull(result, "result");
		Objects.requireNonNull(session, "session");
		Objects.requireNonNull(detail, "detail");
		if ((result == HandshakeResultCode.ACCEPTED) != session.isPresent()) {
			throw new IllegalArgumentException("only accepted decisions contain a session");
		}
	}

	public static ClientHandshakeDecision accepted(ConnectionSession session) {
		return new ClientHandshakeDecision(
				HandshakeResultCode.ACCEPTED,
				Optional.of(session),
				"accepted"
		);
	}

	public static ClientHandshakeDecision rejected(
			HandshakeResultCode result,
			String detail
	) {
		if (result == HandshakeResultCode.ACCEPTED) {
			throw new IllegalArgumentException("accepted is not a rejection result");
		}
		return new ClientHandshakeDecision(result, Optional.empty(), detail);
	}
}
