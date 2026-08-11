package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.protocol.ProtocolLimits;
import dev.reasonix.mygo.protocol.ReleaseUseOutcome;
import dev.reasonix.mygo.protocol.payload.ReleaseUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.ReleaseUseResultS2C;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerReleaseUseSessionTest {
	@Test
	void cachesOnlyTheExactOriginalRequest() {
		ServerReleaseUseSession session = new ServerReleaseUseSession();
		ReleaseUseAttemptC2S request = request(99L, 3L, 5L, 7L, 2L, 10.0F);
		ReleaseUseResultS2C result = technical(request);

		session.cache(request, result);
		assertEquals(result, session.cached(request).orElseThrow());
		assertFalse(session.cached(request(98L, 3L, 5L, 7L, 2L, 10.0F)).isPresent());
		assertFalse(session.cached(request(99L, 3L, 6L, 7L, 2L, 10.0F)).isPresent());
		assertFalse(session.cached(request(99L, 3L, 5L, 7L, 2L, 11.0F)).isPresent());
	}

	@Test
	void sameActionIdentityCannotBeReplacedByAnotherRequestOrResult() {
		ServerReleaseUseSession session = new ServerReleaseUseSession();
		ReleaseUseAttemptC2S request = request(99L, 3L, 5L, 7L, 2L, 10.0F);
		session.cache(request, technical(request));

		ReleaseUseAttemptC2S differentRequest = request(98L, 3L, 5L, 7L, 2L, 10.0F);
		assertThrows(IllegalStateException.class,
				() -> session.cache(differentRequest, technical(differentRequest)));
		assertThrows(IllegalStateException.class, () -> session.cache(
				request,
				ReleaseUseResultS2C.technical(
						request, ReleaseUseOutcome.INTERNAL_ERROR, 4L
				)
		));
	}

	@Test
	void cacheEvictsTheEldestOfSixtyFourEntriesAndClearDropsAll() {
		ServerReleaseUseSession session = new ServerReleaseUseSession();
		for (long actionId = 0L;
			 actionId < ProtocolLimits.ACTION_REPLAY_WINDOW + 1L;
			 actionId++) {
			ReleaseUseAttemptC2S request = request(99L, actionId, 5L, 7L, 2L, 10.0F);
			session.cache(request, technical(request));
		}

		assertEquals(ProtocolLimits.ACTION_REPLAY_WINDOW, session.cachedResultCount());
		assertFalse(session.cached(request(99L, 0L, 5L, 7L, 2L, 10.0F)).isPresent());
		assertTrue(session.cached(request(99L, 64L, 5L, 7L, 2L, 10.0F)).isPresent());

		session.clear();
		assertEquals(0, session.cachedResultCount());
	}

	private static ReleaseUseResultS2C technical(ReleaseUseAttemptC2S request) {
		return ReleaseUseResultS2C.technical(
				request, ReleaseUseOutcome.REJECTED_STATE, request.actionId() + 1L
		);
	}

	private static ReleaseUseAttemptC2S request(
			long seed,
			long actionId,
			long moveSeq,
			long revision,
			long epoch,
			float yaw
	) {
		return new ReleaseUseAttemptC2S(
				seed, actionId, moveSeq, revision, epoch, yaw, 20.0F
		);
	}
}
