package dev.reasonix.mygo.protocol;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AimTokenTest {
	@Test
	void bindsActionMovementKindAndConfiguration() {
		AimToken token = new AimToken(
				99L,
				4L,
				8L,
				ActionKind.RELEASE_USE,
				2L,
				3L
		);
		assertEquals(99L, token.sessionSeed());
		assertEquals(4L, token.actionId());
		assertEquals(8L, token.moveSeq());
		assertEquals(2L, token.configRevision());
		assertEquals(3L, token.authorityEpoch());
		assertEquals(
				DeterministicAimRandom.sample(99L, 4L, ActionKind.RELEASE_USE),
				token.unitSample()
		);
	}

	@Test
	void rejectsInvalidIdentityParts() {
		assertThrows(
				IllegalArgumentException.class,
				() -> new AimToken(0L, -1L, 0L, ActionKind.SECONDARY_USE, 1L, 1L)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> new AimToken(0L, 0L, -1L, ActionKind.SECONDARY_USE, 1L, 1L)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> new AimToken(0L, 0L, 0L, ActionKind.SECONDARY_USE, 0L, 1L)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> new AimToken(0L, 0L, 0L, ActionKind.SECONDARY_USE, 1L, 0L)
		);
		assertThrows(
				NullPointerException.class,
				() -> new AimToken(0L, 0L, 0L, null, 1L, 1L)
		);
	}
}
