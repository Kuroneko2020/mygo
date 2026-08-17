package dev.reasonix.mygo.protocol;

import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TridentItem;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReleaseUseItemClassifierTest {
	@Test
	void classifiesOnlyExactActiveBowsAndNonSpinTridents() {
		assertEquals(ReleaseUseKind.BOW,
				ReleaseUseItemClassifier.classifyShape(BowItem.class, true, false));
		assertEquals(ReleaseUseKind.TRIDENT_THROW,
				ReleaseUseItemClassifier.classifyShape(TridentItem.class, true, false));
		assertEquals(ReleaseUseKind.BYPASS,
				ReleaseUseItemClassifier.classifyShape(TridentItem.class, true, true));
		assertEquals(ReleaseUseKind.BYPASS,
				ReleaseUseItemClassifier.classifyShape(CustomBow.class, true, false));
		assertEquals(ReleaseUseKind.BYPASS,
				ReleaseUseItemClassifier.classifyShape(CustomTrident.class, true, false));
		assertEquals(ReleaseUseKind.BYPASS,
				ReleaseUseItemClassifier.classifyShape(Item.class, true, false));
		assertEquals(ReleaseUseKind.BYPASS,
				ReleaseUseItemClassifier.classifyShape(BowItem.class, false, false));
		assertThrows(NullPointerException.class,
				() -> ReleaseUseItemClassifier.classifyShape(null, true, false));
	}

	@Test
	void bytecodeUsesTheSpinEffectPresenceCheckWithoutTheSpinStrengthEvaluator()
			throws IOException {
		String resourceName = "dev/reasonix/mygo/protocol/ReleaseUseItemClassifier.class";
		ClassLoader testClassLoader = ReleaseUseItemClassifierTest.class.getClassLoader();
		try (InputStream stream = testClassLoader.getResourceAsStream(resourceName)) {
			assertNotNull(stream);
			String classBytes = new String(stream.readAllBytes(), StandardCharsets.ISO_8859_1);

			assertTrue(classBytes.contains("TRIDENT_SPIN_ATTACK_STRENGTH"));
			assertFalse(classBytes.contains("getTridentSpinAttackStrength"));
		}
	}

	private static final class CustomBow extends BowItem {
		private CustomBow() {
			super(new Item.Properties());
		}
	}

	private static final class CustomTrident extends TridentItem {
		private CustomTrident() {
			super(new Item.Properties());
		}
	}
}
