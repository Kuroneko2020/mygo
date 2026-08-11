package dev.reasonix.mygo.protocol;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RuntimeModeResolverTest {
	@Test
	void fullRequiresAcceptedHandshakeAndEnabledServerGameplay() {
		assertEquals(RuntimeMode.FULL, RuntimeModeResolver.resolve(true, true, true));
		assertEquals(RuntimeMode.FULL, RuntimeModeResolver.resolve(true, true, false));
		assertEquals(RuntimeMode.VISUAL_ONLY, RuntimeModeResolver.resolve(false, true, true));
		assertEquals(RuntimeMode.VISUAL_ONLY, RuntimeModeResolver.resolve(true, false, true));
		assertEquals(RuntimeMode.DISABLED, RuntimeModeResolver.resolve(true, false, false));
		assertEquals(RuntimeMode.DISABLED, RuntimeModeResolver.resolve(false, true, false));
	}
}
