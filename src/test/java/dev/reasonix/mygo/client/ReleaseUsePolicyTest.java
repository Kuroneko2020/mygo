package dev.reasonix.mygo.client;

import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.ReleaseUseKind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReleaseUsePolicyTest {
	@Test
	void applyRequiresSupportedNonSpectatorFullReadyReleaseAuthority() {
		assertTrue(ReleaseUsePolicy.shouldTakeOverShape(
				ReleaseUseKind.BOW, false, RuntimeMode.FULL, true, true, true, false
		));
		assertTrue(ReleaseUsePolicy.shouldTakeOverShape(
				ReleaseUseKind.TRIDENT_THROW, false, RuntimeMode.FULL,
				true, true, true, true
		));

		assertFalse(ReleaseUsePolicy.shouldTakeOverShape(
				ReleaseUseKind.TRIDENT_THROW, false, RuntimeMode.FULL,
				true, true, true, false
		));
		assertFalse(ReleaseUsePolicy.shouldTakeOverShape(
				ReleaseUseKind.BOW, true, RuntimeMode.FULL, true, true, true, true
		));
		assertFalse(ReleaseUsePolicy.shouldTakeOverShape(
				ReleaseUseKind.BYPASS, false, RuntimeMode.FULL, true, true, true, true
		));
		assertFalse(ReleaseUsePolicy.shouldTakeOverShape(
				ReleaseUseKind.BOW, false, RuntimeMode.VISUAL_ONLY, true, true, true, true
		));
		assertFalse(ReleaseUsePolicy.shouldTakeOverShape(
				ReleaseUseKind.BOW, false, RuntimeMode.FULL, false, true, true, true
		));
		assertFalse(ReleaseUsePolicy.shouldTakeOverShape(
				ReleaseUseKind.BOW, false, RuntimeMode.FULL, true, false, true, true
		));
		assertFalse(ReleaseUsePolicy.shouldTakeOverShape(
				ReleaseUseKind.BOW, false, RuntimeMode.FULL, true, true, false, true
		));
	}
}
