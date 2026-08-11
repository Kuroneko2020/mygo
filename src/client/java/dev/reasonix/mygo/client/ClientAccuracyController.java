package dev.reasonix.mygo.client;

import dev.reasonix.mygo.accuracy.AccuracyComputation;
import dev.reasonix.mygo.accuracy.AccuracyMath;
import dev.reasonix.mygo.accuracy.AccuracyProfile;
import dev.reasonix.mygo.accuracy.AccuracyState;
import dev.reasonix.mygo.accuracy.AccuracyStateMachine;
import dev.reasonix.mygo.accuracy.AccuracyStateStep;
import dev.reasonix.mygo.accuracy.CounterStopDetection;
import dev.reasonix.mygo.accuracy.CounterStopDetector;
import dev.reasonix.mygo.protocol.RecoveryMode;
import dev.reasonix.mygo.support.EntitySupportClassifier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Objects;

public final class ClientAccuracyController {
	/**
	 * Vanilla 26.2 references measured in two independent client runs on
	 * 2026-08-06. Both HUD captures matched at the displayed five-decimal
	 * precision.
	 */
	static final double VANILLA_REFERENCE_SPEED = 0.28062;
	static final double VANILLA_JUMP_VERTICAL_REFERENCE = 0.42;
	static final double SECONDS_PER_TICK = 1.0 / 20.0;

	private AccuracyProfile profile;
	private final CounterStopDetector counterStopDetector = new CounterStopDetector();
	private LocalPlayer trackedPlayer;
	private Entity trackedCarrier;
	private AccuracyComputation computation = zeroComputation();
	private AccuracyState accuracyState = AccuracyState.EMPTY;
	private double verticalSpeed;
	private double rawAccuracyRatio;
	private double accuracyRatio;
	private double speedCurveScale;
	private double instantFloorScale;
	private double recoveryScale;
	private double counterInputDot;
	private double observedGroundPeakHorizontalSpeed;
	private double observedPositiveAirVerticalPeak;
	private boolean airborne;
	private boolean movingSlowly;
	private boolean counterStopping;
	private boolean sampleAvailable;

	public ClientAccuracyController(AccuracyProfile profile) {
		this.profile = Objects.requireNonNull(profile, "profile");
	}

	void tick(Minecraft client) {
		LocalPlayer player = client.player;

		if (player == null || client.level == null) {
			reset();
			return;
		}
		if (client.isPaused()) {
			sampleAvailable = false;
			counterStopping = false;
			counterStopDetector.reset();
			counterInputDot = 0.0;
			return;
		}
		Entity carrier = player.getRootVehicle();

		if (player != trackedPlayer || carrier != trackedCarrier) {
			trackedPlayer = player;
			trackedCarrier = carrier;
			verticalSpeed = 0.0;
			accuracyState = AccuracyState.EMPTY;
			rawAccuracyRatio = 0.0;
			accuracyRatio = 0.0;
			speedCurveScale = 0.0;
			instantFloorScale = 0.0;
			recoveryScale = 0.0;
			counterStopDetector.reset();
			counterInputDot = 0.0;
			airborne = ClientAirborneClassifier.isAirborne(player, carrier);
			movingSlowly = false;
			counterStopping = false;
			computation = AccuracyMath.compute(
					0.0,
					0.0,
					0.0,
					airborne,
					0.0,
					0.0,
					profile
			);
			accuracyState = new AccuracyState(0.0, computation.airStateSlope());
			sampleAvailable = false;
			return;
		}

		double velocityX = carrier.getX() - carrier.xOld;
		double velocityZ = carrier.getZ() - carrier.zOld;
		verticalSpeed = carrier.getY() - carrier.yOld;
		airborne = ClientAirborneClassifier.isAirborne(player, carrier);
		double yaw = Math.toRadians(player.getYRot());
		double cosine = Math.cos(yaw);
		double sine = Math.sin(yaw);
		double worldInputX = player.xxa * cosine - player.zza * sine;
		double worldInputZ = player.zza * cosine + player.xxa * sine;
		boolean counterSampleEligible = carrier == player
				&& !airborne
				&& !EntitySupportClassifier.hasHorizontalAxisCollision(
						player,
						worldInputX,
						worldInputZ
				);
		CounterStopDetection counterStop = counterStopDetector.update(
				velocityX,
				velocityZ,
				worldInputX,
				worldInputZ,
				counterSampleEligible,
				profile
		);
		counterInputDot = counterStop.inputDot();
		counterStopping = counterStop.active();
		movingSlowly = carrier == player && !airborne && player.isMovingSlowly();
		AccuracyStateStep stateStep = AccuracyStateMachine.step(
				accuracyState,
				velocityX,
				velocityZ,
				verticalSpeed,
				airborne,
				movingSlowly,
				counterStop.active() ? RecoveryMode.COUNTER_STOP : RecoveryMode.NATURAL,
				SECONDS_PER_TICK,
				profile
		);
		accuracyState = stateStep.state();
		rawAccuracyRatio = stateStep.rawAccuracyRatio();
		accuracyRatio = stateStep.accuracyRatio();
		speedCurveScale = stateStep.speedCurveScale();
		instantFloorScale = stateStep.instantFloorScale();
		recoveryScale = stateStep.state().recoveryScale();
		if (stateStep.counterStopSnap() || recoveryScale == 0.0) {
			counterStopDetector.acknowledgePrecisionSnap();
		}
		computation = stateStep.computation();
		recordCalibrationPeaks(player, carrier);
		sampleAvailable = true;
	}

	AccuracyComputation computation() {
		return computation;
	}

	AccuracyProfile profile() {
		return profile;
	}

	public void applyProfile(AccuracyProfile replacement) {
		Objects.requireNonNull(replacement, "replacement");
		if (!replacement.equals(profile)) {
			profile = replacement;
			reset();
		}
	}

	/** Starts a new connection/session even when its profile values are unchanged. */
	public void resetForSession(AccuracyProfile replacement) {
		profile = Objects.requireNonNull(replacement, "replacement");
		reset();
	}

	/** Drops prediction retained across a server authority discontinuity. */
	public void resetForAuthorityBoundary() {
		double groundPeak = observedGroundPeakHorizontalSpeed;
		double airPeak = observedPositiveAirVerticalPeak;
		reset();
		observedGroundPeakHorizontalSpeed = groundPeak;
		observedPositiveAirVerticalPeak = airPeak;
	}

	double verticalSpeed() {
		return verticalSpeed;
	}

	double rawAccuracyRatio() {
		return rawAccuracyRatio;
	}

	double accuracyRatio() {
		return accuracyRatio;
	}

	double speedCurveScale() {
		return speedCurveScale;
	}

	double instantFloorScale() {
		return instantFloorScale;
	}

	double recoveryScale() {
		return recoveryScale;
	}

	double counterInputDot() {
		return counterInputDot;
	}

	double observedGroundPeakHorizontalSpeed() {
		return observedGroundPeakHorizontalSpeed;
	}

	double observedPositiveAirVerticalPeak() {
		return observedPositiveAirVerticalPeak;
	}

	boolean airborne() {
		return airborne;
	}

	boolean movingSlowly() {
		return movingSlowly;
	}

	boolean counterStopping() {
		return counterStopping;
	}

	boolean sampleAvailable() {
		return sampleAvailable;
	}

	private void reset() {
		trackedPlayer = null;
		trackedCarrier = null;
		computation = zeroComputation();
		accuracyState = AccuracyState.EMPTY;
		verticalSpeed = 0.0;
		rawAccuracyRatio = 0.0;
		accuracyRatio = 0.0;
		speedCurveScale = 0.0;
		instantFloorScale = 0.0;
		recoveryScale = 0.0;
		counterStopDetector.reset();
		counterInputDot = 0.0;
		observedGroundPeakHorizontalSpeed = 0.0;
		observedPositiveAirVerticalPeak = 0.0;
		airborne = false;
		movingSlowly = false;
		counterStopping = false;
		sampleAvailable = false;
	}

	private void recordCalibrationPeaks(LocalPlayer player, Entity carrier) {
		if (carrier != player) {
			return;
		}
		if (!airborne) {
			observedGroundPeakHorizontalSpeed = Math.max(
					observedGroundPeakHorizontalSpeed,
					computation.horizontalSpeed()
			);
		} else if (verticalSpeed > 0.0) {
			observedPositiveAirVerticalPeak = Math.max(
					observedPositiveAirVerticalPeak,
					verticalSpeed
			);
		}
	}

	private static AccuracyComputation zeroComputation() {
		return new AccuracyComputation(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
	}
}
