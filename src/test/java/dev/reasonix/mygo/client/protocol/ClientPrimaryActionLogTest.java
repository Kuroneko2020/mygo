package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.accuracy.AccuracyComputation;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.ActionExecutionBranch;
import dev.reasonix.mygo.protocol.ActionSettlementOutcome;
import dev.reasonix.mygo.protocol.AimProbeFace;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.PrimaryActionPhase;
import dev.reasonix.mygo.protocol.PrimaryMiningEndReason;
import dev.reasonix.mygo.protocol.RecoveryMode;
import dev.reasonix.mygo.protocol.SupportKind;
import dev.reasonix.mygo.protocol.payload.PrimaryActionAttemptC2S;
import dev.reasonix.mygo.protocol.payload.PrimaryActionResultS2C;
import dev.reasonix.mygo.protocol.payload.PrimaryMiningEndedS2C;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientPrimaryActionLogTest {
	@Test
	void resultAndMiningEndAreMachineParseableAndDoNotMislabelRegion() {
		PrimaryActionResultS2C result = new PrimaryActionResultS2C(
				2L, 4L, 1L, 3L, ActionSettlementOutcome.AIM_ACCEPTED,
				false, 3L, ActionExecutionBranch.ENTITY,
				0.2, 0.1, 0.0, 0.0, 0.0, 1.0,
				AimProbeHit.entity(new java.util.UUID(7L, 8L), 1.0, 2.0, 3.0)
		);
		String formatted = ClientPrimaryActionLog.formatResult(result);
		assertTrue(formatted.startsWith("MYGO_PRIMARY v=1 event=RESULT"));
		assertTrue(formatted.contains("branch=ENTITY"));
		assertTrue(formatted.contains("region=NA"));

		PrimaryMiningEndedS2C ended = new PrimaryMiningEndedS2C(
				9L, 2L, 4L, 1L, 3L, 10, 20, 30,
				AimProbeFace.NORTH, PrimaryMiningEndReason.BROKEN, 5
		);
		String endLine = ClientPrimaryActionLog.formatMiningEnded(ended);
		assertTrue(endLine.contains("event=MINING_END"));
		assertTrue(endLine.contains("target=BLOCK@10,20,30/NORTH"));
		assertTrue(endLine.contains("retry=5"));
	}

	@Test
	void heldPhaseHasStableWireFacingName() {
		PrimaryActionAttemptC2S request = new PrimaryActionAttemptC2S(
				9L, 2L, 4L, 1L, 3L,
				PrimaryActionPhase.HELD_MINING_ATTEMPT, 0.0F, 0.0F
		);
		assertTrue(request.phase().allowsEntityAttack() == false);
	}

	@Test
	void sentPipelineAttemptNamesItsExactPredecessor() {
		PrimaryActionAttemptC2S request = new PrimaryActionAttemptC2S(
				9L, 8L, 3L, 4L, 7L, 2L,
				PrimaryActionPhase.HELD_MINING_ATTEMPT, 0.0F, 0.0F
		);
		String formatted = ClientPrimaryActionLog.formatSent(request, snapshot());
		assertTrue(formatted.contains("pipeline=true"));
		assertTrue(formatted.contains("predecessor=3"));
	}

	private static AccuracySnapshot snapshot() {
		AccuracyComputation computation = new AccuracyComputation(
				0.2, 0.5, 0.125, 0.0, 0.0, 0.0,
				0.125, Math.atan(0.125)
		);
		return new AccuracySnapshot(
				4L, 345L, 7L, 2L, 99,
				0.2, 0.0, 0.0, 0.0, 0.0,
				false, false, SupportKind.SOLID_GROUND,
				RecoveryMode.NATURAL, 0.5, 0.5, 0.5, 0.5, 0.5,
				computation
		);
	}
}
