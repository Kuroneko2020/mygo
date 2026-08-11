package dev.reasonix.mygo.client.feedback;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientCrosshairPulseStateTest {
	private static final long EPOCH = 3L;
	private static final long START = 1_000_000_000L;

	@Test
	void acceptedActionProducesSixPixelsThenDecaysLinearlyToZeroAtPointTwelveSeconds() {
		ClientCrosshairPulseState state = new ClientCrosshairPulseState();
		state.clearForAuthorityBoundary(EPOCH);

		assertTrue(state.accept(EPOCH, 7L, START));
		assertEquals(6.0, state.pulsePixels(START));
		assertEquals(3.0, state.pulsePixels(START + 60_000_000L));
		assertEquals(0.0, state.pulsePixels(START + 120_000_000L));
	}

	@Test
	void duplicateIdentityCannotRestartThePulse() {
		ClientCrosshairPulseState state = new ClientCrosshairPulseState();
		state.clearForAuthorityBoundary(EPOCH);
		assertTrue(state.accept(EPOCH, 7L, START));

		assertFalse(state.accept(EPOCH, 7L, START + 60_000_000L));
		assertEquals(3.0, state.pulsePixels(START + 60_000_000L));
	}

	@Test
	void wrongEpochIsIgnoredAndAuthorityBoundaryClearsPulseAndDedupe() {
		ClientCrosshairPulseState state = new ClientCrosshairPulseState();
		state.clearForAuthorityBoundary(EPOCH);

		assertFalse(state.accept(EPOCH + 1L, 0L, START));
		assertEquals(0.0, state.pulsePixels(START));
		assertTrue(state.accept(EPOCH, 0L, START));
		state.clearForAuthorityBoundary(EPOCH + 1L);
		assertEquals(0.0, state.pulsePixels(START));
		assertTrue(state.accept(EPOCH + 1L, 0L, START));
	}

	@Test
	void sessionResetLeavesStateUnbound() {
		ClientCrosshairPulseState state = new ClientCrosshairPulseState();
		state.clearForAuthorityBoundary(EPOCH);
		assertTrue(state.accept(EPOCH, 0L, START));

		state.resetForSession();

		assertEquals(0.0, state.pulsePixels(START));
		assertFalse(state.accept(EPOCH, 1L, START));
	}

	@Test
	void invalidAuthorityIdentityIsRejectedAtTheBoundary() {
		ClientCrosshairPulseState state = new ClientCrosshairPulseState();

		assertThrows(IllegalArgumentException.class, () -> state.clearForAuthorityBoundary(0L));
		assertThrows(IllegalArgumentException.class, () -> state.accept(0L, 0L, START));
		state.clearForAuthorityBoundary(EPOCH);
		assertThrows(IllegalArgumentException.class, () -> state.accept(EPOCH, -1L, START));
	}
}
