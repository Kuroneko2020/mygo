package dev.reasonix.mygo.protocol;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.protocol.server.ServerAccuracySession;
import dev.reasonix.mygo.protocol.server.ServerAimProbeSession;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;

/** Stable protocol constants and the one per-connection session key. */
public final class MyGoProtocol {
	public static final int PROTOCOL_MAJOR = 1;
	public static final int PROTOCOL_MINOR = 2;
	public static final int MAX_CONFIG_JSON_LENGTH = 8192;
	public static final int HANDSHAKE_TIMEOUT_TICKS = 200;
	public static final long INITIAL_AUTHORITY_EPOCH = 1L;
	public static final long INITIAL_ACTION_ID = 0L;

	public static final ProtocolCapabilities SERVER_CAPABILITIES =
			ProtocolCapabilities.STAGE10_COUNTER_STOP_SOUND;
	public static final ProtocolCapabilities CLIENT_CAPABILITIES =
			ProtocolCapabilities.STAGE10_COUNTER_STOP_SOUND;

	public static final PacketContext.Key<ConnectionSession> SESSION_KEY =
			PacketContext.key(MyGo.id("connection_session"));
	public static final PacketContext.Key<HandshakeExchange> HANDSHAKE_KEY =
			PacketContext.key(MyGo.id("handshake_exchange"));
	public static final PacketContext.Key<ServerAccuracySession> ACCURACY_SESSION_KEY =
			PacketContext.key(MyGo.id("server_accuracy_session"));
	public static final PacketContext.Key<ServerAimProbeSession> AIM_PROBE_SESSION_KEY =
			PacketContext.key(MyGo.id("server_aim_probe_session"));

	private MyGoProtocol() {
	}

	/**
	 * Minor versions negotiate features through capability bits. The envelope
	 * stays stable for the lifetime of one major version.
	 */
	public static boolean isCompatible(int major, int minor) {
		return major == PROTOCOL_MAJOR && minor >= 0;
	}
}
