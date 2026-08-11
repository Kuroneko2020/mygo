package dev.reasonix.mygo.client.feedback;

import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.config.ClientAppearanceConfig;
import dev.reasonix.mygo.protocol.ActionCapability;

import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * Narrow protocol-independent receiver for an already classified authoritative
 * action result. The networking layer remains responsible for mapping wire
 * outcomes to {@link MarkerKind} or choosing not to call this controller.
 */
public final class ClientActionFeedbackController {
	private final ClientRuntimeState runtime;
	private final ClientActionFeedbackState feedback;
	private final ClientCrosshairPulseState pulse;
	private final LongSupplier monotonicNanos;

	public ClientActionFeedbackController(
			ClientRuntimeState runtime,
			ClientActionFeedbackState feedback
	) {
		this(runtime, feedback, new ClientCrosshairPulseState(), System::nanoTime);
	}

	public ClientActionFeedbackController(
			ClientRuntimeState runtime,
			ClientActionFeedbackState feedback,
			ClientCrosshairPulseState pulse
	) {
		this(runtime, feedback, pulse, System::nanoTime);
	}

	ClientActionFeedbackController(
			ClientRuntimeState runtime,
			ClientActionFeedbackState feedback,
			LongSupplier monotonicNanos
	) {
		this(runtime, feedback, new ClientCrosshairPulseState(), monotonicNanos);
	}

	ClientActionFeedbackController(
			ClientRuntimeState runtime,
			ClientActionFeedbackState feedback,
			ClientCrosshairPulseState pulse,
			LongSupplier monotonicNanos
	) {
		this.runtime = Objects.requireNonNull(runtime, "runtime");
		this.feedback = Objects.requireNonNull(feedback, "feedback");
		this.pulse = Objects.requireNonNull(pulse, "pulse");
		this.monotonicNanos = Objects.requireNonNull(monotonicNanos, "monotonicNanos");
	}

	public boolean acceptAuthoritative(
			long authorityEpoch,
			long actionId,
			MarkerKind kind,
			double offsetX,
			double offsetY
	) {
		Objects.requireNonNull(kind, "kind");
		ClientRuntimeState.View view = runtime.view();
		ClientRuntimeState.Snapshot snapshot = view.snapshot();
		ClientAppearanceConfig appearance = view.appearance();
		if (snapshot.authorityEpoch() != authorityEpoch
				|| !snapshot.authorityReady()
				|| !snapshot.fullCapability(ActionCapability.ACTION_MARKER)) {
			return false;
		}
		long nowNanos = monotonicNanos.getAsLong();
		pulse.accept(authorityEpoch, actionId, nowNanos);
		if (!appearance.appearanceEnabled() || !appearance.actionMarkerEnabled()) {
			return false;
		}
		return feedback.accept(
				authorityEpoch,
				actionId,
				kind,
				offsetX,
				offsetY,
				appearance.actionMarkerDurationSeconds(),
				nowNanos
		);
	}

	public void clearForAuthorityBoundary(long authorityEpoch) {
		pulse.clearForAuthorityBoundary(authorityEpoch);
		feedback.clearForAuthorityBoundary(authorityEpoch);
	}

	public void resetForSession() {
		pulse.resetForSession();
		feedback.resetForSession();
	}
}
