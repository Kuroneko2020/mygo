package dev.reasonix.mygo.client;

import java.util.Objects;
import java.util.Optional;

/**
 * Orders one speculative mining request without depending on Minecraft types.
 * Once {@link Port#send(Object)} returns, the token is considered on the wire
 * and must never be rolled back or reused.
 */
final class PrimaryPipelineDispatchCoordinator {
	private PrimaryPipelineDispatchCoordinator() {
	}

	static <TToken, TRequest, TPrediction> Result<TToken, TRequest, TPrediction> dispatch(
			Port<TToken, TRequest, TPrediction> port
	) {
		Objects.requireNonNull(port, "port");
		TToken token = null;
		TRequest request = null;
		Optional<TPrediction> prediction = Optional.empty();
		boolean remembered = false;

		try {
			token = port.reserve().orElse(null);
			if (token == null) {
				return new Result<>(Status.NOT_SENT, null, null, null, null);
			}
			request = Objects.requireNonNull(port.build(token), "request");
			prediction = Objects.requireNonNull(
					port.predict(token, request),
					"prediction"
			);
			if (prediction.isEmpty()) {
				cleanupBeforeSend(port, token, null, false);
				return new Result<>(Status.NOT_SENT, token, request, null, null);
			}
			port.synchronizeCarriedItem();
			port.remember(request);
			remembered = true;
		} catch (RuntimeException failure) {
			cleanupBeforeSend(port, token, request, remembered);
			return new Result<>(Status.NOT_SENT, token, request, null, failure);
		}

		try {
			port.send(request);
		} catch (RuntimeException failure) {
			cleanupBeforeSend(port, token, request, remembered);
			return new Result<>(Status.NOT_SENT, token, request, null, failure);
		}

		try {
			port.markSent(request);
			port.commit(token);
		} catch (RuntimeException failure) {
			try {
				port.markUnsynced(request);
			} catch (RuntimeException ignored) {
				failure.addSuppressed(ignored);
			}
			return new Result<>(
					Status.SENT_UNSYNCED,
					token,
					request,
					prediction.orElse(null),
					failure
			);
		}

		TPrediction predicted = prediction.orElseThrow();
		boolean started;
		try {
			started = port.start(predicted);
		} catch (RuntimeException failure) {
			abortAfterFailedStart(port, predicted, failure);
			return new Result<>(Status.START_REJECTED, token, request, predicted, failure);
		}
		if (started) {
			return new Result<>(Status.STARTED, token, request, predicted, null);
		}
		RuntimeException abortFailure = null;
		try {
			port.abort(predicted);
		} catch (RuntimeException failure) {
			abortFailure = failure;
		}
		return new Result<>(Status.START_REJECTED, token, request, predicted, abortFailure);
	}

	private static <TToken, TRequest, TPrediction> void abortAfterFailedStart(
			Port<TToken, TRequest, TPrediction> port,
			TPrediction predicted,
			RuntimeException failure
	) {
		try {
			port.abort(predicted);
		} catch (RuntimeException ignored) {
			failure.addSuppressed(ignored);
		}
	}

	private static <TToken, TRequest, TPrediction> void cleanupBeforeSend(
			Port<TToken, TRequest, TPrediction> port,
			TToken token,
			TRequest request,
			boolean remembered
	) {
		if (remembered && request != null) {
			try {
				port.forget(request);
			} catch (RuntimeException ignored) {
				// Best-effort local cleanup; the request never completed send.
			}
		}
		if (token != null) {
			try {
				port.cancelReservation(token);
			} catch (RuntimeException ignored) {
				// The caller remains fail-closed if reservation cleanup itself fails.
			}
		}
	}

	enum Status {
		NOT_SENT,
		SENT,
		SENT_UNSYNCED,
		STARTED,
		START_REJECTED
	}

	record Result<TToken, TRequest, TPrediction>(
			Status status,
			TToken token,
			TRequest request,
			TPrediction prediction,
			RuntimeException failure
	) {
		Result {
			Objects.requireNonNull(status, "status");
		}
	}

	interface Port<TToken, TRequest, TPrediction> {
		Optional<TToken> reserve();

		TRequest build(TToken token);

		Optional<TPrediction> predict(TToken token, TRequest request);

		void synchronizeCarriedItem();

		void remember(TRequest request);

		void send(TRequest request);

		void markSent(TRequest request);

		void commit(TToken token);

		boolean start(TPrediction predicted);

		void abort(TPrediction predicted);

		void forget(TRequest request);

		void cancelReservation(TToken token);

		void markUnsynced(TRequest request);
	}
}
