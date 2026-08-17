package dev.reasonix.mygo.protocol;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProtocolCapabilitiesTest {
	@Test
	void negotiatesOnlyTheIntersection() {
		ProtocolCapabilities server = ProtocolCapabilities.of(
				ActionCapability.TARGET_REGION_PREVIEW,
				ActionCapability.SECONDARY_USE
		);
		ProtocolCapabilities client = ProtocolCapabilities.of(
				ActionCapability.TARGET_REGION_PREVIEW,
				ActionCapability.PRIMARY_ATTACK
		);
		ProtocolCapabilities negotiated = server.intersect(client);

		assertTrue(negotiated.supports(ActionCapability.TARGET_REGION_PREVIEW));
		assertFalse(negotiated.supports(ActionCapability.SECONDARY_USE));
		assertFalse(negotiated.supports(ActionCapability.PRIMARY_ATTACK));
	}

	@Test
	void previewOnlyNeverClaimsActionSupport() {
		assertTrue(ProtocolCapabilities.PREVIEW_ONLY.supports(
				ActionCapability.TARGET_REGION_PREVIEW
		));
		assertFalse(ProtocolCapabilities.PREVIEW_ONLY.supports(
				ActionCapability.ACTION_MARKER
		));
	}

	@Test
	void stage6DiagnosticDoesNotClaimAnyRealActionCapability() {
		ProtocolCapabilities diagnostic = ProtocolCapabilities.STAGE6_DIAGNOSTIC;
		assertTrue(diagnostic.supports(ActionCapability.TARGET_REGION_PREVIEW));
		assertTrue(diagnostic.supports(ActionCapability.HIDDEN_RAY_DIAGNOSTIC));
		assertFalse(diagnostic.supports(ActionCapability.SECONDARY_USE));
		assertFalse(diagnostic.supports(ActionCapability.PRIMARY_ATTACK));
		assertFalse(diagnostic.supports(ActionCapability.MINING));
		assertFalse(diagnostic.supports(ActionCapability.ACTION_MARKER));
	}

	@Test
	void stage7SeparatesAdvertisedDiagnosticsFromRequiredActionCore() {
		ProtocolCapabilities advertised = ProtocolCapabilities.STAGE7_SECONDARY_USE;
		ProtocolCapabilities required = ProtocolCapabilities.STAGE7_REQUIRED;
		assertTrue(advertised.containsAll(required));
		assertTrue(advertised.supports(ActionCapability.HIDDEN_RAY_DIAGNOSTIC));
		assertFalse(required.supports(ActionCapability.HIDDEN_RAY_DIAGNOSTIC));
		assertTrue(required.supports(ActionCapability.SECONDARY_USE));
		assertTrue(required.supports(ActionCapability.ACTION_AUTHORITY_SYNC));
		assertTrue(required.supports(ActionCapability.ACTION_MARKER));
	}

	@Test
	void stage8OpensAttackAndMiningOnlyAsOneCompleteBundle() {
		ProtocolCapabilities advertised = ProtocolCapabilities.STAGE8_PRIMARY;
		ProtocolCapabilities required = ProtocolCapabilities.STAGE8_REQUIRED;
		assertTrue(advertised.containsAll(required));
		assertTrue(required.supports(ActionCapability.PRIMARY_ATTACK));
		assertTrue(required.supports(ActionCapability.MINING));
		assertTrue(required.supports(ActionCapability.SECONDARY_USE));
		assertTrue(required.supports(ActionCapability.ACTION_AUTHORITY_SYNC));
		assertTrue(required.supports(ActionCapability.MINING_PIPELINE));
		assertTrue(advertised.supports(ActionCapability.HIDDEN_RAY_DIAGNOSTIC));
		assertFalse(required.supports(ActionCapability.HIDDEN_RAY_DIAGNOSTIC));
	}

	@Test
	void stage8MiningPipelineUsesBitTenAndCannotBeNegotiatedByTheOldBundle() {
		assertTrue(new ProtocolCapabilities(1L << 10).supports(
				ActionCapability.MINING_PIPELINE
		));
		assertFalse(new ProtocolCapabilities(1L << 9).supports(
				ActionCapability.MINING_PIPELINE
		));

		ProtocolCapabilities oldStage8Required = ProtocolCapabilities.of(
				ActionCapability.TARGET_REGION_PREVIEW,
				ActionCapability.SECONDARY_USE,
				ActionCapability.PRIMARY_ATTACK,
				ActionCapability.MINING,
				ActionCapability.ACTION_MARKER,
				ActionCapability.ACTION_AUTHORITY_SYNC
		);
		assertFalse(oldStage8Required.containsAll(ProtocolCapabilities.STAGE8_REQUIRED));
	}

	@Test
	void stage9AddsExactBowReleaseAsARequiredCapabilityWithoutProjectileUse() {
		ProtocolCapabilities advertised = ProtocolCapabilities.STAGE9_BOW;
		ProtocolCapabilities required = ProtocolCapabilities.STAGE9_REQUIRED;

		assertTrue(advertised.containsAll(ProtocolCapabilities.STAGE8_PRIMARY));
		assertTrue(required.containsAll(ProtocolCapabilities.STAGE8_REQUIRED));
		assertTrue(advertised.containsAll(required));
		assertTrue(advertised.supports(ActionCapability.RELEASE_USE));
		assertTrue(required.supports(ActionCapability.RELEASE_USE));
		assertFalse(advertised.supports(ActionCapability.PROJECTILE_USE));
		assertFalse(required.supports(ActionCapability.PROJECTILE_USE));
		assertFalse(required.supports(ActionCapability.HIDDEN_RAY_DIAGNOSTIC));
		assertFalse(required.supports(ActionCapability.COUNTER_STOP_SOUND));
	}

	@Test
	void counterStopSoundIsAdvertisedButNeverRequiredByTheActionBundle() {
		assertTrue(MyGoProtocol.SERVER_CAPABILITIES.supports(
				ActionCapability.COUNTER_STOP_SOUND
		));
		assertTrue(MyGoProtocol.CLIENT_CAPABILITIES.supports(
				ActionCapability.COUNTER_STOP_SOUND
		));
		assertTrue(MyGoProtocol.SERVER_CAPABILITIES.containsAll(
				ProtocolCapabilities.STAGE9_REQUIRED
		));
		assertTrue(MyGoProtocol.CLIENT_CAPABILITIES.containsAll(
				ProtocolCapabilities.STAGE9_REQUIRED
		));
		assertFalse(ProtocolCapabilities.STAGE9_REQUIRED.supports(
				ActionCapability.COUNTER_STOP_SOUND
		));
	}

	@Test
	void stage9CAddsAtomicTridentReleaseWithoutChangingThePreviousActionBundle() {
		assertEquals(3, MyGoProtocol.PROTOCOL_MINOR);
		assertTrue(new ProtocolCapabilities(1L << 11)
				.supports(ActionCapability.TRIDENT_RELEASE));
		assertFalse(new ProtocolCapabilities(1L << 10)
				.supports(ActionCapability.TRIDENT_RELEASE));
		assertTrue(ProtocolCapabilities.STAGE9C_TRIDENT
				.containsAll(ProtocolCapabilities.STAGE10_COUNTER_STOP_SOUND));
		assertTrue(ProtocolCapabilities.STAGE9C_REQUIRED
				.containsAll(ProtocolCapabilities.STAGE9_REQUIRED));
		assertTrue(ProtocolCapabilities.STAGE9C_REQUIRED
				.supports(ActionCapability.TRIDENT_RELEASE));
		assertFalse(ProtocolCapabilities.STAGE9C_REQUIRED
				.supports(ActionCapability.COUNTER_STOP_SOUND));
		assertFalse(ProtocolCapabilities.STAGE9C_TRIDENT
				.supports(ActionCapability.PROJECTILE_USE));
	}

	@Test
	void containsEveryRequiredBitIncludingUnknownFutureBits() {
		ProtocolCapabilities offered = new ProtocolCapabilities(
				ActionCapability.TARGET_REGION_PREVIEW.mask() | (1L << 40)
		);
		assertTrue(offered.containsAll(ProtocolCapabilities.PREVIEW_ONLY));
		assertTrue(offered.containsAll(new ProtocolCapabilities(1L << 40)));
		assertFalse(offered.containsAll(ProtocolCapabilities.of(
				ActionCapability.SECONDARY_USE
		)));
	}

	@Test
	void rejectsNullCapabilityInputs() {
		assertThrows(
				NullPointerException.class,
				() -> ProtocolCapabilities.of((ActionCapability) null)
		);
		assertThrows(
				NullPointerException.class,
				() -> ProtocolCapabilities.NONE.with(null)
		);
	}
}
