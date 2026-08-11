package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.client.feedback.ClientActionFeedbackController;
import dev.reasonix.mygo.client.feedback.ClientActionFeedbackState;
import dev.reasonix.mygo.client.feedback.ClientCrosshairPulseState;
import dev.reasonix.mygo.config.ClientAppearanceConfig;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientProtocolLifecycleTest {
	@Test
	void snapshotFallbackAndBoundaryPacketClearEveryMemberAndSharedPulse() {
		List<String> calls = new ArrayList<>();
		ClientCrosshairPulseState pulse = new ClientCrosshairPulseState();
		ClientActionFeedbackController feedback = feedback(pulse);
		ClientProtocolLifecycle lifecycle = lifecycle(calls, feedback);

		pulse.clearForAuthorityBoundary(3L);
		assertTrue(pulse.accept(3L, 7L, 100L));

		lifecycle.clearForAuthorityBoundary(4L);

		assertEquals(boundaryCalls(4L), calls);
		assertEquals(0.0, pulse.pulsePixels(100L));
		assertTrue(pulse.accept(4L, 0L, 200L));

		calls.clear();
		lifecycle.clearForAuthorityBoundary(5L);

		assertEquals(boundaryCalls(5L), calls);
		assertEquals(0.0, pulse.pulsePixels(200L));
		assertTrue(pulse.accept(5L, 0L, 300L));
	}

	@Test
	void configurationPlayResetAndAcceptedJoinUseEveryMemberBeforeEpochBind() {
		List<String> calls = new ArrayList<>();
		ClientCrosshairPulseState pulse = new ClientCrosshairPulseState();
		ClientActionFeedbackController feedback = feedback(pulse);
		ClientProtocolLifecycle lifecycle = lifecycle(calls, feedback);

		pulse.clearForAuthorityBoundary(8L);
		assertTrue(pulse.accept(8L, 2L, 100L));
		lifecycle.resetForSession();
		lifecycle.resetForSession();

		assertEquals(List.of(
				"sound:reset", "aim:reset", "dispatcher:reset",
				"secondary:reset", "primary:reset", "release:reset", "feedback:reset",
				"sound:reset", "aim:reset", "dispatcher:reset",
				"secondary:reset", "primary:reset", "release:reset", "feedback:reset"
		), calls);
		assertEquals(0.0, pulse.pulsePixels(100L));
		assertFalse(pulse.accept(8L, 3L, 200L));

		calls.clear();
		lifecycle.startAcceptedSession(9L);

		assertEquals(List.of(
				"sound:reset", "aim:reset", "dispatcher:reset",
				"secondary:reset", "primary:reset", "release:reset", "feedback:reset",
				"sound:boundary:9", "aim:boundary:9", "dispatcher:boundary:9",
				"secondary:boundary:9", "primary:boundary:9", "release:boundary:9",
				"feedback:boundary:9"
		), calls);
		assertTrue(pulse.accept(9L, 0L, 300L));
	}

	private static ClientProtocolLifecycle lifecycle(
			List<String> calls,
			ClientActionFeedbackController feedback
	) {
		return new ClientProtocolLifecycle(
				participant("sound", calls),
				participant("aim", calls),
				participant("dispatcher", calls),
				participant("secondary", calls),
				participant("primary", calls),
				participant("release", calls),
				new ClientProtocolLifecycle.Participant(
						epoch -> {
							calls.add("feedback:boundary:" + epoch);
							feedback.clearForAuthorityBoundary(epoch);
						},
						() -> {
							calls.add("feedback:reset");
							feedback.resetForSession();
						}
				)
		);
	}

	private static ClientProtocolLifecycle.Participant participant(
			String name,
			List<String> calls
	) {
		return new ClientProtocolLifecycle.Participant(
				epoch -> calls.add(name + ":boundary:" + epoch),
				() -> calls.add(name + ":reset")
		);
	}

	private static ClientActionFeedbackController feedback(
			ClientCrosshairPulseState pulse
	) {
		return new ClientActionFeedbackController(
				new ClientRuntimeState(ClientAppearanceConfig.defaults()),
				new ClientActionFeedbackState(),
				pulse
		);
	}

	private static List<String> boundaryCalls(long epoch) {
		return List.of(
				"sound:boundary:" + epoch,
				"aim:boundary:" + epoch,
				"dispatcher:boundary:" + epoch,
				"secondary:boundary:" + epoch,
				"primary:boundary:" + epoch,
				"release:boundary:" + epoch,
				"feedback:boundary:" + epoch
		);
	}
}
