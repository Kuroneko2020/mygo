package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.accuracy.AccuracyComputation;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.ActionExecutionBranch;
import dev.reasonix.mygo.protocol.ActionExecutionHand;
import dev.reasonix.mygo.protocol.ActionSettlementOutcome;
import dev.reasonix.mygo.protocol.AimProbeFace;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeRegionStatus;
import dev.reasonix.mygo.protocol.RecoveryMode;
import dev.reasonix.mygo.protocol.SupportKind;
import dev.reasonix.mygo.protocol.payload.SecondaryUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.SecondaryUseResultS2C;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientSecondaryUseLogTest {
	@Test
	void sentRecordBindsActionToMovementSnapshot() {
		assertEquals(
				"MYGO_ACTION v=1 event=SENT action=3 move=12 rev=7 epoch=2"
						+ " motion=GROUND_MOVING h=0.20000 air=false"
						+ " support=SOLID_GROUND slope=0.12500",
				ClientSecondaryUseLog.formatSent(request(), snapshot())
		);
	}

	@Test
	void resolvedAndTechnicalResultsRemainMachineReadable() {
		SecondaryUseResultS2C accepted = new SecondaryUseResultS2C(
				3L, 12L, 7L, 2L, ActionSettlementOutcome.AIM_ACCEPTED,
				false, 4L, ActionExecutionHand.MAIN_HAND,
				ActionExecutionBranch.BLOCK, true,
				0.1, -0.2, 0.0, 0.0, 1.0,
				AimProbeHit.block(
						10, -60, 28, AimProbeFace.SOUTH,
						10.5, -59.5, 29.0, AimProbeRegionStatus.ACCEPTED
				)
		);
		String acceptedRecord = ClientSecondaryUseLog.formatResult(accepted);
		assertTrue(acceptedRecord.contains(
				"outcome=AIM_ACCEPTED replay=false expectedNext=4"
		));
		assertTrue(acceptedRecord.contains(
				"offset=0.10000000,-0.20000000 direction=0.00000000,0.00000000,1.00000000"
		));
		assertTrue(acceptedRecord.endsWith(
				"target=BLOCK@10,-60,28/SOUTH region=ACCEPTED"
		));

		String technical = ClientSecondaryUseLog.formatResult(
				SecondaryUseResultS2C.technical(
						request(), ActionSettlementOutcome.REJECTED_SEQUENCE, 3L
				)
		);
		assertTrue(technical.endsWith(
				"offset=NA direction=NA target=NA region=NA"
		));
	}

	private static SecondaryUseAttemptC2S request() {
		return new SecondaryUseAttemptC2S(
				99L, 3L, 12L, 7L, 2L, 0.0F, 0.0F
		);
	}

	private static AccuracySnapshot snapshot() {
		AccuracyComputation computation = new AccuracyComputation(
				0.2, 0.5, 0.125, 0.0, 0.0, 0.0, 0.125, Math.atan(0.125)
		);
		return new AccuracySnapshot(
				12L, 345L, 7L, 2L, 99,
				0.2, 0.0, 0.0, 0.0, 0.0,
				false, false, SupportKind.SOLID_GROUND,
				RecoveryMode.NATURAL, 0.5, 0.5, 0.5, 0.5, 0.5,
				computation
		);
	}
}
