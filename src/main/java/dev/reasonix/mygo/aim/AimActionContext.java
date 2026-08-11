package dev.reasonix.mygo.aim;

import dev.reasonix.mygo.accuracy.Direction3;
import dev.reasonix.mygo.protocol.AimToken;

import java.util.Objects;
import java.util.Optional;

/**
 * Internal synchronous hidden-aim scope. This is not a compatibility API.
 */
public final class AimActionContext {
	private static final ThreadLocal<Frame> TOP = new ThreadLocal<>();

	private final Object ownerIdentity;
	private final ResolvedAimOffset resolvedOffset;
	private final AimDirectionRotation rotation;
	private int projectileRotationCount;

	private AimActionContext(
			Object ownerIdentity,
			ResolvedAimOffset resolvedOffset,
			AimDirectionRotation rotation
	) {
		this.ownerIdentity = ownerIdentity;
		this.resolvedOffset = resolvedOffset;
		this.rotation = rotation;
	}

	public static Scope open(
			Object ownerIdentity,
			ResolvedAimOffset resolvedOffset,
			AimViewBasis authoritativeView
	) {
		Object checkedOwner = Objects.requireNonNull(ownerIdentity, "ownerIdentity");
		ResolvedAimOffset checkedOffset = Objects.requireNonNull(
				resolvedOffset,
				"resolvedOffset"
		);
		AimViewBasis checkedView = Objects.requireNonNull(
				authoritativeView,
				"authoritativeView"
		);
		AimDirectionRotation rotation = AimDirectionRotation.between(
				checkedView.forward(),
				checkedOffset.directionFor(checkedView)
		);
		AimActionContext context = new AimActionContext(
				checkedOwner,
				checkedOffset,
				rotation
		);
		Frame previous = TOP.get();
		ChainState chain = previous == null
				? new ChainState()
				: previous.chain;
		Frame frame = new Frame(context, previous, chain);
		TOP.set(frame);
		return new ScopeImpl(frame);
	}

	static Optional<AimActionContext> currentForOwner(Object candidateOwner) {
		if (candidateOwner == null) {
			return Optional.empty();
		}
		Frame current = TOP.get();
		if (current == null || current.context.ownerIdentity != candidateOwner) {
			return Optional.empty();
		}
		return Optional.of(current.context);
	}

	public static Direction3 rotateProjectileDirection(
			Object candidateOwner,
			Direction3 originalDirection
	) {
		Direction3 checkedDirection = Objects.requireNonNull(
				originalDirection,
				"originalDirection"
		);
		return currentForOwner(candidateOwner)
				.map(context -> context.rotateAndCountProjectile(checkedDirection))
				.orElse(checkedDirection);
	}

	AimToken token() {
		return resolvedOffset.token();
	}

	double sampledSlope() {
		return resolvedOffset.sampledSlope();
	}

	Direction3 hiddenDirection() {
		return rotation.hiddenDirection();
	}

	Direction3 rotateDirection(Direction3 originalDirection) {
		return rotation.apply(originalDirection);
	}

	private Direction3 rotateAndCountProjectile(Direction3 originalDirection) {
		Direction3 rotated = rotateDirection(originalDirection);
		projectileRotationCount++;
		return rotated;
	}

	public interface Scope extends AutoCloseable {
		int projectileRotationCount();

		@Override
		void close();
	}

	private record Frame(
			AimActionContext context,
			Frame previous,
			ChainState chain
	) {
	}

	private static final class ChainState {
		private boolean invalidated;
	}

	private static final class ScopeImpl implements Scope {
		private final Frame frame;
		private final Thread openingThread;
		private boolean closed;

		private ScopeImpl(Frame frame) {
			this.frame = frame;
			this.openingThread = Thread.currentThread();
		}

		@Override
		public synchronized int projectileRotationCount() {
			ensureCurrent("read projectile rotation count");
			return frame.context.projectileRotationCount;
		}

		@Override
		public synchronized void close() {
			if (Thread.currentThread() != openingThread) {
				throw new IllegalStateException(
						"AimActionContext scope must close on its opening thread"
				);
			}
			if (closed) {
				throw new IllegalStateException("AimActionContext scope is not current");
			}
			if (frame.chain.invalidated) {
				closed = true;
				throw new IllegalStateException("AimActionContext scope is not current");
			}
			Frame current = TOP.get();
			if (current != frame) {
				frame.chain.invalidated = true;
				if (current != null && current.chain == frame.chain) {
					TOP.remove();
				}
				closed = true;
				throw new IllegalStateException("AimActionContext scopes must close in LIFO order");
			}
			if (frame.previous == null) {
				TOP.remove();
			} else {
				TOP.set(frame.previous);
			}
			closed = true;
		}

		private void ensureCurrent(String operation) {
			if (Thread.currentThread() != openingThread) {
				throw new IllegalStateException(
						"AimActionContext scope must " + operation + " on its opening thread"
				);
			}
			if (closed || frame.chain.invalidated || TOP.get() != frame) {
				throw new IllegalStateException("AimActionContext scope is not current");
			}
		}
	}
}
