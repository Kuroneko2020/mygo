package dev.reasonix.mygo.protocol;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActionSequenceTrackerTest {
	@Test
	void acceptsOnlyTheNextStrictActionId() {
		ActionSequenceTracker tracker = new ActionSequenceTracker(0L, 3);
		assertEquals(ActionSequenceDecision.ACCEPT_NEW, tracker.observe(0L));
		assertEquals(ActionSequenceDecision.ACCEPT_NEW, tracker.observe(1L));
		assertEquals(2L, tracker.nextExpectedActionId());
		assertFalse(tracker.exhausted());
	}

	@Test
	void classifiesReplayStaleAndGapWithoutAdvancing() {
		ActionSequenceTracker tracker = new ActionSequenceTracker(10L, 2);
		assertEquals(ActionSequenceDecision.ACCEPT_NEW, tracker.observe(10L));
		assertEquals(ActionSequenceDecision.ACCEPT_NEW, tracker.observe(11L));
		assertEquals(ActionSequenceDecision.REPLAY_CACHED, tracker.observe(11L));
		assertEquals(ActionSequenceDecision.REPLAY_CACHED, tracker.observe(10L));
		assertEquals(ActionSequenceDecision.REJECT_STALE, tracker.observe(9L));
		assertEquals(ActionSequenceDecision.REJECT_GAP, tracker.observe(13L));
		assertEquals(12L, tracker.nextExpectedActionId());
	}

	@Test
	void resetAndExhaustionAreExplicit() {
		ActionSequenceTracker tracker = new ActionSequenceTracker(Long.MAX_VALUE, 0);
		assertEquals(ActionSequenceDecision.ACCEPT_NEW, tracker.observe(Long.MAX_VALUE));
		assertTrue(tracker.exhausted());
		assertEquals(ActionSequenceDecision.REJECT_EXHAUSTED, tracker.observe(Long.MAX_VALUE));

		tracker.reset();
		assertFalse(tracker.exhausted());
		assertEquals(Long.MAX_VALUE, tracker.nextExpectedActionId());
	}

	@Test
	void rejectsInvalidConstructionAndNegativeIdsSafely() {
		assertThrows(IllegalArgumentException.class, () -> new ActionSequenceTracker(-1L, 1));
		assertThrows(IllegalArgumentException.class, () -> new ActionSequenceTracker(0L, -1));
		ActionSequenceTracker tracker = new ActionSequenceTracker(0L, 1);
		assertEquals(ActionSequenceDecision.REJECT_STALE, tracker.observe(-1L));
	}
}
