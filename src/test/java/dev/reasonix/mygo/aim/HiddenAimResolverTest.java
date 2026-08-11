package dev.reasonix.mygo.aim;

import dev.reasonix.mygo.accuracy.AccuracyComputation;
import dev.reasonix.mygo.accuracy.Direction3;
import dev.reasonix.mygo.accuracy.SpreadSample;
import dev.reasonix.mygo.protocol.AccuracySnapshot;
import dev.reasonix.mygo.protocol.ActionKind;
import dev.reasonix.mygo.protocol.AimToken;
import dev.reasonix.mygo.protocol.AimUnitSample;
import dev.reasonix.mygo.protocol.RecoveryMode;
import dev.reasonix.mygo.protocol.SupportKind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HiddenAimResolverTest {
	private static final double EPSILON = 1.0e-12;

	@Test
	void deterministicallyResolvesTokenAgainstItsBoundSnapshot() {
		AimToken token = token(8L, 2L, 3L);
		AccuracySnapshot snapshot = snapshot(8L, 2L, 3L, 0.25);

		ResolvedAimOffset first = HiddenAimResolver.resolve(token, snapshot, true);
		ResolvedAimOffset second = HiddenAimResolver.resolve(token, snapshot, true);
		AimUnitSample unitSample = token.unitSample();
		SpreadSample expected = SpreadSample.fromUnitSamples(
				unitSample.radius01(),
				unitSample.angle01(),
				0.25
		);

		assertEquals(first, second);
		assertEquals(token, first.token());
		assertEquals(0.25, first.sampledSlope(), EPSILON);
		assertEquals(expected, first.relativeOffset());
	}

	@Test
	void rejectsEveryTokenSnapshotIdentityMismatch() {
		AccuracySnapshot snapshot = snapshot(8L, 2L, 3L, 0.25);

		assertThrows(
				IllegalArgumentException.class,
				() -> HiddenAimResolver.resolve(token(9L, 2L, 3L), snapshot, true)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> HiddenAimResolver.resolve(token(8L, 4L, 3L), snapshot, true)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> HiddenAimResolver.resolve(token(8L, 2L, 4L), snapshot, true)
		);
	}

	@Test
	void randomizationDisabledAndZeroSlopeReturnTheExactCenter() {
		AimToken token = token(8L, 2L, 3L);
		AimViewBasis basis = AimViewBasis.fromMinecraftYawPitch(0.0, 0.0);
		ResolvedAimOffset disabled = HiddenAimResolver.resolve(
				token,
				snapshot(8L, 2L, 3L, 0.25),
				false
		);
		ResolvedAimOffset zeroSlope = HiddenAimResolver.resolve(
				token,
				snapshot(8L, 2L, 3L, 0.0),
				true
		);

		assertSame(SpreadSample.ZERO, disabled.relativeOffset());
		assertSame(SpreadSample.ZERO, zeroSlope.relativeOffset());
		assertEquals(basis.forward(), disabled.directionFor(basis));
	}

	@Test
	void actionTimeSlopeCanRefineAimWithoutChangingSnapshotIdentity() {
		AimToken token = token(8L, 2L, 3L);
		AccuracySnapshot snapshot = snapshot(8L, 2L, 3L, 0.25);
		ResolvedAimOffset resolved = HiddenAimResolver.resolve(
				token,
				snapshot,
				0.0,
				true
		);

		assertEquals(token, resolved.token());
		assertEquals(0.0, resolved.sampledSlope(), EPSILON);
		assertSame(SpreadSample.ZERO, resolved.relativeOffset());
		assertThrows(
				IllegalArgumentException.class,
				() -> HiddenAimResolver.resolve(token, snapshot, -0.01, true)
		);
	}

	@Test
	void lockedRelativeOffsetRotatesWithTheCurrentView() {
		AimToken token = token(8L, 2L, 3L);
		SpreadSample relative = new SpreadSample(0.2, 0.0);
		ResolvedAimOffset resolved = new ResolvedAimOffset(token, 0.2, relative);
		AimViewBasis south = AimViewBasis.fromMinecraftYawPitch(0.0, 0.0);
		AimViewBasis west = AimViewBasis.fromMinecraftYawPitch(90.0, 0.0);

		Direction3 southDirection = resolved.directionFor(south);
		Direction3 westDirection = resolved.directionFor(west);
		double inverseLength = 1.0 / Math.sqrt(1.0 + 0.2 * 0.2);

		assertDirection(
				southDirection,
				-0.2 * inverseLength,
				0.0,
				inverseLength
		);
		assertDirection(
				westDirection,
				-inverseLength,
				0.0,
				-0.2 * inverseLength
		);
		assertSame(relative, resolved.relativeOffset());

		AimPoint3 origin = new AimPoint3(10.0, 20.0, 30.0);
		AimRay ray = resolved.rayFrom(origin, west);
		assertEquals(origin, ray.origin());
		assertEquals(westDirection, ray.direction());
	}

	@Test
	void resolvedOffsetCannotEscapeItsSampledSlope() {
		AimToken token = token(8L, 2L, 3L);
		assertThrows(
				IllegalArgumentException.class,
				() -> new ResolvedAimOffset(token, -0.01, SpreadSample.ZERO)
		);
		assertThrows(
				IllegalArgumentException.class,
				() -> new ResolvedAimOffset(token, 0.1, new SpreadSample(0.2, 0.0))
		);
	}

	private static AimToken token(long moveSeq, long revision, long epoch) {
		return new AimToken(
				99L,
				4L,
				moveSeq,
				ActionKind.PRIMARY_ACTION,
				revision,
				epoch
		);
	}

	private static AccuracySnapshot snapshot(
			long moveSeq,
			long revision,
			long epoch,
			double totalSlope
	) {
		return new AccuracySnapshot(
				moveSeq,
				40L,
				revision,
				epoch,
				1,
				0.1,
				0.0,
				0.0,
				0.0,
				0.0,
				false,
				false,
				SupportKind.SOLID_GROUND,
				RecoveryMode.NATURAL,
				0.5,
				0.5,
				0.5,
				0.5,
				0.5,
				new AccuracyComputation(
						0.1,
						0.5,
						totalSlope,
						0.0,
						0.0,
						0.0,
						totalSlope,
						Math.atan(totalSlope)
				)
		);
	}

	private static void assertDirection(
			Direction3 actual,
			double expectedX,
			double expectedY,
			double expectedZ
	) {
		assertEquals(expectedX, actual.x(), EPSILON);
		assertEquals(expectedY, actual.y(), EPSILON);
		assertEquals(expectedZ, actual.z(), EPSILON);
		assertEquals(1.0, actual.length(), EPSILON);
	}
}
