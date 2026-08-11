package dev.reasonix.mygo.client.protocol;

import java.util.Objects;
import java.util.function.LongConsumer;

/** One explicit roster for every client protocol-owned transient subsystem. */
final class ClientProtocolLifecycle {
	private final Participant sound;
	private final Participant aimProbes;
	private final Participant dispatcher;
	private final Participant secondary;
	private final Participant primary;
	private final Participant release;
	private final Participant feedback;

	ClientProtocolLifecycle(
			Participant sound,
			Participant aimProbes,
			Participant dispatcher,
			Participant secondary,
			Participant primary,
			Participant release,
			Participant feedback
	) {
		this.sound = Objects.requireNonNull(sound, "sound");
		this.aimProbes = Objects.requireNonNull(aimProbes, "aimProbes");
		this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
		this.secondary = Objects.requireNonNull(secondary, "secondary");
		this.primary = Objects.requireNonNull(primary, "primary");
		this.release = Objects.requireNonNull(release, "release");
		this.feedback = Objects.requireNonNull(feedback, "feedback");
	}

	void clearForAuthorityBoundary(long authorityEpoch) {
		sound.clearForAuthorityBoundary(authorityEpoch);
		aimProbes.clearForAuthorityBoundary(authorityEpoch);
		dispatcher.clearForAuthorityBoundary(authorityEpoch);
		secondary.clearForAuthorityBoundary(authorityEpoch);
		primary.clearForAuthorityBoundary(authorityEpoch);
		release.clearForAuthorityBoundary(authorityEpoch);
		feedback.clearForAuthorityBoundary(authorityEpoch);
	}

	void resetForSession() {
		sound.resetForSession();
		aimProbes.resetForSession();
		dispatcher.resetForSession();
		secondary.resetForSession();
		primary.resetForSession();
		release.resetForSession();
		feedback.resetForSession();
	}

	void startAcceptedSession(long authorityEpoch) {
		resetForSession();
		clearForAuthorityBoundary(authorityEpoch);
	}

	record Participant(
			LongConsumer authorityBoundary,
			Runnable sessionReset
	) {
		Participant {
			Objects.requireNonNull(authorityBoundary, "authorityBoundary");
			Objects.requireNonNull(sessionReset, "sessionReset");
		}

		static Participant withoutEpoch(
				Runnable authorityBoundary,
				Runnable sessionReset
		) {
			Objects.requireNonNull(authorityBoundary, "authorityBoundary");
			return new Participant(ignored -> authorityBoundary.run(), sessionReset);
		}

		void clearForAuthorityBoundary(long authorityEpoch) {
			authorityBoundary.accept(authorityEpoch);
		}

		void resetForSession() {
			sessionReset.run();
		}
	}
}
