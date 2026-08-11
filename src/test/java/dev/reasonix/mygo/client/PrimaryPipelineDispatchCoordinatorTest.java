package dev.reasonix.mygo.client;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class PrimaryPipelineDispatchCoordinatorTest {
	@Test
	void successfulPredictionPreservesNetworkBeforeVanillaStartOrder() {
		FakePort port = new FakePort();

		PrimaryPipelineDispatchCoordinator.Result<Integer, String, String> result =
				PrimaryPipelineDispatchCoordinator.dispatch(port);

		assertEquals(PrimaryPipelineDispatchCoordinator.Status.STARTED, result.status());
		assertEquals(List.of(
				"reserve", "build", "predict", "sync", "remember",
				"send", "mark-sent", "commit", "start"
		), port.events);
	}

	@Test
	void sendFailureForgetsRequestAndCancelsReservationWithoutStarting() {
		FakePort port = new FakePort();
		port.failAt = "send";

		PrimaryPipelineDispatchCoordinator.Result<Integer, String, String> result =
				PrimaryPipelineDispatchCoordinator.dispatch(port);

		assertEquals(PrimaryPipelineDispatchCoordinator.Status.NOT_SENT, result.status());
		assertEquals(List.of(
				"reserve", "build", "predict", "sync", "remember",
				"send", "forget", "cancel"
		), port.events);
	}

	@Test
	void sentAttemptNeverRollsBackWhenCommitInvariantFails() {
		FakePort port = new FakePort();
		port.failAt = "commit";

		PrimaryPipelineDispatchCoordinator.Result<Integer, String, String> result =
				PrimaryPipelineDispatchCoordinator.dispatch(port);

		assertEquals(PrimaryPipelineDispatchCoordinator.Status.SENT_UNSYNCED, result.status());
		assertEquals(List.of(
				"reserve", "build", "predict", "sync", "remember",
				"send", "mark-sent", "commit", "unsynced"
		), port.events);
	}

	@Test
	void postSendBookkeepingFailureNeverRollsBackOrStartsPrediction() {
		FakePort port = new FakePort();
		port.failAt = "mark-sent";

		PrimaryPipelineDispatchCoordinator.Result<Integer, String, String> result =
				PrimaryPipelineDispatchCoordinator.dispatch(port);

		assertEquals(PrimaryPipelineDispatchCoordinator.Status.SENT_UNSYNCED, result.status());
		assertEquals(List.of(
				"reserve", "build", "predict", "sync", "remember",
				"send", "mark-sent", "unsynced"
		), port.events);
	}

	@Test
	void localStartFailureAbortsOnceButKeepsSentIdentity() {
		FakePort port = new FakePort();
		port.startSucceeds = false;

		PrimaryPipelineDispatchCoordinator.Result<Integer, String, String> result =
				PrimaryPipelineDispatchCoordinator.dispatch(port);

		assertEquals(PrimaryPipelineDispatchCoordinator.Status.START_REJECTED, result.status());
		assertEquals(List.of(
				"reserve", "build", "predict", "sync", "remember",
				"send", "mark-sent", "commit", "start", "abort"
		), port.events);
	}

	@Test
	void missingBlockPredictionCancelsReservationWithoutSendingOrCommitting() {
		FakePort port = new FakePort();
		port.prediction = Optional.empty();

		PrimaryPipelineDispatchCoordinator.Result<Integer, String, String> result =
				PrimaryPipelineDispatchCoordinator.dispatch(port);

		assertEquals(PrimaryPipelineDispatchCoordinator.Status.NOT_SENT, result.status());
		assertEquals(List.of(
				"reserve", "build", "predict", "cancel"
		), port.events);
	}

	private static final class FakePort implements
			PrimaryPipelineDispatchCoordinator.Port<Integer, String, String> {
		private final List<String> events = new ArrayList<>();
		private Optional<String> prediction = Optional.of("block");
		private String failAt;
		private boolean startSucceeds = true;

		@Override
		public Optional<Integer> reserve() {
			event("reserve");
			return Optional.of(7);
		}

		@Override
		public String build(Integer token) {
			event("build");
			return "request-" + token;
		}

		@Override
		public Optional<String> predict(Integer token, String request) {
			event("predict");
			return prediction;
		}

		@Override
		public void synchronizeCarriedItem() {
			event("sync");
		}

		@Override
		public void remember(String request) {
			event("remember");
		}

		@Override
		public void send(String request) {
			event("send");
		}

		@Override
		public void markSent(String request) {
			event("mark-sent");
		}

		@Override
		public void commit(Integer token) {
			event("commit");
		}

		@Override
		public boolean start(String predicted) {
			event("start");
			return startSucceeds;
		}

		@Override
		public void abort(String predicted) {
			event("abort");
		}

		@Override
		public void forget(String request) {
			event("forget");
		}

		@Override
		public void cancelReservation(Integer token) {
			event("cancel");
		}

		@Override
		public void markUnsynced(String request) {
			event("unsynced");
		}

		private void event(String name) {
			events.add(name);
			if (name.equals(failAt)) {
				throw new IllegalStateException(name);
			}
		}
	}
}
