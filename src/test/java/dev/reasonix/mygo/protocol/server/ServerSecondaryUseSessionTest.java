package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.protocol.ActionSettlementOutcome;
import dev.reasonix.mygo.protocol.ProtocolLimits;
import dev.reasonix.mygo.protocol.payload.SecondaryUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.SecondaryUseResultS2C;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerSecondaryUseSessionTest {
	@Test
	void cachesTerminalResultByRevisionEpochAndActionId() {
		ServerSecondaryUseSession session = new ServerSecondaryUseSession();
		SecondaryUseAttemptC2S request = request(3L, 2L, 7L);
		SecondaryUseResultS2C result = SecondaryUseResultS2C.technical(
				request,
				ActionSettlementOutcome.REJECTED_SNAPSHOT,
				4L
		);

		session.cache(result);
		assertEquals(result, session.cached(request).orElseThrow());
		assertFalse(session.cached(request(3L, 3L, 7L)).isPresent());
		assertFalse(session.cached(request(3L, 2L, 8L)).isPresent());
	}

	@Test
	void sameIdentityCannotBeReplacedWithDifferentSettlement() {
		ServerSecondaryUseSession session = new ServerSecondaryUseSession();
		SecondaryUseAttemptC2S request = request(0L, 1L, 1L);
		session.cache(SecondaryUseResultS2C.technical(
				request, ActionSettlementOutcome.REJECTED_SNAPSHOT, 1L
		));
		assertThrows(IllegalStateException.class, () -> session.cache(
				SecondaryUseResultS2C.technical(
						request, ActionSettlementOutcome.INTERNAL_ERROR, 1L
				)
		));
	}

	@Test
	void cacheIsBoundedAndClearable() {
		ServerSecondaryUseSession session = new ServerSecondaryUseSession();
		for (long actionId = 0L;
			 actionId < ProtocolLimits.ACTION_REPLAY_WINDOW + 1L;
			 actionId++) {
			SecondaryUseAttemptC2S request = request(actionId, 1L, 1L);
			session.cache(SecondaryUseResultS2C.technical(
					request, ActionSettlementOutcome.REJECTED_SNAPSHOT, actionId + 1L
			));
		}
		assertEquals(ProtocolLimits.ACTION_REPLAY_WINDOW, session.cachedResultCount());
		assertFalse(session.cached(request(0L, 1L, 1L)).isPresent());
		assertTrue(session.cached(request(64L, 1L, 1L)).isPresent());

		session.clear();
		assertEquals(0, session.cachedResultCount());
	}

	private static SecondaryUseAttemptC2S request(
			long actionId,
			long epoch,
			long revision
	) {
		return new SecondaryUseAttemptC2S(
				99L, actionId, 5L, revision, epoch, 0.0F, 0.0F
		);
	}
}
