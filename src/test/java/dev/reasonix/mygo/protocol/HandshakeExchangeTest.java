package dev.reasonix.mygo.protocol;

import dev.reasonix.mygo.config.GameplayConfig;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HandshakeExchangeTest {
	@Test
	void acceptAndTimeoutAreMutuallyExclusiveTerminalStates() throws Exception {
		try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
			for (int iteration = 0; iteration < 100; iteration++) {
				ConnectionSession pending = pending();
				ConnectionSession accepted = pending.accept(
						ProtocolCapabilities.PREVIEW_ONLY
				);
				HandshakeExchange exchange = new HandshakeExchange(pending);
				CountDownLatch start = new CountDownLatch(1);
				Future<Boolean> accept = executor.submit(() -> {
					start.await();
					return exchange.tryAccept(accepted);
				});
				Future<Boolean> timeout = executor.submit(() -> {
					start.await();
					return exchange.tryTimeout();
				});
				start.countDown();

				boolean acceptedWon = accept.get();
				boolean timeoutWon = timeout.get();
				assertTrue(acceptedWon ^ timeoutWon);
				if (acceptedWon) {
					assertEquals(HandshakeExchange.State.ACCEPTED, exchange.state());
					assertEquals(accepted, exchange.acceptedSession().orElseThrow());
					assertFalse(exchange.tryTimeout());
				} else {
					assertEquals(HandshakeExchange.State.TIMED_OUT, exchange.state());
					assertTrue(exchange.acceptedSession().isEmpty());
					assertFalse(exchange.tryAccept(accepted));
				}
			}
		}
	}

	@Test
	void rejectionIsAlsoAOneWayTerminalState() {
		ConnectionSession pending = pending();
		HandshakeExchange exchange = new HandshakeExchange(pending);
		assertTrue(exchange.tryReject());
		assertEquals(HandshakeExchange.State.REJECTED, exchange.state());
		assertFalse(exchange.tryReject());
		assertFalse(exchange.tryTimeout());
		assertFalse(exchange.tryAccept(pending.accept(
				ProtocolCapabilities.PREVIEW_ONLY
		)));
	}

	@Test
	void acceptRejectAndTimeoutRaceHasExactlyOneWinner() throws Exception {
		try (ExecutorService executor = Executors.newFixedThreadPool(3)) {
			for (int iteration = 0; iteration < 100; iteration++) {
				ConnectionSession pending = pending();
				HandshakeExchange exchange = new HandshakeExchange(pending);
				ConnectionSession accepted = pending.accept(
						ProtocolCapabilities.PREVIEW_ONLY
				);
				CountDownLatch start = new CountDownLatch(1);
				Future<Boolean> accept = executor.submit(() -> {
					start.await();
					return exchange.tryAccept(accepted);
				});
				Future<Boolean> reject = executor.submit(() -> {
					start.await();
					return exchange.tryReject();
				});
				Future<Boolean> timeout = executor.submit(() -> {
					start.await();
					return exchange.tryTimeout();
				});
				start.countDown();

				int winners = (accept.get() ? 1 : 0)
						+ (reject.get() ? 1 : 0)
						+ (timeout.get() ? 1 : 0);
				assertEquals(1, winners);
				assertTrue(exchange.state() != HandshakeExchange.State.PENDING);
			}
		}
	}

	private static ConnectionSession pending() {
		return new ConnectionSession(
				ConnectionSession.State.PENDING,
				RuntimeMode.FULL,
				MyGoProtocol.PROTOCOL_MAJOR,
				MyGoProtocol.PROTOCOL_MINOR,
				ProtocolCapabilities.NONE,
				123L,
				1L,
				MyGoProtocol.INITIAL_AUTHORITY_EPOCH,
				GameplayConfig.defaults()
		);
	}
}
