package dev.reasonix.mygo.protocol;

import dev.reasonix.mygo.accuracy.AccuracyComputation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProtocolSessionStateTest {
	@Test
	void revisionOrModeChangeClearsEveryBoundState() {
		ProtocolSessionState state = new ProtocolSessionState(11L, 1L, RuntimeMode.FULL);
		state.addSnapshot(snapshot(0L, 10L, 1L));
		AimToken candidate = token(state, 0L, 0L, ActionKind.PRIMARY_ACTION);
		ActionAdmission admission = state.admitAction(candidate);
		assertEquals(ActionAdmissionStatus.ACCEPT_NEW, admission.status());
		AimToken token = admission.token().orElseThrow();
		state.lockLongAction(token);

		assertFalse(state.updateAuthority(11L, 1L, RuntimeMode.FULL));
		assertThrows(
				IllegalArgumentException.class,
				() -> state.updateAuthority(22L, 1L, RuntimeMode.FULL)
		);
		assertEquals(1, state.snapshotCount());
		assertTrue(state.activeLongAction().isPresent());

		assertTrue(state.updateAuthority(22L, 2L, RuntimeMode.FULL));
		assertEquals(2L, state.generation());
		assertEquals(0, state.snapshotCount());
		assertEquals(0L, state.nextExpectedActionId());
		assertTrue(state.activeLongAction().isEmpty());
		assertThrows(
				IllegalArgumentException.class,
				() -> state.addSnapshot(snapshot(1L, 11L, 1L))
		);
	}

	@Test
	void lifecycleBoundaryResetsSeedSequenceSnapshotsAndLongAction() {
		ProtocolSessionState state = new ProtocolSessionState(1L, 1L, RuntimeMode.FULL);
		state.addSnapshot(snapshot(0L, 0L, 1L));
		AimToken initial = token(state, 0L, 0L, ActionKind.SECONDARY_USE);
		state.lockLongAction(state.admitAction(initial).token().orElseThrow());

		AimToken oldToken = state.activeLongAction().orElseThrow();
		state.resetForBoundary(99L, 1L, RuntimeMode.FULL);
		assertEquals(
				ActionAdmissionStatus.REJECT_AUTHORITY,
				state.admitAction(oldToken).status()
		);
		assertEquals(0L, state.nextExpectedActionId());
		assertThrows(IllegalArgumentException.class, () -> state.lockLongAction(oldToken));
		assertThrows(
				IllegalArgumentException.class,
				() -> state.addSnapshot(snapshot(1L, 1L, 1L))
		);

		state.resetForBoundary(100L, 3L, RuntimeMode.VISUAL_ONLY);
		assertEquals(100L, state.sessionSeed());
		assertEquals(3L, state.configRevision());
		assertEquals(RuntimeMode.VISUAL_ONLY, state.mode());
		assertEquals(0, state.snapshotCount());
		assertEquals(0L, state.nextExpectedActionId());
		assertTrue(state.activeLongAction().isEmpty());
		assertThrows(IllegalStateException.class, () -> state.admitAction(oldToken));
	}

	@Test
	void activeLongActionCannotBeOverwrittenAndMustBeClearedByIdentity() {
		ProtocolSessionState state = new ProtocolSessionState(11L, 1L, RuntimeMode.FULL);
		AimToken first = token(state, 0L, 0L, ActionKind.PRIMARY_ACTION);
		state.lockLongAction(state.admitAction(first).token().orElseThrow());

		AimToken second = token(state, 1L, 1L, ActionKind.RELEASE_USE);
		state.admitAction(second).token().orElseThrow();
		assertThrows(IllegalStateException.class, () -> state.lockLongAction(second));
		assertEquals(first, state.activeLongAction().orElseThrow());

		AimToken unrelated = token(state, 2L, 2L, ActionKind.PRIMARY_ACTION);
		assertFalse(state.clearLongAction(unrelated));
		assertEquals(first, state.activeLongAction().orElseThrow());
		assertTrue(state.clearLongAction(first));
		assertFalse(state.clearLongAction(first));
		assertThrows(IllegalArgumentException.class, () -> state.lockLongAction(second));

		AimToken third = token(state, 2L, 2L, ActionKind.RELEASE_USE);
		state.lockLongAction(state.admitAction(third).token().orElseThrow());
		assertEquals(third, state.activeLongAction().orElseThrow());
	}

	@Test
	void boundaryClearsAnUnconsumedLongActionAdmission() {
		ProtocolSessionState state = new ProtocolSessionState(11L, 1L, RuntimeMode.FULL);
		AimToken oldAdmission = token(state, 0L, 0L, ActionKind.PRIMARY_ACTION);
		state.admitAction(oldAdmission).token().orElseThrow();
		assertThrows(
				IllegalArgumentException.class,
				() -> state.resetForBoundary(11L, 1L, RuntimeMode.FULL)
		);

		state.resetForBoundary(12L, 1L, RuntimeMode.FULL);
		assertThrows(
				IllegalArgumentException.class,
				() -> state.lockLongAction(oldAdmission)
		);

		AimToken replacement = token(state, 0L, 0L, ActionKind.PRIMARY_ACTION);
		assertNotEquals(oldAdmission.unitSample(), replacement.unitSample());
		state.lockLongAction(state.admitAction(replacement).token().orElseThrow());
		assertEquals(replacement, state.activeLongAction().orElseThrow());
	}

	@Test
	void lockingTheSameTokenTwiceDoesNotDisturbTheActiveAction() {
		ProtocolSessionState state = new ProtocolSessionState(11L, 1L, RuntimeMode.FULL);
		AimToken token = token(state, 0L, 0L, ActionKind.PRIMARY_ACTION);
		state.lockLongAction(state.admitAction(token).token().orElseThrow());

		assertThrows(IllegalArgumentException.class, () -> state.lockLongAction(token));
		assertEquals(token, state.activeLongAction().orElseThrow());
	}

	@Test
	void staleClearCannotCancelANewBoundaryLongAction() {
		ProtocolSessionState state = new ProtocolSessionState(11L, 1L, RuntimeMode.FULL);
		AimToken oldToken = token(state, 0L, 0L, ActionKind.PRIMARY_ACTION);
		state.lockLongAction(state.admitAction(oldToken).token().orElseThrow());

		state.resetForBoundary(22L, 2L, RuntimeMode.FULL);
		AimToken replacement = token(state, 0L, 0L, ActionKind.PRIMARY_ACTION);
		state.lockLongAction(state.admitAction(replacement).token().orElseThrow());

		assertFalse(state.clearLongAction(oldToken));
		assertEquals(replacement, state.activeLongAction().orElseThrow());
	}

	@Test
	void rejectedCandidateDoesNotEraseTheLatestAcceptedAdmission() {
		ProtocolSessionState state = new ProtocolSessionState(11L, 1L, RuntimeMode.FULL);
		AimToken accepted = token(state, 0L, 0L, ActionKind.PRIMARY_ACTION);
		state.admitAction(accepted).token().orElseThrow();
		AimToken wrongAuthority = new AimToken(
				99L,
				1L,
				1L,
				ActionKind.RELEASE_USE,
				state.configRevision(),
				state.generation()
		);

		assertEquals(
				ActionAdmissionStatus.REJECT_AUTHORITY,
				state.admitAction(wrongAuthority).status()
		);
		state.lockLongAction(accepted);
		assertEquals(accepted, state.activeLongAction().orElseThrow());
	}

	@Test
	void fixedLimitsAreBoundedAndPositive() {
		assertEquals(64, ProtocolLimits.SNAPSHOT_BUFFER_CAPACITY);
		assertEquals(20L, ProtocolLimits.SNAPSHOT_TTL_TICKS);
		assertEquals(64, ProtocolLimits.ACTION_REPLAY_WINDOW);
		assertTrue(ProtocolLimits.WIRE_FLOAT_EPSILON > 0.0);
		assertTrue(Double.isFinite(ProtocolLimits.WIRE_FLOAT_EPSILON));
	}

	@Test
	void revisionZeroIsReservedForNoSession() {
		assertThrows(
				IllegalArgumentException.class,
				() -> new ProtocolSessionState(0L, 0L, RuntimeMode.FULL)
		);
	}

	private static AccuracySnapshot snapshot(long moveSeq, long tick, long revision) {
		double horizontalSpeed = Math.hypot(0.1, 0.2);
		double totalSlope = 0.1;
		return new AccuracySnapshot(
				moveSeq,
				tick,
				revision,
				1L,
				1,
				0.1,
				0.0,
				0.2,
				0.0,
				-1.0,
				false,
				false,
				SupportKind.SOLID_GROUND,
				RecoveryMode.NATURAL,
				0.5,
				0.5,
				0.5,
				0.5,
				0.5,
				new AccuracyComputation(
						horizontalSpeed,
						0.5,
						totalSlope,
						0.0,
						0.0,
						0.0,
						totalSlope,
						Math.atan(totalSlope)
				)
		);
	}

	private static AimToken token(
			ProtocolSessionState state,
			long actionId,
			long moveSeq,
			ActionKind kind
	) {
		return new AimToken(
				state.sessionSeed(),
				actionId,
				moveSeq,
				kind,
				state.configRevision(),
				state.generation()
		);
	}
}
