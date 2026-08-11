package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.protocol.ProtocolLimits;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientActionDispatcherTest {
	@Test
	void flushesExactlyOnceInPhysicalEnqueueOrder() {
		ClientActionDispatcher dispatcher = new ClientActionDispatcher();
		List<Integer> order = new ArrayList<>();
		dispatcher.enqueue(() -> order.add(1));
		dispatcher.enqueue(() -> order.add(2));
		dispatcher.enqueue(() -> order.add(3));

		dispatcher.flush();
		dispatcher.flush();

		assertEquals(List.of(1, 2, 3), order);
		assertEquals(0, dispatcher.pendingCount());
	}

	@Test
	void queueIsGloballyBoundedByTheReplayWindow() {
		ClientActionDispatcher dispatcher = new ClientActionDispatcher();
		for (int index = 0; index < ProtocolLimits.ACTION_REPLAY_WINDOW; index++) {
			assertTrue(dispatcher.enqueue(() -> { }));
		}

		assertFalse(dispatcher.enqueue(() -> { }));
		assertEquals(ProtocolLimits.ACTION_REPLAY_WINDOW, dispatcher.pendingCount());
	}

	@Test
	void reentrantEnqueueWaitsForTheNextTickBatch() {
		ClientActionDispatcher dispatcher = new ClientActionDispatcher();
		List<Integer> order = new ArrayList<>();
		dispatcher.enqueue(() -> {
			order.add(1);
			dispatcher.enqueue(() -> order.add(3));
		});
		dispatcher.enqueue(() -> order.add(2));

		dispatcher.flush();
		assertEquals(List.of(1, 2), order);
		assertEquals(1, dispatcher.pendingCount());

		dispatcher.flush();
		assertEquals(List.of(1, 2, 3), order);
	}

	@Test
	void authorityAndSessionBoundariesDropQueuedActions() {
		ClientActionDispatcher dispatcher = new ClientActionDispatcher();
		dispatcher.enqueue(() -> { });
		dispatcher.clearForAuthorityBoundary();
		assertEquals(0, dispatcher.pendingCount());

		dispatcher.enqueue(() -> { });
		dispatcher.resetForSession();
		assertEquals(0, dispatcher.pendingCount());
	}

	@Test
	void escapedFailureLeavesUnstartedTailForTheNextFlush() {
		ClientActionDispatcher dispatcher = new ClientActionDispatcher();
		List<Integer> order = new ArrayList<>();
		dispatcher.enqueue(() -> {
			throw new IllegalStateException("first failed");
		});
		dispatcher.enqueue(() -> order.add(2));

		assertThrows(IllegalStateException.class, dispatcher::flush);
		assertEquals(1, dispatcher.pendingCount());
		dispatcher.flush();
		assertEquals(List.of(2), order);
	}
}
