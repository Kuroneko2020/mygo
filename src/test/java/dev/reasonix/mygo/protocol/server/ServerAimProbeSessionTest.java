package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.ActionSequenceDecision;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeStatus;
import dev.reasonix.mygo.protocol.ProtocolLimits;
import dev.reasonix.mygo.protocol.payload.AimProbeResultS2C;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerAimProbeSessionTest {
	@Test
	void acceptsStrictSequenceAndRejectsGapWithoutAdvancing() {
		ServerAimProbeSession session = new ServerAimProbeSession();

		assertEquals(ActionSequenceDecision.REJECT_GAP, session.observe(1L));
		assertEquals(0L, session.nextExpectedProbeId());
		assertEquals(ActionSequenceDecision.ACCEPT_NEW, session.observe(0L));
		assertEquals(1L, session.nextExpectedProbeId());
		assertEquals(ActionSequenceDecision.REJECT_GAP, session.observe(2L));
		assertEquals(1L, session.nextExpectedProbeId());
		assertEquals(ActionSequenceDecision.ACCEPT_NEW, session.observe(1L));
		assertEquals(2L, session.nextExpectedProbeId());
		assertEquals(ActionSequenceDecision.REJECT_STALE, session.observe(-1L));
	}

	@Test
	void cachesAcceptedResultAndClassifiesReplay() {
		ServerAimProbeSession session = new ServerAimProbeSession();
		AimProbeResultS2C result = result(0L);

		assertThrows(IllegalArgumentException.class, () -> session.cache(result));
		assertEquals(ActionSequenceDecision.ACCEPT_NEW, session.observe(0L));
		session.cache(result);
		assertSame(result, session.cached(0L).orElseThrow());
		assertEquals(1, session.cachedResultCount());
		assertEquals(ActionSequenceDecision.REPLAY_CACHED, session.observe(0L));
		assertTrue(session.cached(0L).orElseThrow().asReplay().replayed());

		AimProbeResultS2C replacement = result.asReplay();
		session.cache(replacement);
		assertSame(replacement, session.cached(0L).orElseThrow());
		assertEquals(1, session.cachedResultCount());
		assertFalse(session.cached(1L).isPresent());
	}

	@Test
	void replayCacheAndSequenceWindowStayBoundedToSixtyFourResults() {
		ServerAimProbeSession session = new ServerAimProbeSession();
		int window = ProtocolLimits.ACTION_REPLAY_WINDOW;

		for (long probeId = 0L; probeId <= window; probeId++) {
			assertEquals(ActionSequenceDecision.ACCEPT_NEW, session.observe(probeId));
			session.cache(result(probeId));
		}

		assertEquals(64, window);
		assertEquals(window, session.cachedResultCount());
		assertFalse(session.cached(0L).isPresent());
		assertTrue(session.cached(1L).isPresent());
		assertTrue(session.cached(window).isPresent());
		assertEquals(ActionSequenceDecision.REJECT_STALE, session.observe(0L));
		assertEquals(ActionSequenceDecision.REPLAY_CACHED, session.observe(1L));
		assertEquals(window + 1L, session.nextExpectedProbeId());
	}

	@Test
	void readOnlyDiagnosticCanRebaseAfterAForwardGap() {
		ServerAimProbeSession session = new ServerAimProbeSession();
		assertEquals(ActionSequenceDecision.ACCEPT_NEW, session.observe(0L));
		session.cache(result(0L));
		assertEquals(1, session.cachedResultCount());
		assertEquals(ActionSequenceDecision.REJECT_GAP, session.observe(5L));

		session.resynchronizeAt(5L);
		assertFalse(session.cached(0L).isPresent());
		assertEquals(ActionSequenceDecision.ACCEPT_NEW, session.observe(5L));
		assertEquals(6L, session.nextExpectedProbeId());
		AimProbeResultS2C rebasedResult = result(5L);
		session.cache(rebasedResult);
		assertEquals(ActionSequenceDecision.REPLAY_CACHED, session.observe(5L));
		assertSame(rebasedResult, session.cached(5L).orElseThrow());
	}

	private static AimProbeResultS2C result(long probeId) {
		return new AimProbeResultS2C(
				probeId,
				7L,
				3L,
				2L,
				ActionKind.PRIMARY_ACTION,
				AimProbeStatus.OK,
				false,
				0.0,
				0.0,
				0.0,
				0.0,
				1.0,
				AimProbeHit.miss(0.0, 0.0, 4.5)
		);
	}
}
