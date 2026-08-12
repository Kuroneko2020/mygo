package dev.reasonix.mygo.client;

import dev.reasonix.mygo.accuracy.AccuracyComputation;
import dev.reasonix.mygo.client.feedback.ClientActionFeedbackController;
import dev.reasonix.mygo.client.feedback.ClientActionFeedbackState;
import dev.reasonix.mygo.client.protocol.ClientActionDispatcher;
import dev.reasonix.mygo.client.protocol.ClientReleaseUseState;
import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.client.protocol.ClientServerAccuracyState;
import dev.reasonix.mygo.config.ClientAppearanceConfig;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.ProtocolCapabilities;
import dev.reasonix.mygo.protocol.ProtocolLimits;
import dev.reasonix.mygo.protocol.RecoveryMode;
import dev.reasonix.mygo.protocol.ReleaseUseOutcome;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.SupportKind;
import dev.reasonix.mygo.protocol.payload.ReleaseUseAttemptC2S;
import dev.reasonix.mygo.protocol.payload.ReleaseUseResultS2C;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.InteractionHand;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientReleaseUseControllerTest {
	@Test
	void productionIdentityGateRejectsAnotherOtherwiseIdenticalBowStack() {
		Object firstBow = new Object();
		Object secondBow = new Object();

		assertTrue(ClientReleaseUseController.sameUseIdentity(
				InteractionHand.MAIN_HAND, firstBow,
				InteractionHand.MAIN_HAND, firstBow, true
		));
		assertFalse(ClientReleaseUseController.sameUseIdentity(
				InteractionHand.MAIN_HAND, firstBow,
				InteractionHand.MAIN_HAND, secondBow, true
		));
		assertFalse(ClientReleaseUseController.sameUseIdentity(
				InteractionHand.MAIN_HAND, firstBow,
				InteractionHand.OFF_HAND, firstBow, true
		));
		assertFalse(ClientReleaseUseController.sameUseIdentity(
				InteractionHand.MAIN_HAND, firstBow,
				InteractionHand.MAIN_HAND, firstBow, false
		));
	}

	@Test
	void unavailableChannelLeavesVanillaReleaseUntouched() {
		Harness harness = new Harness(snapshot(11L));
		harness.transport.sendable = false;
		FakeActor actor = new FakeActor(10.0F, 20.0F);

		assertFalse(harness.controller.route(actor));

		assertEquals(0, actor.releaseCount);
		assertEquals(0, harness.dispatcher.pendingCount());
		assertEquals(0, harness.transport.sent.size());
	}

	@Test
	void fullFifoLeavesVanillaReleaseUntouched() {
		Harness harness = new Harness(snapshot(11L));
		for (int i = 0; i < ProtocolLimits.ACTION_REPLAY_WINDOW; i++) {
			assertTrue(harness.dispatcher.enqueue(() -> { }));
		}
		FakeActor actor = new FakeActor(10.0F, 20.0F);

		assertFalse(harness.controller.route(actor));

		assertEquals(0, actor.releaseCount);
		assertEquals(ProtocolLimits.ACTION_REPLAY_WINDOW,
				harness.dispatcher.pendingCount());
		assertEquals(0, harness.transport.sent.size());
	}

	@Test
	void routeDefersLocalReleaseUntilTheAttemptHasBeenSent() {
		Harness harness = new Harness(snapshot(11L));
		FakeActor actor = new FakeActor(10.0F, 20.0F);
		harness.transport.onSend = request -> {
			harness.order.add("send");
			assertEquals(0, actor.releaseCount);
			assertEquals(1, harness.actions.pendingCount());
			assertEquals(0L, harness.runtime.nextActionId());
		};

		assertTrue(harness.controller.route(actor));
		assertEquals(0, actor.releaseCount);
		assertEquals(1, harness.dispatcher.pendingCount());
		actor.yaw = 70.0F;
		actor.pitch = -30.0F;
		assertFalse(harness.serverAccuracy.accept(
				snapshot(12L), harness.runtime.snapshot()
		));
		assertEquals(12L, harness.serverAccuracy.latest().orElseThrow().moveSeq());

		harness.dispatcher.flush();

		ReleaseUseAttemptC2S request = harness.transport.sent.getFirst();
		assertEquals(10.0F, request.clickYaw());
		assertEquals(20.0F, request.clickPitch());
		assertEquals(12L, request.moveSeq());
		assertEquals(0L, request.actionId());
		assertEquals(1L, harness.runtime.nextActionId());
		assertEquals(1, actor.releaseCount);
		assertEquals(List.of("send"), harness.order);
	}

	@Test
	void missingSnapshotKeepsTheBowUsingUntilAFollowingTickCanSend() {
		Harness harness = new Harness(null);
		FakeActor actor = new FakeActor(10.0F, 20.0F);

		assertTrue(harness.controller.route(actor));
		harness.dispatcher.flush();

		assertEquals(0, actor.releaseCount);
		assertTrue(actor.usingItem);
		assertEquals(0, harness.transport.sent.size());
		assertEquals(0L, harness.runtime.nextActionId());

		assertFalse(harness.serverAccuracy.accept(
				snapshot(12L), harness.runtime.snapshot()
		));
		assertTrue(harness.controller.route(actor));
		harness.dispatcher.flush();

		assertEquals(1, actor.releaseCount);
		assertFalse(actor.usingItem);
		assertEquals(1, harness.transport.sent.size());
		assertEquals(0L, harness.transport.sent.getFirst().actionId());
		assertEquals(1L, harness.runtime.nextActionId());
	}

	@Test
	void actorThatStoppedUsingBeforeFlushDoesNotSendOrReleaseAnotherItem() {
		Harness harness = new Harness(snapshot(11L));
		FakeActor actor = new FakeActor(10.0F, 20.0F);

		assertTrue(harness.controller.route(actor));
		actor.usingItem = false;
		harness.dispatcher.flush();

		assertEquals(0, actor.releaseCount);
		assertEquals(0, harness.transport.sent.size());
		assertEquals(0L, harness.runtime.nextActionId());
	}

	@Test
	void anotherBowUseInTheSameHandCannotConsumeTheQueuedRelease() {
		Harness harness = new Harness(snapshot(11L));
		FakeActor actor = new FakeActor(10.0F, 20.0F);

		assertTrue(harness.controller.route(actor));
		actor.useIdentity = new Object();
		harness.dispatcher.flush();

		assertEquals(0, actor.releaseCount);
		assertEquals(0, harness.transport.sent.size());
		assertEquals(0L, harness.runtime.nextActionId());
	}

	@Test
	void failureBeforeSendReturnsExactlyRollsBackPendingAndReservation() {
		Harness harness = new Harness(snapshot(11L));
		harness.transport.failure = new IllegalStateException("send failed");
		FakeActor actor = new FakeActor(10.0F, 20.0F);

		assertTrue(harness.controller.route(actor));
		harness.dispatcher.flush();

		assertEquals(0, actor.releaseCount);
		assertEquals(0, harness.actions.pendingCount());
		assertEquals(0L, harness.runtime.nextActionId());
		assertTrue(harness.runtime.snapshot().authorityReady());
	}

	@Test
	void invariantFailureAfterSendReturnsInvalidatesCurrentAuthority() {
		Harness harness = new Harness(snapshot(11L));
		harness.transport.onSend = request -> assertTrue(
				harness.runtime.invalidateCurrentActionAuthority(
						request.configRevision(), request.authorityEpoch()
				)
		);

		assertTrue(harness.controller.route(new FakeActor(10.0F, 20.0F)));
		harness.dispatcher.flush();

		assertEquals(1, harness.transport.sent.size());
		assertFalse(harness.runtime.snapshot().authorityReady());
		assertTrue(harness.runtime.reserveAction(
				dev.reasonix.mygo.protocol.ActionKind.RELEASE_USE, 12L
		).isEmpty());
	}

	@Test
	void onlyTheExactFirstFiredResultCreatesOneWhiteMarker() {
		Harness harness = new Harness(snapshot(11L));
		harness.controller.route(new FakeActor(10.0F, 20.0F));
		harness.dispatcher.flush();
		ReleaseUseAttemptC2S request = harness.transport.sent.getFirst();

		ReleaseUseResultS2C wrongMove = fired(request, request.moveSeq() + 1L);
		harness.controller.receive(wrongMove);
		assertEquals(0, harness.feedback.markerCount());
		assertEquals(1, harness.actions.pendingCount());

		ReleaseUseResultS2C fired = fired(request, request.moveSeq());
		harness.controller.receive(fired);
		harness.controller.receive(fired.asReplay());
		assertEquals(1, harness.feedback.markerCount());
		assertEquals(0, harness.actions.pendingCount());
	}

	@Test
	void notFiredAndEveryTechnicalOutcomeCreateNoMarker() {
		for (ReleaseUseOutcome outcome : ReleaseUseOutcome.values()) {
			if (outcome == ReleaseUseOutcome.FIRED) {
				continue;
			}
			Harness harness = new Harness(snapshot(11L));
			harness.controller.route(new FakeActor(10.0F, 20.0F));
			harness.dispatcher.flush();
			ReleaseUseAttemptC2S request = harness.transport.sent.getFirst();
			ReleaseUseResultS2C result = outcome == ReleaseUseOutcome.NOT_FIRED
					? resolved(request, outcome, 0)
					: ReleaseUseResultS2C.technical(request, outcome, 1L);

			harness.controller.receive(result);
			assertEquals(0, harness.feedback.markerCount(), outcome.name());
		}
	}

	@Test
	void authorityAndSessionBoundariesClearReleaseOwnedState() {
		Harness harness = new Harness(snapshot(11L));
		harness.controller.route(new FakeActor(10.0F, 20.0F));
		harness.dispatcher.flush();
		assertEquals(1, harness.actions.pendingCount());

		harness.controller.clearForAuthorityBoundary(5L);
		assertEquals(0, harness.actions.pendingCount());
		assertEquals(5L, harness.feedback.authorityEpoch());

		harness.controller.resetForSession();
		assertEquals(0L, harness.feedback.authorityEpoch());
	}

	private static ReleaseUseResultS2C fired(
			ReleaseUseAttemptC2S request,
			long moveSeq
	) {
		return new ReleaseUseResultS2C(
				request.actionId(), moveSeq, request.configRevision(),
				request.authorityEpoch(), ReleaseUseOutcome.FIRED, false, 1L,
				1, 0.25, 0.1, -0.1, 0.0, 0.0, 1.0
		);
	}

	private static ReleaseUseResultS2C resolved(
			ReleaseUseAttemptC2S request,
			ReleaseUseOutcome outcome,
			int projectileCount
	) {
		return new ReleaseUseResultS2C(
				request.actionId(), request.moveSeq(), request.configRevision(),
				request.authorityEpoch(), outcome, false, request.actionId() + 1L,
				projectileCount, 0.25, 0.1, -0.1, 0.0, 0.0, 1.0
		);
	}

	private static AccuracySnapshot snapshot(long moveSeq) {
		AccuracyComputation computation = new AccuracyComputation(
				0.2, 0.5, 0.125, 0.0, 0.0, 0.0, 0.125, Math.atan(0.125)
		);
		return new AccuracySnapshot(
				moveSeq, 345L, 3L, 4L, 99,
				0.2, 0.0, 0.0, 0.0, 0.0,
				false, false, SupportKind.SOLID_GROUND,
				RecoveryMode.NATURAL, 0.5, 0.5, 0.5, 0.5, 0.5,
				computation
		);
	}

	private static final class Harness {
		private final ClientRuntimeState runtime = new ClientRuntimeState(
				ClientAppearanceConfig.defaults()
		);
		private final ClientServerAccuracyState serverAccuracy =
				new ClientServerAccuracyState();
		private final ClientReleaseUseState actions = new ClientReleaseUseState();
		private final ClientActionFeedbackState feedback =
				new ClientActionFeedbackState();
		private final ClientActionDispatcher dispatcher = new ClientActionDispatcher();
		private final FakeTransport transport = new FakeTransport();
		private final List<String> order = new ArrayList<>();
		private final ClientReleaseUseController controller;

		private Harness(AccuracySnapshot initialSnapshot) {
			runtime.activate(new ConnectionSession(
					ConnectionSession.State.ACCEPTED,
					RuntimeMode.FULL,
					MyGoProtocol.PROTOCOL_MAJOR,
					MyGoProtocol.PROTOCOL_MINOR,
					ProtocolCapabilities.of(
							ActionCapability.RELEASE_USE,
							ActionCapability.ACTION_AUTHORITY_SYNC,
							ActionCapability.ACTION_MARKER
					),
					99L, 3L, 4L, GameplayConfig.defaults()
			));
			feedback.clearForAuthorityBoundary(4L);
			if (initialSnapshot != null) {
				assertFalse(serverAccuracy.accept(initialSnapshot, runtime.snapshot()));
			}
			controller = new ClientReleaseUseController(
					runtime,
					serverAccuracy,
					actions,
					new ClientActionFeedbackController(runtime, feedback),
					dispatcher,
					transport,
					() -> false
			);
		}
	}

	private static final class FakeActor implements ClientReleaseUseController.ReleaseActor {
		private float yaw;
		private float pitch;
		private boolean usingItem = true;
		private Object useIdentity = new Object();
		private int releaseCount;

		private FakeActor(float yaw, float pitch) {
			this.yaw = yaw;
			this.pitch = pitch;
		}

		@Override
		public Class<?> itemClass() {
			return BowItem.class;
		}

		@Override
		public boolean usingItem() {
			return usingItem;
		}

		@Override
		public boolean spectator() {
			return false;
		}

		@Override
		public float yaw() {
			return yaw;
		}

		@Override
		public float pitch() {
			return pitch;
		}

		@Override
		public ClientReleaseUseController.UseFingerprint useFingerprint() {
			return new FakeUseFingerprint(useIdentity);
		}

		@Override
		public boolean stillMatches(
				ClientReleaseUseController.UseFingerprint fingerprint
		) {
			return fingerprint instanceof FakeUseFingerprint fake
					&& fake.identity() == useIdentity;
		}

		@Override
		public void releaseLocally() {
			releaseCount++;
			usingItem = false;
		}
	}

	private record FakeUseFingerprint(Object identity)
			implements ClientReleaseUseController.UseFingerprint {
	}

	private static final class FakeTransport
			implements ClientReleaseUseController.Transport {
		private final List<ReleaseUseAttemptC2S> sent = new ArrayList<>();
		private java.util.function.Consumer<ReleaseUseAttemptC2S> onSend = request -> { };
		private boolean sendable = true;
		private RuntimeException failure;

		@Override
		public boolean canSend() {
			return sendable;
		}

		@Override
		public void send(ReleaseUseAttemptC2S request) {
			if (failure != null) {
				throw failure;
			}
			sent.add(request);
			onSend.accept(request);
		}
	}
}
