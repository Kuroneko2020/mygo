package dev.reasonix.mygo;

import dev.reasonix.mygo.config.MyGoConfigs;
import dev.reasonix.mygo.protocol.MyGoPayloadTypes;
import dev.reasonix.mygo.protocol.server.MyGoServerAccuracyRuntime;
import dev.reasonix.mygo.protocol.server.MyGoServerCounterStopSoundRuntime;
import dev.reasonix.mygo.protocol.server.MyGoServerAimProbeRuntime;
import dev.reasonix.mygo.protocol.server.MyGoServerProtocol;
import dev.reasonix.mygo.protocol.server.MyGoServerPrimaryActionRuntime;
import dev.reasonix.mygo.protocol.server.MyGoServerReleaseUseRuntime;
import dev.reasonix.mygo.protocol.server.MyGoServerSecondaryUseRuntime;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MyGo implements ModInitializer {
	public static final String MOD_ID = "mygo";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		MyGoConfigs.initialize(FabricLoader.getInstance().getConfigDir());
		MyGoPayloadTypes.register();
		MyGoServerProtocol.register();
		MyGoServerAccuracyRuntime.register();
		MyGoServerCounterStopSoundRuntime.register();
		MyGoServerAimProbeRuntime.register();
		MyGoServerSecondaryUseRuntime.register();
		MyGoServerPrimaryActionRuntime.register();
		MyGoServerReleaseUseRuntime.register();
		LOGGER.info("MyGO initialized");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
