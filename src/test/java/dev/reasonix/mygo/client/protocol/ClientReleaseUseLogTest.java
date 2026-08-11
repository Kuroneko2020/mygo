package dev.reasonix.mygo.client.protocol;

import dev.reasonix.mygo.accuracy.AccuracyComputation;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.RecoveryMode;
import dev.reasonix.mygo.protocol.ReleaseUseOutcome;
import dev.reasonix.mygo.protocol.SupportKind;
import dev.reasonix.mygo.protocol.payload.ReleaseUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.ReleaseUseResultS2C;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientReleaseUseLogTest {
	@Test
	void sentRecordBindsCapturedAnglesToTheEndTickSnapshot() {
		assertEquals(
				"MYGO_RELEASE v=1 event=SENT action=3 move=12 rev=7 epoch=2"
						+ " clickYaw=-721.50000 clickPitch=45.00000"
						+ " motion=GROUND_MOVING h=0.20000 air=false"
						+ " support=SOLID_GROUND slope=0.12500",
				ClientReleaseUseLog.formatSent(request(), snapshot())
		);
	}

	@Test
	void resolvedAndTechnicalResultsUseStableNoSpaceFields() {
		ReleaseUseResultS2C fired = new ReleaseUseResultS2C(
				3L, 12L, 7L, 2L, ReleaseUseOutcome.FIRED, false, 4L,
				2, 0.25, 0.1, -0.2, 0.0, 0.0, 1.0
		);
		assertEquals(
				"MYGO_RELEASE v=1 event=RESULT action=3 move=12 rev=7 epoch=2"
						+ " outcome=FIRED replay=false expectedNext=4 projectiles=2"
						+ " slope=0.25000000 offset=0.10000000,-0.20000000"
						+ " direction=0.00000000,0.00000000,1.00000000",
				ClientReleaseUseLog.formatResult(fired)
		);

		assertEquals(
				"MYGO_RELEASE v=1 event=RESULT action=3 move=12 rev=7 epoch=2"
						+ " outcome=REJECTED_STATE replay=false expectedNext=4 projectiles=0"
						+ " slope=NA offset=NA direction=NA",
				ClientReleaseUseLog.formatResult(ReleaseUseResultS2C.technical(
						request(), ReleaseUseOutcome.REJECTED_STATE, 4L
				))
		);
	}

	private static ReleaseUseAttemptC2S request() {
		return new ReleaseUseAttemptC2S(
				99L, 3L, 12L, 7L, 2L, -721.5F, 45.0F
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
