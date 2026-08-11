package dev.reasonix.mygo.protocol;

/** First-major bounded protocol limits; changing them requires an explicit review. */
public final class ProtocolLimits {
	/** 3.2 seconds at 20 TPS, deliberately longer than the accepted TTL. */
	public static final int SNAPSHOT_BUFFER_CAPACITY = 64;
	/** An action may reference at most one second of authoritative movement history. */
	public static final long SNAPSHOT_TTL_TICKS = 20L;
	/** Duplicate results may be replayed only within the last 64 action ids. */
	public static final int ACTION_REPLAY_WINDOW = 64;
	/** Shared comparison tolerance for future client/server direction diagnostics. */
	public static final double WIRE_FLOAT_EPSILON = 1.0e-6;

	private ProtocolLimits() {
	}
}
