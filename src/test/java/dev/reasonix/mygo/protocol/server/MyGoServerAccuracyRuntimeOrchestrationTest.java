package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.protocol.payload.AccuracySnapshotS2C;
import dev.reasonix.mygo.protocol.payload.AuthorityBoundaryS2C;
import dev.reasonix.mygo.protocol.payload.CounterStopSuccessS2C;
import dev.reasonix.mygo.protocol.payload.PrimaryActionResultS2C;
import dev.reasonix.mygo.protocol.payload.PrimaryMiningEndedS2C;
import dev.reasonix.mygo.protocol.payload.ReleaseUseResultS2C;
import dev.reasonix.mygo.protocol.payload.SecondaryUseResultS2C;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MyGoServerAccuracyRuntimeOrchestrationTest {
	@Test
	void implicitAndExplicitBoundariesInvalidatePrimaryReleaseAndSound() {
		List<String> calls = new ArrayList<>();
		MyGoServerAccuracyRuntime.BoundaryHooks hooks =
				new MyGoServerAccuracyRuntime.BoundaryHooks(
						() -> calls.add("primary"),
						() -> calls.add("release"),
						() -> calls.add("sound")
				);

		hooks.invalidate();
		hooks.invalidate();

		assertEquals(List.of(
				"primary", "release", "sound",
				"primary", "release", "sound"
		), calls);
	}

	@Test
	void fullPlayChannelProbeRequiresEveryGameplayResultAndNoOptionalChannel() {
		Set<CustomPacketPayload.Type<?>> required = Set.of(
				AccuracySnapshotS2C.TYPE,
				AuthorityBoundaryS2C.TYPE,
				SecondaryUseResultS2C.TYPE,
				PrimaryActionResultS2C.TYPE,
				PrimaryMiningEndedS2C.TYPE,
				ReleaseUseResultS2C.TYPE
		);
		List<CustomPacketPayload.Type<?>> probed = new ArrayList<>();

		assertTrue(MyGoServerAccuracyRuntime.requiredFullPlayChannelsAvailable(type -> {
			probed.add(type);
			return true;
		}));
		assertEquals(required, new LinkedHashSet<>(probed));
		assertEquals(6, probed.size());

		for (CustomPacketPayload.Type<?> missing : required) {
			assertFalse(
					MyGoServerAccuracyRuntime.requiredFullPlayChannelsAvailable(
							type -> !type.equals(missing)
					),
					missing.toString()
			);
		}
		assertTrue(MyGoServerAccuracyRuntime.requiredFullPlayChannelsAvailable(
				type -> !type.equals(CounterStopSuccessS2C.TYPE)
		));
	}
}
