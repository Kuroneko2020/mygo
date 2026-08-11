package dev.reasonix.mygo.protocol;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrimaryActionPolicyTest {
	@Test
	void ordinarySingleTargetItemsExcludeSpecialAttackAdapters() {
		assertTrue(PrimaryActionPolicy.supportedShape(false, false));
		assertFalse(PrimaryActionPolicy.supportedShape(true, false));
		assertFalse(PrimaryActionPolicy.supportedShape(false, true));
		assertFalse(PrimaryActionPolicy.supportedShape(true, true));
	}
}
