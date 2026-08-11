package dev.reasonix.mygo.mixin;

import dev.reasonix.mygo.accuracy.Direction3;
import dev.reasonix.mygo.accuracy.SpreadSample;
import dev.reasonix.mygo.aim.AimActionContext;
import dev.reasonix.mygo.aim.AimViewBasis;
import dev.reasonix.mygo.aim.ResolvedAimOffset;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.AimToken;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class ProjectileDirectionHookTest {
	private static final double EPSILON = 1.0e-12;

	@Test
	void noContextAndWrongOwnerPreserveTheOriginalDirectionIdentity() {
		Object owner = new Object();
		Object wrongOwner = new Object();
		Direction3 original = new Direction3(0.3, 0.0, 2.0);

		assertSame(original, ProjectileDirectionHook.rotate(owner, original));
		try (AimActionContext.Scope scope = AimActionContext.open(
				owner,
				offset(1L, 0.2, 0.0),
				AimViewBasis.fromMinecraftYawPitch(0.0, 0.0)
		)) {
			assertSame(original, ProjectileDirectionHook.rotate(wrongOwner, original));
			assertEquals(0, scope.projectileRotationCount());
		}
	}

	@Test
	void matchingOwnerRigidlyRotatesTheBaseDirectionAndPreservesZero() {
		Object owner = new Object();
		double normalization = Math.sqrt(1.04);

		try (AimActionContext.Scope scope = AimActionContext.open(
				owner,
				offset(2L, 0.2, 0.0),
				AimViewBasis.fromMinecraftYawPitch(0.0, 0.0)
		)) {
			Direction3 rotatedForward = ProjectileDirectionHook.rotate(
					owner,
					new Direction3(0.0, 0.0, 1.0)
			);
			assertDirection(
					rotatedForward,
					new Direction3(-0.2 / normalization, 0.0, 1.0 / normalization)
			);
			assertEquals(
					new Direction3(0.0, 0.0, 0.0),
					ProjectileDirectionHook.rotate(
							owner,
							new Direction3(0.0, 0.0, 0.0)
					)
			);
			assertEquals(2, scope.projectileRotationCount());
		}
	}

	@Test
	void oneContextRotationPreservesLengthsAndTheAngleBetweenMultipleVectors() {
		Object owner = new Object();
		Direction3 first = new Direction3(1.0, 0.25, 2.0);
		Direction3 second = new Direction3(-0.5, 0.75, 1.5);

		try (AimActionContext.Scope scope = AimActionContext.open(
				owner,
				offset(3L, -0.15, 0.1),
				AimViewBasis.fromMinecraftYawPitch(20.0, -10.0)
		)) {
			Direction3 rotatedFirst = ProjectileDirectionHook.rotate(owner, first);
			Direction3 rotatedSecond = ProjectileDirectionHook.rotate(owner, second);

			assertEquals(first.length(), rotatedFirst.length(), EPSILON);
			assertEquals(second.length(), rotatedSecond.length(), EPSILON);
			assertEquals(first.dot(second), rotatedFirst.dot(rotatedSecond), EPSILON);
			assertEquals(2, scope.projectileRotationCount());
		}
	}

	private static ResolvedAimOffset offset(
			long actionId,
			double horizontal,
			double vertical
	) {
		return new ResolvedAimOffset(
				new AimToken(
						77L, actionId, 8L, ActionKind.RELEASE_USE, 2L, 3L
				),
				0.25,
				new SpreadSample(horizontal, vertical)
		);
	}

	private static void assertDirection(Direction3 actual, Direction3 expected) {
		assertEquals(expected.x(), actual.x(), EPSILON);
		assertEquals(expected.y(), actual.y(), EPSILON);
		assertEquals(expected.z(), actual.z(), EPSILON);
	}
}
