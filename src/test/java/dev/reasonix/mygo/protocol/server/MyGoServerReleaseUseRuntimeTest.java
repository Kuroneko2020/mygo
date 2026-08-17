package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.accuracy.Direction3;
import dev.reasonix.mygo.aim.AimActionContext;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.ProtocolCapabilities;
import dev.reasonix.mygo.protocol.ReleaseUseOutcome;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.SupportKind;
import dev.reasonix.mygo.protocol.payload.ReleaseUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.ReleaseUseResultS2C;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Item;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MyGoServerReleaseUseRuntimeTest {
	private static final double REFERENCE_SPEED = GameplayConfig.DEFAULT_REFERENCE_SPEED;

	@Test
	void freshReleaseExecutesOnceAndExactReplayOnlyReturnsTheCache() {
		Harness harness = new Harness();
		FakeActor actor = new FakeActor(harness.currentSample, 1);
		ReleaseUseAttemptC2S request = harness.request(0L, 0L);

		ReleaseUseResultS2C fresh = MyGoServerReleaseUseRuntime.execute(
				harness.connection, harness.accuracy, harness.actions, request, actor
		);
		ReleaseUseResultS2C replay = MyGoServerReleaseUseRuntime.execute(
				harness.connection, harness.accuracy, harness.actions, request, actor
		);

		assertEquals(ReleaseUseOutcome.FIRED, fresh.outcome());
		assertEquals(1, fresh.projectileCount());
		assertFalse(fresh.replayed());
		assertEquals(fresh.asReplay(), replay);
		assertEquals(1, actor.releaseCount);
	}

	@Test
	void gapAuthorityAndUnsupportedStateRejectWithoutVanillaRelease() {
		Harness gapHarness = new Harness();
		FakeActor gapActor = new FakeActor(gapHarness.currentSample, 1);
		ReleaseUseResultS2C gap = MyGoServerReleaseUseRuntime.execute(
				gapHarness.connection, gapHarness.accuracy, gapHarness.actions,
				gapHarness.request(1L, 0L), gapActor
		);
		assertEquals(ReleaseUseOutcome.REJECTED_ACTION, gap.outcome());
		assertEquals(0, gapActor.releaseCount);

		Harness authorityHarness = new Harness();
		FakeActor authorityActor = new FakeActor(authorityHarness.currentSample, 1);
		ReleaseUseAttemptC2S wrongAuthority = new ReleaseUseAttemptC2S(
				9999L, 0L, 0L, authorityHarness.accuracy.configRevision(),
				authorityHarness.accuracy.authorityEpoch(), 0.0F, 0.0F
		);
		assertEquals(
				ReleaseUseOutcome.REJECTED_ACTION,
				MyGoServerReleaseUseRuntime.execute(
						authorityHarness.connection, authorityHarness.accuracy,
						authorityHarness.actions, wrongAuthority, authorityActor
				).outcome()
		);
		assertEquals(0, authorityActor.releaseCount);

		Harness stateHarness = new Harness();
		FakeActor stateActor = new FakeActor(stateHarness.currentSample, 1);
		stateActor.itemClass = Item.class;
		ReleaseUseAttemptC2S stateRequest = stateHarness.request(0L, 0L);
		ReleaseUseResultS2C rejectedState = MyGoServerReleaseUseRuntime.execute(
				stateHarness.connection, stateHarness.accuracy, stateHarness.actions,
				stateRequest, stateActor
		);
		assertEquals(ReleaseUseOutcome.REJECTED_STATE, rejectedState.outcome());
		assertEquals(
				rejectedState.asReplay(),
				MyGoServerReleaseUseRuntime.execute(
						stateHarness.connection, stateHarness.accuracy,
						stateHarness.actions, stateRequest, stateActor
				)
		);
		assertEquals(0, stateActor.releaseCount);
	}

	@Test
	void lowChargeAndNoAmmoPathsSettleNotFiredWithoutAMarkerBodyChange() {
		for (String reason : new String[] {"low-charge", "no-ammo"}) {
			Harness harness = new Harness();
			FakeActor actor = new FakeActor(harness.currentSample, 0);
			ReleaseUseResultS2C result = MyGoServerReleaseUseRuntime.execute(
					harness.connection, harness.accuracy, harness.actions,
					harness.request(0L, 0L), actor
			);

			assertEquals(ReleaseUseOutcome.NOT_FIRED, result.outcome(), reason);
			assertEquals(0, result.projectileCount(), reason);
			assertEquals(1, actor.releaseCount, reason);
			assertTrue(result.outcome().hasResolvedAim(), reason);
		}
	}

	@Test
	void oneAndMultipleMatchingProjectileObservationsDetermineFiredCount() {
		for (int projectileCount : new int[] {1, 3}) {
			Harness harness = new Harness();
			FakeActor actor = new FakeActor(harness.currentSample, projectileCount);
			ReleaseUseResultS2C result = MyGoServerReleaseUseRuntime.execute(
					harness.connection, harness.accuracy, harness.actions,
					harness.request(0L, 0L), actor
			);

			assertEquals(ReleaseUseOutcome.FIRED, result.outcome());
			assertEquals(projectileCount, result.projectileCount());
			assertEquals(1, actor.releaseCount);
		}
	}

	@Test
	void releaseExceptionClosesContextStopsUseAndCachesOneInternalError() {
		Harness harness = new Harness();
		FakeActor actor = new FakeActor(harness.currentSample, 1);
		actor.releaseFailure = new IllegalStateException("vanilla release failed");
		ReleaseUseAttemptC2S request = harness.request(0L, 0L);

		ReleaseUseResultS2C failure = MyGoServerReleaseUseRuntime.execute(
				harness.connection, harness.accuracy, harness.actions, request, actor
		);
		ReleaseUseResultS2C replay = MyGoServerReleaseUseRuntime.execute(
				harness.connection, harness.accuracy, harness.actions, request, actor
		);

		assertEquals(ReleaseUseOutcome.INTERNAL_ERROR, failure.outcome());
		assertEquals(failure.asReplay(), replay);
		assertEquals(1, actor.releaseCount);
		assertEquals(1, actor.stopCount);
		Direction3 original = new Direction3(0.0, 0.0, 1.0);
		assertSame(
				original,
				AimActionContext.rotateProjectileDirection(actor.owner, original)
		);
	}

	@Test
	void executionFailuresReportTheirExactStageWithoutChangingTheCachedTerminalResult() {
		FailureCase[] cases = {
				new FailureCase(
						"item",
						MyGoServerReleaseUseRuntime.ReleaseExecutionStage.STATE_CHECK
				),
				new FailureCase(
						"movement",
						MyGoServerReleaseUseRuntime.ReleaseExecutionStage.AIM_RESOLUTION
				),
				new FailureCase(
						"owner",
						MyGoServerReleaseUseRuntime.ReleaseExecutionStage.CONTEXT_OPEN
				),
				new FailureCase(
						"release",
						MyGoServerReleaseUseRuntime.ReleaseExecutionStage.VANILLA_RELEASE
				)
		};
		for (FailureCase failureCase : cases) {
			Harness harness = new Harness();
			FakeActor actor = new FakeActor(harness.currentSample, 1);
			RuntimeException failure = new IllegalStateException(
					failureCase.failurePoint() + " exploded"
			);
			if (failureCase.failurePoint().equals("release")) {
				actor.releaseFailure = failure;
			} else {
				actor.preResolveFailureStage = failureCase.failurePoint();
				actor.preResolveFailure = failure;
			}
			CapturingFailureReporter reporter = new CapturingFailureReporter();
			ReleaseUseAttemptC2S request = harness.request(0L, 0L);

			ReleaseUseResultS2C result = MyGoServerReleaseUseRuntime.execute(
					harness.connection,
					harness.accuracy,
					harness.actions,
					request,
					actor,
					reporter
			);
			ReleaseUseResultS2C replay = MyGoServerReleaseUseRuntime.execute(
					harness.connection,
					harness.accuracy,
					harness.actions,
					request,
					actor
			);

			assertEquals(ReleaseUseOutcome.INTERNAL_ERROR, result.outcome());
			assertEquals(result.asReplay(), replay);
			assertEquals(1, harness.actions.cachedResultCount());
			assertEquals(1, reporter.reportCount);
			assertEquals(failureCase.expectedStage(), reporter.stage);
			assertSame(failure, reporter.failure);
		}
	}

	@Test
	void diagnosticReporterFailureCannotReplaceTheCachedInternalError() {
		Harness harness = new Harness();
		FakeActor actor = new FakeActor(harness.currentSample, 1);
		actor.releaseFailure = new IllegalStateException("vanilla release failed");
		ReleaseUseAttemptC2S request = harness.request(0L, 0L);

		ReleaseUseResultS2C result = assertDoesNotThrow(
				() -> MyGoServerReleaseUseRuntime.execute(
						harness.connection,
						harness.accuracy,
						harness.actions,
						request,
						actor,
						(stage, failure) -> {
							throw new IllegalStateException("diagnostic reporter failed");
						}
				)
		);

		assertEquals(ReleaseUseOutcome.INTERNAL_ERROR, result.outcome());
		assertEquals(1, harness.actions.cachedResultCount());
		assertEquals(1, actor.stopCount);
	}

	@Test
	void everyPreResolveExceptionStopsUseCachesInternalErrorAndReplaysIt() {
		for (String stage : new String[] {
				"item", "state", "movement", "yaw", "pitch", "resolve"
		}) {
			Harness harness = new Harness();
			FakeActor actor = new FakeActor(harness.currentSample, 1);
			actor.preResolveFailureStage = stage;
			ReleaseUseAttemptC2S request = harness.request(0L, 0L);

			ReleaseUseResultS2C failure = assertDoesNotThrow(
					() -> MyGoServerReleaseUseRuntime.execute(
							harness.connection, harness.accuracy, harness.actions,
							request, actor
					),
					stage
			);
			ReleaseUseResultS2C replay = assertDoesNotThrow(
					() -> MyGoServerReleaseUseRuntime.execute(
							harness.connection, harness.accuracy, harness.actions,
							request, actor
					),
					stage + " replay"
			);

			assertEquals(ReleaseUseOutcome.INTERNAL_ERROR, failure.outcome(), stage);
			assertEquals(failure.asReplay(), replay, stage);
			assertEquals(0, actor.releaseCount, stage);
			assertEquals(1, actor.stopCount, stage);
			assertEquals(1, harness.actions.cachedResultCount(), stage);
		}
	}

	@Test
	void negotiationExactBowPolicyAndRawReleaseGuardAreFailClosedOnlyForRelease() {
		ConnectionSession complete = fullConnection();
		assertTrue(MyGoServerReleaseUseRuntime.authoritativeRouteNegotiated(complete));
		assertFalse(MyGoServerReleaseUseRuntime.authoritativeRouteNegotiated(
				new ConnectionSession(
						ConnectionSession.State.ACCEPTED, RuntimeMode.FULL,
						MyGoProtocol.PROTOCOL_MAJOR, MyGoProtocol.PROTOCOL_MINOR,
						ProtocolCapabilities.of(ActionCapability.RELEASE_USE),
						1234L, 7L, 3L, GameplayConfig.defaults()
				)
		));

		assertTrue(MyGoServerReleaseUseRuntime.supportedBowShape(BowItem.class, true));
		assertFalse(MyGoServerReleaseUseRuntime.supportedBowShape(CustomBow.class, true));
		assertFalse(MyGoServerReleaseUseRuntime.supportedBowShape(Item.class, true));
		assertFalse(MyGoServerReleaseUseRuntime.supportedBowShape(BowItem.class, false));

		assertTrue(MyGoServerReleaseUseRuntime.shouldSuppressRawReleaseShape(
				true,
				ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM,
				BowItem.class,
				true
		));
		assertFalse(MyGoServerReleaseUseRuntime.shouldSuppressRawReleaseShape(
				true,
				ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
				BowItem.class,
				true
		));
		assertFalse(MyGoServerReleaseUseRuntime.shouldSuppressRawReleaseShape(
				false,
				ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM,
				BowItem.class,
				true
		));
	}

	private static ConnectionSession fullConnection() {
		return new ConnectionSession(
				ConnectionSession.State.ACCEPTED,
				RuntimeMode.FULL,
				MyGoProtocol.PROTOCOL_MAJOR,
				MyGoProtocol.PROTOCOL_MINOR,
				ProtocolCapabilities.of(
						ActionCapability.RELEASE_USE,
						ActionCapability.ACTION_AUTHORITY_SYNC
				),
				1234L, 7L, 3L, GameplayConfig.defaults()
		);
	}

	private static AuthoritativeMovementSample sample(
			long tick,
			double positionX,
			double movementX,
			double inputX
	) {
		return new AuthoritativeMovementSample(
				tick, "minecraft:overworld", 7, 7,
				positionX, 0.0, 0.0,
				movementX, 0.0, 0.0,
				inputX, 0.0, true, false, false,
				SupportKind.SOLID_GROUND
		);
	}

	private static final class Harness {
		private final ConnectionSession connection = fullConnection();
		private final ServerAccuracySession accuracy = new ServerAccuracySession(connection);
		private final ServerReleaseUseSession actions = new ServerReleaseUseSession();
		private final AuthoritativeMovementSample currentSample = sample(
				1L, REFERENCE_SPEED, REFERENCE_SPEED, 1.0
		);

		private Harness() {
			assertTrue(accuracy.observe(sample(0L, 0.0, 0.0, 1.0)).isEmpty());
			accuracy.observe(currentSample).orElseThrow();
		}

		private ReleaseUseAttemptC2S request(long actionId, long moveSeq) {
			return new ReleaseUseAttemptC2S(
					accuracy.sessionSeed(), actionId, moveSeq,
					accuracy.configRevision(), accuracy.authorityEpoch(),
					-90.0F, -45.0F
			);
		}
	}

	private static final class FakeActor
			implements MyGoServerReleaseUseRuntime.ReleaseActor {
		private final Object owner = new Object();
		private final AuthoritativeMovementSample sample;
		private final int projectileCount;
		private Class<?> itemClass = BowItem.class;
		private boolean usingItem = true;
		private RuntimeException releaseFailure;
		private String preResolveFailureStage;
		private RuntimeException preResolveFailure;
		private int releaseCount;
		private int stopCount;

		private FakeActor(AuthoritativeMovementSample sample, int projectileCount) {
			this.sample = sample;
			this.projectileCount = projectileCount;
		}

		@Override
		public Object ownerIdentity() {
			failPreResolve("owner");
			return owner;
		}

		@Override
		public Class<?> itemClass() {
			failPreResolve("item");
			return itemClass;
		}

		@Override
		public boolean usingItem() {
			failPreResolve("state");
			return usingItem;
		}

		@Override
		public float yaw() {
			failPreResolve("yaw");
			return 30.0F;
		}

		@Override
		public float pitch() {
			failPreResolve("pitch");
			return 10.0F;
		}

		@Override
		public AuthoritativeMovementSample movementSample() {
			failPreResolve("movement");
			if ("resolve".equals(preResolveFailureStage)) {
				return null;
			}
			return sample;
		}

		@Override
		public void releaseUsingItem() {
			releaseCount++;
			if (releaseFailure != null) {
				throw releaseFailure;
			}
			usingItem = false;
			for (int index = 0; index < projectileCount; index++) {
				AimActionContext.rotateProjectileDirection(
						owner,
						new Direction3(index * 0.1, 0.0, 1.0)
				);
			}
		}

		@Override
		public void stopUsingItem() {
			stopCount++;
			usingItem = false;
		}

		private void failPreResolve(String stage) {
			if (stage.equals(preResolveFailureStage)) {
				if (preResolveFailure != null) {
					throw preResolveFailure;
				}
				throw new IllegalStateException(stage + " failed");
			}
		}
	}

	private record FailureCase(
			String failurePoint,
			MyGoServerReleaseUseRuntime.ReleaseExecutionStage expectedStage
	) {
	}

	private static final class CapturingFailureReporter
			implements MyGoServerReleaseUseRuntime.FailureReporter {
		private int reportCount;
		private MyGoServerReleaseUseRuntime.ReleaseExecutionStage stage;
		private RuntimeException failure;

		@Override
		public void report(
				MyGoServerReleaseUseRuntime.ReleaseExecutionStage stage,
				RuntimeException failure
		) {
			reportCount++;
			this.stage = stage;
			this.failure = failure;
		}
	}

	private static final class CustomBow extends BowItem {
		private CustomBow() {
			super(new Item.Properties());
		}
	}
}
