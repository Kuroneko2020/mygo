package dev.reasonix.mygo.protocol;

import java.util.Arrays;

/** Stable configuration-handshake result codes. */
public enum HandshakeResultCode {
	ACCEPTED(0),
	PROTOCOL_MISMATCH(1),
	REQUIRED_CAPABILITY_MISSING(2),
	INVALID_GAMEPLAY_CONFIG(3),
	INVALID_HANDSHAKE(4);

	private final int wireId;

	HandshakeResultCode(int wireId) {
		this.wireId = wireId;
	}

	public int wireId() {
		return wireId;
	}

	public static HandshakeResultCode fromWireId(int wireId) {
		return Arrays.stream(values())
				.filter(value -> value.wireId == wireId)
				.findFirst()
				.orElse(INVALID_HANDSHAKE);
	}
}
