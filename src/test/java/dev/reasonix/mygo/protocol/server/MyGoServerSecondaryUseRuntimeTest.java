package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.ActionAdmissionStatus;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ActionSettlementOutcome;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.ProtocolCapabilities;
import dev.reasonix.mygo.protocol.RuntimeMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MyGoServerSecondaryUseRuntimeTest {
	@Test
	void eligibilityRequiresBothActionCapabilities() {
		ConnectionSession complete = fullConnection(ProtocolCapabilities.of(
				ActionCapability.SECONDARY_USE,
				ActionCapability.ACTION_AUTHORITY_SYNC
		));
		ServerAccuracySession accuracy = new ServerAccuracySession(complete);

		assertTrue(MyGoServerSecondaryUseRuntime.authoritativeRouteNegotiated(complete));
		assertTrue(MyGoServerSecondaryUseRuntime.eligible(complete, accuracy));
		assertFalse(MyGoServerSecondaryUseRuntime.eligible(
				fullConnection(ProtocolCapabilities.of(ActionCapability.SECONDARY_USE)),
				accuracy
		));
		assertFalse(MyGoServerSecondaryUseRuntime.eligible(
				fullConnection(ProtocolCapabilities.of(
						ActionCapability.ACTION_AUTHORITY_SYNC
				)),
				accuracy
		));
		assertFalse(MyGoServerSecondaryUseRuntime.eligible(
				visualConnection(complete.negotiatedCapabilities()),
				accuracy
		));
		assertFalse(MyGoServerSecondaryUseRuntime.eligible(complete, null));
		assertTrue(
				MyGoServerSecondaryUseRuntime.authoritativeRouteNegotiated(complete),
				"raw packet suppression must not fail open when accuracy is missing"
		);
		assertFalse(MyGoServerSecondaryUseRuntime.authoritativeRouteNegotiated(
				visualConnection(complete.negotiatedCapabilities())
		));
	}

	@Test
	void admissionFailuresMapToStableSettlementFamilies() {
		assertEquals(
				ActionSettlementOutcome.REJECTED_AUTHORITY,
				MyGoServerSecondaryUseRuntime.admissionOutcome(
						ActionAdmissionStatus.REJECT_AUTHORITY
				)
		);
		for (ActionAdmissionStatus status : new ActionAdmissionStatus[] {
				ActionAdmissionStatus.REPLAY_CACHED,
				ActionAdmissionStatus.REJECT_STALE,
				ActionAdmissionStatus.REJECT_GAP,
				ActionAdmissionStatus.REJECT_EXHAUSTED
		}) {
			assertEquals(
					ActionSettlementOutcome.REJECTED_SEQUENCE,
					MyGoServerSecondaryUseRuntime.admissionOutcome(status)
			);
		}
		assertThrows(
				IllegalArgumentException.class,
				() -> MyGoServerSecondaryUseRuntime.admissionOutcome(
						ActionAdmissionStatus.ACCEPT_NEW
				)
		);
	}

	private static ConnectionSession fullConnection(
			ProtocolCapabilities capabilities
	) {
		return new ConnectionSession(
				ConnectionSession.State.ACCEPTED,
				RuntimeMode.FULL,
				MyGoProtocol.PROTOCOL_MAJOR,
				MyGoProtocol.PROTOCOL_MINOR,
				capabilities,
				1234L,
				7L,
				3L,
				GameplayConfig.defaults()
		);
	}

	private static ConnectionSession visualConnection(
			ProtocolCapabilities capabilities
	) {
		return new ConnectionSession(
				ConnectionSession.State.ACCEPTED,
				RuntimeMode.VISUAL_ONLY,
				MyGoProtocol.PROTOCOL_MAJOR,
				MyGoProtocol.PROTOCOL_MINOR,
				capabilities,
				5678L,
				8L,
				4L,
				GameplayConfig.safeDisabledDefaults()
		);
	}
}
