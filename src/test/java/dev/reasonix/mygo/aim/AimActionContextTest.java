package dev.reasonix.mygo.aim;

import dev.reasonix.mygo.accuracy.Direction3;
import dev.reasonix.mygo.accuracy.SpreadSample;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.AimToken;
import org.junit.jupiter.api.Test;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AimActionContextTest {
	private static final double EPSILON = 1.0e-12;

	@Test
	void scopePublishesTheMatchingOwnerAndRemovesItOnClose() {
		Object owner = new Object();
		ResolvedAimOffset offset = offset(4L, 0.2, 0.0);
		AimViewBasis view = AimViewBasis.fromMinecraftYawPitch(0.0, 0.0);

		assertTrue(AimActionContext.currentForOwner(owner).isEmpty());
		try (AimActionContext.Scope ignored = AimActionContext.open(
				owner,
				offset,
				view
		)) {
			AimActionContext current = AimActionContext
					.currentForOwner(owner)
					.orElseThrow();
			assertEquals(offset.token(), current.token());
		}
		assertTrue(AimActionContext.currentForOwner(owner).isEmpty());
	}

	@Test
	void ownerMatchingUsesIdentityAndOnlyAMatchReceivesTheRotation() {
		EqualOwner owner = new EqualOwner(5);
		EqualOwner equalButDistinct = new EqualOwner(5);
		ResolvedAimOffset offset = offset(7L, 0.2, 0.1);
		AimViewBasis view = AimViewBasis.fromMinecraftYawPitch(0.0, 0.0);
		Direction3 originalDirection = new Direction3(0.3, 0.0, 2.0);

		assertSame(
				originalDirection,
				AimActionContext.rotateProjectileDirection(null, originalDirection)
		);
		try (AimActionContext.Scope ignored = AimActionContext.open(
				owner,
				offset,
				view
		)) {
			AimActionContext current = AimActionContext
					.currentForOwner(owner)
					.orElseThrow();
			assertTrue(AimActionContext.currentForOwner(equalButDistinct).isEmpty());
			assertEquals(0.25, current.sampledSlope(), EPSILON);
			assertDirection(current.hiddenDirection(), offset.directionFor(view));
			assertDirection(
					AimActionContext.rotateProjectileDirection(
							owner,
							originalDirection
					),
					current.rotateDirection(originalDirection)
			);
			assertSame(
					originalDirection,
					AimActionContext.rotateProjectileDirection(
							equalButDistinct,
							originalDirection
					)
			);
		}
	}

	@Test
	void scopeCountsOnlyMatchingProjectileRotationCalls() {
		Object owner = new Object();
		Object wrongOwner = new Object();
		Direction3 originalDirection = new Direction3(0.3, 0.0, 2.0);

		try (AimActionContext.Scope scope = AimActionContext.open(
				owner,
				offset(8L, 0.2, 0.1),
				AimViewBasis.fromMinecraftYawPitch(0.0, 0.0)
		)) {
			assertEquals(0, scope.projectileRotationCount());
			AimActionContext.rotateProjectileDirection(null, originalDirection);
			AimActionContext.rotateProjectileDirection(wrongOwner, originalDirection);
			assertEquals(0, scope.projectileRotationCount());

			AimActionContext.rotateProjectileDirection(owner, originalDirection);
			AimActionContext.rotateProjectileDirection(owner, originalDirection);
			assertEquals(2, scope.projectileRotationCount());
		}
	}

	@Test
	void nestedScopesKeepIndependentProjectileRotationCounts() {
		Object owner = new Object();
		Direction3 originalDirection = new Direction3(0.3, 0.0, 2.0);
		AimViewBasis view = AimViewBasis.fromMinecraftYawPitch(0.0, 0.0);

		try (AimActionContext.Scope outer = AimActionContext.open(
				owner,
				offset(12L, 0.2, 0.1),
				view
		)) {
			AimActionContext.rotateProjectileDirection(owner, originalDirection);
			try (AimActionContext.Scope inner = AimActionContext.open(
					owner,
					offset(13L, -0.2, 0.1),
					view
			)) {
				assertThrows(IllegalStateException.class, outer::projectileRotationCount);
				AimActionContext.rotateProjectileDirection(owner, originalDirection);
				AimActionContext.rotateProjectileDirection(owner, originalDirection);
				assertEquals(2, inner.projectileRotationCount());
			}
			assertEquals(1, outer.projectileRotationCount());
		}
	}

	@Test
	void projectileRotationCountRequiresOpeningThreadAndCurrentUnclosedScope()
			throws Exception {
		Object owner = new Object();
		AimActionContext.Scope scope = AimActionContext.open(
				owner,
				offset(14L, 0.2, 0.1),
				AimViewBasis.fromMinecraftYawPitch(0.0, 0.0)
		);

		try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
			assertTrue(executor.submit(() -> {
				assertThrows(
						IllegalStateException.class,
						scope::projectileRotationCount
				);
				return true;
			}).get());
		}
		scope.close();
		assertThrows(IllegalStateException.class, scope::projectileRotationCount);
	}

	@Test
	void sameOwnerNestedScopeShadowsThenRestoresTheOuterAction() {
		Object owner = new Object();
		AimViewBasis view = AimViewBasis.fromMinecraftYawPitch(0.0, 0.0);

		try (AimActionContext.Scope outer = AimActionContext.open(
				owner,
				offset(10L, 0.1, 0.0),
				view
		)) {
			assertEquals(
					10L,
					AimActionContext.currentForOwner(owner).orElseThrow()
							.token().actionId()
			);
			try (AimActionContext.Scope inner = AimActionContext.open(
					owner,
					offset(11L, -0.1, 0.0),
					view
			)) {
				assertEquals(
						11L,
						AimActionContext.currentForOwner(owner).orElseThrow()
								.token().actionId()
				);
			}
			assertEquals(
					10L,
					AimActionContext.currentForOwner(owner).orElseThrow()
							.token().actionId()
			);
		}
	}

	@Test
	void differentOwnerNestedScopeDoesNotSearchThroughTheStack() {
		Object outerOwner = new Object();
		Object innerOwner = new Object();
		AimViewBasis view = AimViewBasis.fromMinecraftYawPitch(0.0, 0.0);

		try (AimActionContext.Scope outer = AimActionContext.open(
				outerOwner,
				offset(20L, 0.1, 0.0),
				view
		)) {
			try (AimActionContext.Scope inner = AimActionContext.open(
					innerOwner,
					offset(21L, -0.1, 0.0),
					view
			)) {
				assertTrue(AimActionContext.currentForOwner(outerOwner).isEmpty());
				assertEquals(
						21L,
						AimActionContext.currentForOwner(innerOwner).orElseThrow()
								.token().actionId()
				);
			}
			assertEquals(
					20L,
					AimActionContext.currentForOwner(outerOwner).orElseThrow()
							.token().actionId()
			);
		}
	}

	@Test
	void actionExceptionClosesTheInnerScopeAndRestoresTheOuterScope() {
		Object owner = new Object();
		AimViewBasis view = AimViewBasis.fromMinecraftYawPitch(0.0, 0.0);
		RuntimeException expected = new RuntimeException("action failed");

		try (AimActionContext.Scope outer = AimActionContext.open(
				owner,
				offset(30L, 0.1, 0.0),
				view
		)) {
			RuntimeException actual = assertThrows(RuntimeException.class, () -> {
				try (AimActionContext.Scope inner = AimActionContext.open(
						owner,
						offset(31L, -0.1, 0.0),
						view
				)) {
					throw expected;
				}
			});
			assertSame(expected, actual);
			assertEquals(
					30L,
					AimActionContext.currentForOwner(owner).orElseThrow()
							.token().actionId()
			);
		}
		assertTrue(AimActionContext.currentForOwner(owner).isEmpty());
	}

	@Test
	void invalidOpenDoesNotDisturbTheCurrentScope() {
		Object owner = new Object();
		AimViewBasis view = AimViewBasis.fromMinecraftYawPitch(0.0, 0.0);

		try (AimActionContext.Scope outer = AimActionContext.open(
				owner,
				offset(40L, 0.1, 0.0),
				view
		)) {
			assertThrows(
					NullPointerException.class,
					() -> AimActionContext.open(
							null,
							offset(41L, -0.1, 0.0),
							view
					)
			);
			assertEquals(
					40L,
					AimActionContext.currentForOwner(owner).orElseThrow()
							.token().actionId()
			);
		}
	}

	@Test
	void sameThreadOutOfOrderCloseClearsEveryFrameAndFailsClosed() {
		Object owner = new Object();
		AimViewBasis view = AimViewBasis.fromMinecraftYawPitch(0.0, 0.0);
		AimActionContext.Scope outer = AimActionContext.open(
				owner,
				offset(50L, 0.1, 0.0),
				view
		);
		AimActionContext.Scope inner = AimActionContext.open(
				owner,
				offset(51L, -0.1, 0.0),
				view
		);

		try {
			assertThrows(IllegalStateException.class, outer::close);
			assertTrue(AimActionContext.currentForOwner(owner).isEmpty());
			assertThrows(IllegalStateException.class, inner::close);
		} finally {
			closeIgnoringLifecycleFailure(inner);
			closeIgnoringLifecycleFailure(outer);
		}
	}

	@Test
	void staleScopeFromAClearedStackCannotRemoveANewerScope() {
		Object owner = new Object();
		AimViewBasis view = AimViewBasis.fromMinecraftYawPitch(0.0, 0.0);
		AimActionContext.Scope outer = AimActionContext.open(
				owner,
				offset(55L, 0.1, 0.0),
				view
		);
		AimActionContext.Scope staleInner = AimActionContext.open(
				owner,
				offset(56L, -0.1, 0.0),
				view
		);

		assertThrows(IllegalStateException.class, outer::close);
		AimActionContext.Scope fresh = AimActionContext.open(
				owner,
				offset(57L, 0.0, 0.1),
				view
		);
		try {
			assertThrows(IllegalStateException.class, staleInner::close);
			assertEquals(
					57L,
					AimActionContext.currentForOwner(owner).orElseThrow()
							.token().actionId()
			);
		} finally {
			fresh.close();
			closeIgnoringLifecycleFailure(staleInner);
			closeIgnoringLifecycleFailure(outer);
		}
		assertTrue(AimActionContext.currentForOwner(owner).isEmpty());
	}

	@Test
	void closingTheSameScopeTwiceFailsWithoutRestoringIt() {
		Object owner = new Object();
		AimActionContext.Scope scope = AimActionContext.open(
				owner,
				offset(60L, 0.1, 0.0),
				AimViewBasis.fromMinecraftYawPitch(0.0, 0.0)
		);

		scope.close();

		assertThrows(IllegalStateException.class, scope::close);
		assertTrue(AimActionContext.currentForOwner(owner).isEmpty());
	}

	@Test
	void crossThreadCloseCannotPolluteEitherThreadsContext() throws Exception {
		Object owner = new Object();
		Object foreignOwner = new Object();
		AimViewBasis view = AimViewBasis.fromMinecraftYawPitch(0.0, 0.0);

		try (ExecutorService ownerExecutor = Executors.newSingleThreadExecutor();
			 ExecutorService foreignExecutor = Executors.newSingleThreadExecutor()) {
			AimActionContext.Scope ownerScope = ownerExecutor.submit(
					() -> AimActionContext.open(
							owner,
							offset(70L, 0.1, 0.0),
							view
					)
			).get();
			AimActionContext.Scope foreignScope = foreignExecutor.submit(
					() -> AimActionContext.open(
							foreignOwner,
							offset(71L, -0.1, 0.0),
							view
					)
			).get();

			assertTrue(AimActionContext.currentForOwner(owner).isEmpty());
			boolean foreignContextSurvived = foreignExecutor.submit(() -> {
				assertThrows(IllegalStateException.class, ownerScope::close);
				return AimActionContext.currentForOwner(foreignOwner).isPresent();
			}).get();

			assertTrue(foreignContextSurvived);
			assertTrue(ownerExecutor.submit(() -> {
				ownerScope.close();
				return AimActionContext.currentForOwner(owner).isEmpty();
			}).get());
			assertTrue(foreignExecutor.submit(() -> {
				foreignScope.close();
				return AimActionContext.currentForOwner(foreignOwner).isEmpty();
			}).get());
		}
	}

	private static ResolvedAimOffset offset(
			long actionId,
			double horizontal,
			double vertical
	) {
		return new ResolvedAimOffset(
				new AimToken(
						77L,
						actionId,
						8L,
						ActionKind.PROJECTILE_USE,
						2L,
						3L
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

	private static void closeIgnoringLifecycleFailure(AimActionContext.Scope scope) {
		try {
			scope.close();
		} catch (IllegalStateException ignored) {
			// The test deliberately corrupts close order; only stale context matters.
		}
	}

	private record EqualOwner(int id) {
	}
}
