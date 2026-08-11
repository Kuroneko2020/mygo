package dev.reasonix.mygo.protocol;

import java.util.Objects;
import java.util.Optional;

/** Only a fresh accepted action exposes a token to the execution layer. */
public record ActionAdmission(
		ActionAdmissionStatus status,
		Optional<AimToken> token
) {
	public ActionAdmission {
		Objects.requireNonNull(status, "status");
		Objects.requireNonNull(token, "token");
		if ((status == ActionAdmissionStatus.ACCEPT_NEW) != token.isPresent()) {
			throw new IllegalArgumentException("only ACCEPT_NEW exposes a token");
		}
	}

	public static ActionAdmission accepted(AimToken token) {
		return new ActionAdmission(
				ActionAdmissionStatus.ACCEPT_NEW,
				Optional.of(token)
		);
	}

	public static ActionAdmission withoutToken(ActionAdmissionStatus status) {
		if (status == ActionAdmissionStatus.ACCEPT_NEW) {
			throw new IllegalArgumentException("ACCEPT_NEW requires a token");
		}
		return new ActionAdmission(status, Optional.empty());
	}
}
