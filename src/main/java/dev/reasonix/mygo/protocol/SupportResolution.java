package dev.reasonix.mygo.protocol;

import java.util.Objects;

/** Authoritative airborne flag plus the diagnostic physical support category. */
public record SupportResolution(boolean airborne, SupportKind kind) {
	public SupportResolution {
		Objects.requireNonNull(kind, "kind");
	}
}
