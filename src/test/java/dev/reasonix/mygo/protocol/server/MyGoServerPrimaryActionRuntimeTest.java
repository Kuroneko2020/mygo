package dev.reasonix.mygo.protocol.server;

import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.protocol.ActionAdmissionStatus;
import dev.reasonix.mygo.protocol.ActionCapability;
import dev.reasonix.mygo.protocol.ActionExecutionBranch;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.ActionSettlementOutcome;
import dev.reasonix.mygo.protocol.AimProbeFace;
import dev.reasonix.mygo.protocol.AimProbeHit;
import dev.reasonix.mygo.protocol.AimProbeRegionStatus;
import dev.reasonix.mygo.protocol.AimToken;
import dev.reasonix.mygo.protocol.ConnectionSession;
import dev.reasonix.mygo.protocol.MyGoProtocol;
import dev.reasonix.mygo.protocol.PrimaryActionPhase;
import dev.reasonix.mygo.protocol.PrimaryMiningEndReason;
import dev.reasonix.mygo.protocol.PrimaryMiningLease;
import dev.reasonix.mygo.protocol.ProtocolCapabilities;
import dev.reasonix.mygo.protocol.RuntimeMode;
import dev.reasonix.mygo.protocol.payload.PrimaryActionAttemptC2S;
import dev.reasonix.mygo.protocol.payload.PrimaryActionResultS2C;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static dev.reasonix.mygo.protocol.server.MyGoServerPrimaryActionRuntime.RawMiningDisposition.ALLOW;
import static dev.reasonix.mygo.protocol.server.MyGoServerPrimaryActionRuntime.RawMiningDisposition.CANCEL_DELAYED;
import static dev.reasonix.mygo.protocol.server.MyGoServerPrimaryActionRuntime.RawMiningDisposition.DENY;
import static dev.reasonix.mygo.protocol.server.MyGoServerPrimaryActionRuntime.RawMiningDisposition.PASS_THROUGH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MyGoServerPrimaryActionRuntimeTest {
	@Test
	void eligibilityRequiresTheCompletePrimaryBundle() {
		ConnectionSession complete = fullConnection(ProtocolCapabilities.of(
				ActionCapability.PRIMARY_ATTACK,
				ActionCapability.MINING,
				ActionCapability.MINING_PIPELINE,
				ActionCapability.ACTION_AUTHORITY_SYNC
		));
		ServerAccuracySession accuracy = new ServerAccuracySession(complete);

		assertTrue(MyGoServerPrimaryActionRuntime.authoritativeRouteNegotiated(complete));
		assertTrue(MyGoServerPrimaryActionRuntime.eligible(complete, accuracy));
		assertFalse(MyGoServerPrimaryActionRuntime.authoritativeRouteNegotiated(
				fullConnection(ProtocolCapabilities.of(
						ActionCapability.PRIMARY_ATTACK,
						ActionCapability.ACTION_AUTHORITY_SYNC
				))
		));
		assertFalse(MyGoServerPrimaryActionRuntime.authoritativeRouteNegotiated(
				fullConnection(ProtocolCapabilities.of(
						ActionCapability.PRIMARY_ATTACK,
						ActionCapability.MINING,
						ActionCapability.ACTION_AUTHORITY_SYNC
				))
		));
		assertFalse(MyGoServerPrimaryActionRuntime.authoritativeRouteNegotiated(
				visualConnection(complete.negotiatedCapabilities())
		));
		assertFalse(MyGoServerPrimaryActionRuntime.eligible(complete, null));
	}

	@Test
	void admissionFailuresMapToStableSettlementFamilies() {
		assertEquals(
				ActionSettlementOutcome.REJECTED_AUTHORITY,
				MyGoServerPrimaryActionRuntime.admissionOutcome(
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
					MyGoServerPrimaryActionRuntime.admissionOutcome(status)
			);
		}
		assertThrows(IllegalArgumentException.class,
				() -> MyGoServerPrimaryActionRuntime.admissionOutcome(
						ActionAdmissionStatus.ACCEPT_NEW
				));
	}

	@Test
	void replayReturnsCachedBusyEvenAfterThePredecessorEnds() {
		ServerAccuracySession accuracy = accuracySession();
		consumePrimaryAction(accuracy, 0L);
		ServerPrimaryActionSession actions = new ServerPrimaryActionSession();
		ServerMiningPredecessorState predecessors = new ServerMiningPredecessorState();
		predecessors.rememberMining(0L, 7L, 3L);
		PrimaryActionAttemptC2S request = pipelineRequest(1L, 0L);
		int[] beforeGateCalls = {0};

		MyGoServerPrimaryActionRuntime.AttemptRoute busy =
				MyGoServerPrimaryActionRuntime.admitAttempt(
						accuracy, actions, predecessors, request, 100L,
						() -> beforeGateCalls[0]++
				);

		assertNull(busy.acceptedToken());
		assertEquals(
				ActionSettlementOutcome.REJECTED_PREDECESSOR_BUSY,
				busy.terminalResult().outcome()
		);
		assertFalse(busy.terminalResult().replayed());
		assertEquals(2L, accuracy.nextExpectedActionId());
		assertEquals(1, beforeGateCalls[0]);
		assertTrue(predecessors.recordEnd(
				0L, 7L, 3L, PrimaryMiningEndReason.BROKEN, 100L, 0
		));

		MyGoServerPrimaryActionRuntime.AttemptRoute replay =
				MyGoServerPrimaryActionRuntime.admitAttempt(
						accuracy, actions, predecessors, request, 101L,
						() -> beforeGateCalls[0]++
				);

		assertEquals(
				ActionSettlementOutcome.REJECTED_PREDECESSOR_BUSY,
				replay.terminalResult().outcome()
		);
		assertTrue(replay.terminalResult().replayed());
		assertEquals(2L, accuracy.nextExpectedActionId());
		assertEquals(1, beforeGateCalls[0], "replay must return before the END hook or gate");
	}

	@Test
	void busyRetryAndMismatchConsumeSequenceAndCacheTerminalResults() {
		assertPredecessorRejectionConsumesAndCaches(
				ActionSettlementOutcome.REJECTED_PREDECESSOR_BUSY,
				(state, tick) -> {
				}
		);
		assertPredecessorRejectionConsumesAndCaches(
				ActionSettlementOutcome.REJECTED_PREDECESSOR_RETRY,
				(state, tick) -> assertTrue(state.recordEnd(
						0L, 7L, 3L, PrimaryMiningEndReason.TARGET_LOST, tick, 1
				))
		);
		assertPredecessorRejectionConsumesAndCaches(
				ActionSettlementOutcome.REJECTED_PREDECESSOR_MISMATCH,
				(state, tick) -> state.clear()
		);
	}

	@Test
	void brokenEndHookRunsBeforeClaimAndPendingPermitInstallation() {
		ServerAccuracySession accuracy = accuracySession();
		consumePrimaryAction(accuracy, 0L);
		ServerPrimaryActionSession actions = new ServerPrimaryActionSession();
		ServerMiningPredecessorState predecessors = new ServerMiningPredecessorState();
		predecessors.rememberMining(0L, 7L, 3L);
		PrimaryActionAttemptC2S request = pipelineRequest(1L, 0L);
		List<String> order = new ArrayList<>();

		MyGoServerPrimaryActionRuntime.AttemptRoute route =
				MyGoServerPrimaryActionRuntime.admitAttempt(
						accuracy,
						actions,
						predecessors,
						request,
						200L,
						() -> {
							order.add("END");
							assertTrue(predecessors.recordEnd(
									0L, 7L, 3L,
									PrimaryMiningEndReason.BROKEN, 200L, 0
							));
						}
				);

		assertNotNull(route.acceptedToken());
		assertNull(route.terminalResult());
		PrimaryMiningLease permit = actions.rememberPending(
				request, blockResult(request)
		);
		order.add("PERMIT");
		predecessors.rememberMining(
				permit.token().actionId(),
				permit.token().configRevision(),
				permit.token().authorityEpoch()
		);

		assertEquals(List.of("END", "PERMIT"), order);
		assertEquals(permit, actions.pendingMining().orElseThrow());
		assertEquals(ALLOW, disposition(
				actions,
				vanilla(false, BlockPos.ZERO, false, BlockPos.ZERO),
				ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
				blockPos(permit),
				Direction.NORTH
		));
	}

	@Test
	void onlyAnExactActivePredecessorThatIsAlreadyAirEndsBeforeTheGate() {
		PrimaryActionAttemptC2S predecessorRequest = pipelineRequest(
				0L, PrimaryActionAttemptC2S.NO_PREDECESSOR
		);
		PrimaryMiningLease predecessor = PrimaryMiningLease.from(
				predecessorRequest, blockResult(predecessorRequest)
		);
		PrimaryActionAttemptC2S successor = pipelineRequest(1L, 0L);

		assertTrue(MyGoServerPrimaryActionRuntime.shouldEndBeforePredecessorGate(
				predecessor, successor, true
		));
		assertFalse(MyGoServerPrimaryActionRuntime.shouldEndBeforePredecessorGate(
				predecessor, successor, false
		));
		assertFalse(MyGoServerPrimaryActionRuntime.shouldEndBeforePredecessorGate(
				predecessor, pipelineRequest(2L, 1L), true
		));
	}

	@Test
	void ordinaryAttemptSkipsThePredecessorHookAndKeepsExistingAdmission() {
		ServerAccuracySession accuracy = accuracySession();
		ServerPrimaryActionSession actions = new ServerPrimaryActionSession();
		ServerMiningPredecessorState predecessors = new ServerMiningPredecessorState();
		int[] beforeGateCalls = {0};

		MyGoServerPrimaryActionRuntime.AttemptRoute route =
				MyGoServerPrimaryActionRuntime.admitAttempt(
						accuracy,
						actions,
						predecessors,
						pipelineRequest(0L, PrimaryActionAttemptC2S.NO_PREDECESSOR),
						50L,
						() -> beforeGateCalls[0]++
				);

		assertNotNull(route.acceptedToken());
		assertNull(route.terminalResult());
		assertEquals(0, beforeGateCalls[0]);
		assertEquals(1L, accuracy.nextExpectedActionId());
	}

	@Test
	void ownedLeaseNeverFallsThroughWhenTheCurrentToolBecomesUnsupported() {
		assertFalse(MyGoServerPrimaryActionRuntime.ownsRawMiningRoute(
				false, true, true
		));
		assertFalse(MyGoServerPrimaryActionRuntime.ownsRawMiningRoute(
				true, false, false
		));
		assertTrue(MyGoServerPrimaryActionRuntime.ownsRawMiningRoute(
				true, false, true
		));
		assertTrue(MyGoServerPrimaryActionRuntime.ownsRawMiningRoute(
				true, true, false
		));
	}

	@Test
	void rawAttackAndStabOnlyWaitForAnActuallyActiveMiningLease() {
		assertFalse(MyGoServerPrimaryActionRuntime.ownsRawAttackRoute(
				false, true, true
		));
		assertFalse(MyGoServerPrimaryActionRuntime.ownsRawAttackRoute(
				true, false, false
		));
		assertTrue(MyGoServerPrimaryActionRuntime.ownsRawAttackRoute(
				true, true, false
		));
		assertTrue(MyGoServerPrimaryActionRuntime.ownsRawAttackRoute(
				true, false, true
		));
	}

	@Test
	void pendingLeaseAllowsOnlyExactStartAndPositionOnlyAbort() {
		ServerPrimaryActionSession actions = new ServerPrimaryActionSession();
		PrimaryActionAttemptC2S request = request();
		PrimaryMiningLease lease = actions.rememberPending(request, blockResult(request));
		BlockPos target = blockPos(lease);
		MyGoServerPrimaryActionRuntime.VanillaMiningView idle = vanilla(
				false, BlockPos.ZERO, false, BlockPos.ZERO
		);

		assertEquals(ALLOW, disposition(
				actions, idle, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
				target, Direction.NORTH
		));
		assertEquals(DENY, disposition(
				actions, idle, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
				target, Direction.SOUTH
		));
		assertEquals(DENY, disposition(
				actions, idle, ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK,
				target, Direction.NORTH
		));
		assertEquals(ALLOW, disposition(
				actions, idle, ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,
				target, Direction.DOWN
		));
		assertEquals(DENY, disposition(
				actions, idle, ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,
				target.east(), Direction.DOWN
		));
	}

	@Test
	void activeLeaseAllowsOneLiveStopOrAbortButNoSecondStart() {
		ServerPrimaryActionSession actions = new ServerPrimaryActionSession();
		PrimaryActionAttemptC2S request = request();
		PrimaryMiningLease lease = actions.rememberPending(request, blockResult(request));
		assertTrue(actions.activate(lease));
		BlockPos target = blockPos(lease);
		MyGoServerPrimaryActionRuntime.VanillaMiningView active = vanilla(
				true, target, false, BlockPos.ZERO
		);

		assertEquals(DENY, disposition(
				actions, active, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
				target, Direction.NORTH
		));
		assertEquals(ALLOW, disposition(
				actions, active, ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK,
				target, Direction.SOUTH
		));
		assertEquals(ALLOW, disposition(
				actions, active, ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,
				target, Direction.DOWN
		));

		MyGoServerPrimaryActionRuntime.VanillaMiningView delayed = vanilla(
				false, target, true, target
		);
		assertEquals(DENY, disposition(
				actions, delayed, ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK,
				target, Direction.NORTH
		));
		assertEquals(CANCEL_DELAYED, disposition(
				actions, delayed, ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,
				target, Direction.DOWN
		));
		assertEquals(PASS_THROUGH, disposition(
				actions, delayed, ServerboundPlayerActionPacket.Action.DROP_ITEM,
				target, Direction.DOWN
		));
	}

	@Test
	void unownedVanillaMiningCanOnlyFinishOrCancelItsExactExistingTarget() {
		BlockPos target = new BlockPos(4, 5, 6);
		MyGoServerPrimaryActionRuntime.VanillaMiningView active = vanilla(
				true, target, false, BlockPos.ZERO
		);
		assertEquals(DENY, MyGoServerPrimaryActionRuntime.unownedRawMiningDisposition(
				active,
				ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
				target
		));
		assertEquals(PASS_THROUGH,
				MyGoServerPrimaryActionRuntime.unownedRawMiningDisposition(
						active,
						ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK,
						target
				));
		assertEquals(DENY, MyGoServerPrimaryActionRuntime.unownedRawMiningDisposition(
				active,
				ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,
				target.east()
		));

		MyGoServerPrimaryActionRuntime.VanillaMiningView delayed = vanilla(
				false, target, true, target
		);
		assertEquals(CANCEL_DELAYED,
				MyGoServerPrimaryActionRuntime.unownedRawMiningDisposition(
						delayed,
						ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,
						target
				));
	}

	@Test
	void lockedViewRequiresExactOrdinaryBlockInsideTheRegion() {
		ServerPrimaryActionSession actions = new ServerPrimaryActionSession();
		PrimaryActionAttemptC2S request = request();
		PrimaryMiningLease lease = actions.rememberPending(request, blockResult(request));
		assertTrue(MyGoServerPrimaryActionRuntime.matchesLockedBlockFingerprint(
				lease,
				AimProbeHit.block(
						4, 5, 6, AimProbeFace.SOUTH, 4.5, 5.5, 7.0,
						AimProbeRegionStatus.ACCEPTED
				)
		));
		assertFalse(MyGoServerPrimaryActionRuntime.matchesLockedBlockFingerprint(
				lease,
				AimProbeHit.block(
						4, 5, 6, AimProbeFace.NORTH, 4.5, 5.5, 6.0,
						AimProbeRegionStatus.OUTSIDE
				)
		));
		assertFalse(MyGoServerPrimaryActionRuntime.matchesLockedBlockFingerprint(
				lease,
				AimProbeHit.worldBorder(
						4, 5, 6, AimProbeFace.NORTH, 4.5, 5.5, 6.0
				)
		));
	}

	@Test
	void onlyARealTransitionToAirMayLeaveVanillaDestroyStateUncancelled() {
		assertFalse(MyGoServerPrimaryActionRuntime.shouldCancelVanillaForEnd(
				PrimaryMiningEndReason.BROKEN,
				true
		));
		assertTrue(MyGoServerPrimaryActionRuntime.shouldCancelVanillaForEnd(
				PrimaryMiningEndReason.BROKEN,
				false
		));
		assertTrue(MyGoServerPrimaryActionRuntime.shouldCancelVanillaForEnd(
				PrimaryMiningEndReason.TARGET_LOST,
				true
		));
	}

	private static MyGoServerPrimaryActionRuntime.RawMiningDisposition disposition(
			ServerPrimaryActionSession actions,
			MyGoServerPrimaryActionRuntime.VanillaMiningView vanilla,
			ServerboundPlayerActionPacket.Action action,
			BlockPos position,
			Direction direction
	) {
		return MyGoServerPrimaryActionRuntime.rawMiningDisposition(
				actions, vanilla, action, position, direction
		);
	}

	private static MyGoServerPrimaryActionRuntime.VanillaMiningView vanilla(
			boolean destroying,
			BlockPos destroyPosition,
			boolean delayed,
			BlockPos delayedPosition
	) {
		return new MyGoServerPrimaryActionRuntime.VanillaMiningView(
				destroying, destroyPosition, delayed, delayedPosition
		);
	}

	private static void assertPredecessorRejectionConsumesAndCaches(
			ActionSettlementOutcome expected,
			PredecessorSetup setup
	) {
		ServerAccuracySession accuracy = accuracySession();
		consumePrimaryAction(accuracy, 0L);
		ServerPrimaryActionSession actions = new ServerPrimaryActionSession();
		ServerMiningPredecessorState predecessors = new ServerMiningPredecessorState();
		predecessors.rememberMining(0L, 7L, 3L);
		setup.apply(predecessors, 100L);
		PrimaryActionAttemptC2S request = pipelineRequest(1L, 0L);

		MyGoServerPrimaryActionRuntime.AttemptRoute route =
				MyGoServerPrimaryActionRuntime.admitAttempt(
						accuracy, actions, predecessors, request, 100L, () -> {
						}
				);

		assertNull(route.acceptedToken());
		assertEquals(expected, route.terminalResult().outcome());
		assertEquals(2L, accuracy.nextExpectedActionId());
		assertEquals(
				route.terminalResult(),
				actions.cached(request).orElseThrow()
		);
	}

	private static ServerAccuracySession accuracySession() {
		return new ServerAccuracySession(fullConnection(ProtocolCapabilities.of(
				ActionCapability.PRIMARY_ATTACK,
				ActionCapability.MINING,
				ActionCapability.MINING_PIPELINE,
				ActionCapability.ACTION_AUTHORITY_SYNC
		)));
	}

	private static void consumePrimaryAction(
			ServerAccuracySession accuracy,
			long actionId
	) {
		assertEquals(
				ActionAdmissionStatus.ACCEPT_NEW,
				accuracy.admitAction(new AimToken(
						1234L,
						actionId,
						5L,
						ActionKind.PRIMARY_ACTION,
						7L,
						3L
				)).status()
		);
	}

	private static PrimaryActionAttemptC2S pipelineRequest(
			long actionId,
			long predecessorActionId
	) {
		return new PrimaryActionAttemptC2S(
				1234L,
				actionId,
				predecessorActionId,
				5L,
				7L,
				3L,
				PrimaryActionPhase.HELD_MINING_ATTEMPT,
				0.0F,
				0.0F
		);
	}

	private static PrimaryActionAttemptC2S request() {
		return new PrimaryActionAttemptC2S(
				99L, 0L, 5L, 7L, 3L,
				PrimaryActionPhase.INITIAL_CLICK, 0.0F, 0.0F
		);
	}

	@FunctionalInterface
	private interface PredecessorSetup {
		void apply(ServerMiningPredecessorState state, long currentTick);
	}

	private static PrimaryActionResultS2C blockResult(
			PrimaryActionAttemptC2S request
	) {
		return new PrimaryActionResultS2C(
				request.actionId(), request.moveSeq(), request.configRevision(),
				request.authorityEpoch(), ActionSettlementOutcome.AIM_ACCEPTED,
				false, request.actionId() + 1L, ActionExecutionBranch.BLOCK,
				0.2, 0.1, 0.0, 0.0, 0.0, 1.0,
				AimProbeHit.block(
						4, 5, 6, AimProbeFace.NORTH, 4.5, 5.5, 6.0,
						AimProbeRegionStatus.ACCEPTED
				)
		);
	}

	private static BlockPos blockPos(PrimaryMiningLease lease) {
		return new BlockPos(lease.blockX(), lease.blockY(), lease.blockZ());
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
