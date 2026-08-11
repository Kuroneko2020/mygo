package dev.reasonix.mygo.accuracy;

/**
 * Pure Java implementation of the locked MyGO movement-accuracy formulas.
 */
public final class AccuracyMath {
	static final double AIR_STATE_EPSILON = 1.0e-9;
	static final double RECOVERY_SCALE_EPSILON = 1.0e-3;

	private AccuracyMath() {
	}

	public static double horizontalSpeed(double velocityX, double velocityZ) {
		requireFinite(velocityX, "velocityX");
		requireFinite(velocityZ, "velocityZ");
		return Math.hypot(velocityX, velocityZ);
	}

	/**
	 * Returns the current speed ratio, capped at the ground movement ceiling.
	 */
	public static double actualAccuracyRatio(double horizontalSpeed, AccuracyProfile profile) {
		requireNonNegativeFinite(horizontalSpeed, "horizontalSpeed");
		return Math.min(horizontalSpeed / profile.referenceSpeed(), profile.groundCapRatio());
	}

	/**
	 * Compatibility wrapper for callers that store the recovery state as an
	 * accuracy ratio. Recovery itself happens in movement-scale space so the
	 * precise speed threshold cannot cut the residual tail to zero.
	 */
	public static double updateAccuracyRatio(
			double previousAccuracyRatio,
			double actualAccuracyRatio,
			boolean counterStopping,
			double elapsedSeconds,
			AccuracyProfile profile
	) {
		requireNonNegativeFinite(previousAccuracyRatio, "previousAccuracyRatio");
		requireNonNegativeFinite(actualAccuracyRatio, "actualAccuracyRatio");
		requireNonNegativeFinite(elapsedSeconds, "elapsedSeconds");

		double cap = profile.groundCapRatio();
		double previous = Math.min(previousAccuracyRatio, cap);
		double target = Math.min(actualAccuracyRatio, cap);
		double targetScale = movementScaleFromAccuracyRatio(target, profile);
		double recoveryScale = updateRecoveryScale(
				movementScaleFromAccuracyRatio(previous, profile),
				targetScale,
				counterStopping,
				elapsedSeconds,
				profile
		);
		return recoveryScale == targetScale
				? target
				: accuracyRatioFromMovementScale(recoveryScale, profile);
	}

	/**
	 * Updates the independent movement residual. One configured recovery period
	 * leaves ten percent of the previous penalty, matching the landing-tail
	 * shape while using the natural/counter-stop ground durations.
	 */
	public static double updateRecoveryScale(
			double previousRecoveryScale,
			double instantFloorScale,
			boolean counterStopping,
			double elapsedSeconds,
			AccuracyProfile profile
	) {
		requireUnitInterval(previousRecoveryScale, "previousRecoveryScale");
		requireUnitInterval(instantFloorScale, "instantFloorScale");
		requireNonNegativeFinite(elapsedSeconds, "elapsedSeconds");

		if (instantFloorScale >= previousRecoveryScale) {
			return instantFloorScale;
		}

		double recoverySeconds = counterStopping
				? profile.counterStopRecoverySeconds()
				: profile.naturalMovementRecoverySeconds();
		double decayed = previousRecoveryScale
				* Math.pow(10.0, -elapsedSeconds / recoverySeconds);
		if (decayed < RECOVERY_SCALE_EPSILON) {
			decayed = 0.0;
		}
		return Math.max(instantFloorScale, decayed);
	}

	public static double movementScale(double horizontalSpeed, AccuracyProfile profile) {
		requireNonNegativeFinite(horizontalSpeed, "horizontalSpeed");
		return movementScaleFromAccuracyRatio(horizontalSpeed / profile.referenceSpeed(), profile);
	}

	/**
	 * Computes the normal movement scale from the smoothed accuracy ratio.
	 */
	public static double movementScaleFromAccuracyRatio(
			double accuracyRatio,
			AccuracyProfile profile
	) {
		requireNonNegativeFinite(accuracyRatio, "accuracyRatio");
		double ratio = Math.min(accuracyRatio, profile.groundCapRatio());

		if (ratio <= profile.preciseRatio()) {
			return 0.0;
		}
		if (ratio >= profile.groundCapRatio()) {
			return 1.0;
		}

		double normalized = (ratio - profile.preciseRatio())
				/ (profile.groundCapRatio() - profile.preciseRatio());
		return Math.pow(normalized, profile.movementExponent());
	}

	/** Converts a non-zero movement scale back to its diagnostic ratio. */
	public static double accuracyRatioFromMovementScale(
			double movementScale,
			AccuracyProfile profile
	) {
		requireUnitInterval(movementScale, "movementScale");
		if (movementScale == 0.0) {
			return 0.0;
		}
		if (movementScale == 1.0) {
			return profile.groundCapRatio();
		}

		double normalized = Math.pow(movementScale, 1.0 / profile.movementExponent());
		return profile.preciseRatio()
				+ normalized * (profile.groundCapRatio() - profile.preciseRatio());
	}

	/**
	 * Adds a small, linear movement floor while sneaking. Stable vanilla sneak
	 * speed reaches the configured maximum; standing still always reaches zero.
	 */
	public static double sneakingMovementScale(
			double horizontalSpeed,
			AccuracyProfile profile
	) {
		requireNonNegativeFinite(horizontalSpeed, "horizontalSpeed");
		double reference = profile.referenceSpeed() * profile.sneakingReferenceSpeedRatio();
		double normalizedSpeed = clamp(horizontalSpeed / reference, 0.0, 1.0);
		return profile.sneakingMaxMovementScale() * normalizedSpeed;
	}

	/**
	 * Resolves one movement scale from the normal/residual accuracy state and
	 * the optional sneaking floor.
	 */
	public static double effectiveMovementScale(
			double horizontalSpeed,
			double accuracyRatio,
			boolean sneaking,
			AccuracyProfile profile
	) {
		requireNonNegativeFinite(horizontalSpeed, "horizontalSpeed");
		double standardScale = movementScaleFromAccuracyRatio(accuracyRatio, profile);
		if (!sneaking) {
			return standardScale;
		}
		return Math.max(standardScale, sneakingMovementScale(horizontalSpeed, profile));
	}

	/** Resolves the instantaneous movement penalty that recovery may not bypass. */
	public static double instantFloorScale(
			double horizontalSpeed,
			boolean sneaking,
			AccuracyProfile profile
	) {
		requireNonNegativeFinite(horizontalSpeed, "horizontalSpeed");
		double speedCurveScale = movementScale(horizontalSpeed, profile);
		double sneakScale = sneaking ? sneakingMovementScale(horizontalSpeed, profile) : 0.0;
		return Math.max(speedCurveScale, sneakScale);
	}

	public static double movementSlope(double horizontalSpeed, AccuracyProfile profile) {
		return profile.maxMovementSlope() * movementScale(horizontalSpeed, profile);
	}

	public static double verticalAirScale(double verticalSpeed, AccuracyProfile profile) {
		requireFinite(verticalSpeed, "verticalSpeed");
		double sqrtVelocity = Math.sqrt(Math.abs(verticalSpeed));
		double sqrtReference = Math.sqrt(profile.jumpVerticalReference());
		double scale = (sqrtVelocity - 0.25 * sqrtReference) / (0.75 * sqrtReference);
		return clamp(scale, 0.0, profile.verticalAirScaleCap());
	}

	public static double liveAirSlope(double verticalSpeed, AccuracyProfile profile) {
		return profile.airBaseSlope()
				+ profile.verticalAirBaseSlope() * verticalAirScale(verticalSpeed, profile);
	}

	/**
	 * Applies the specified base-10 decay. After one recovery period, ten
	 * percent of the previous air state remains.
	 */
	public static double decayAirState(
			double previousAirState,
			double elapsedSeconds,
			AccuracyProfile profile
	) {
		requireNonNegativeFinite(previousAirState, "previousAirState");
		requireNonNegativeFinite(elapsedSeconds, "elapsedSeconds");

		if (previousAirState == 0.0) {
			return 0.0;
		}

		double decayed = previousAirState
				* Math.pow(10.0, -elapsedSeconds / profile.landingRecoverySeconds());
		return decayed < AIR_STATE_EPSILON ? 0.0 : decayed;
	}

	public static double updateAirState(
			double previousAirState,
			boolean airborne,
			double verticalSpeed,
			double elapsedSeconds,
			AccuracyProfile profile
	) {
		double decayed = decayAirState(previousAirState, elapsedSeconds, profile);
		return airborne ? Math.max(liveAirSlope(verticalSpeed, profile), decayed) : decayed;
	}

	public static double totalSlope(
			double movementSlope,
			double airStateSlope,
			AccuracyProfile profile
	) {
		requireNonNegativeFinite(movementSlope, "movementSlope");
		requireNonNegativeFinite(airStateSlope, "airStateSlope");
		return Math.min(movementSlope + airStateSlope, profile.totalSlopeCap());
	}

	public static double halfAngleRadians(double totalSlope) {
		requireNonNegativeFinite(totalSlope, "totalSlope");
		return Math.atan(totalSlope);
	}

	public static AccuracyComputation compute(
			double velocityX,
			double velocityZ,
			double verticalSpeed,
			boolean airborne,
			double previousAirState,
			double elapsedSeconds,
			AccuracyProfile profile
	) {
		double horizontalSpeed = horizontalSpeed(velocityX, velocityZ);
		double movementScale = movementScale(horizontalSpeed, profile);
		return computeResolved(
				horizontalSpeed,
				verticalSpeed,
				airborne,
				previousAirState,
				elapsedSeconds,
				movementScale,
				profile
		);
	}

	/**
	 * Produces a coherent snapshot using the smoothed movement-accuracy state.
	 */
	public static AccuracyComputation computeWithAccuracyRatio(
			double velocityX,
			double velocityZ,
			double verticalSpeed,
			boolean airborne,
			double previousAirState,
			double elapsedSeconds,
			double accuracyRatio,
			boolean sneaking,
			AccuracyProfile profile
	) {
		double horizontalSpeed = horizontalSpeed(velocityX, velocityZ);
		double movementScale = effectiveMovementScale(
				horizontalSpeed,
				accuracyRatio,
				sneaking,
				profile
		);
		return computeResolved(
				horizontalSpeed,
				verticalSpeed,
				airborne,
				previousAirState,
				elapsedSeconds,
				movementScale,
				profile
		);
	}

	/** Produces one coherent snapshot from an already resolved movement scale. */
	public static AccuracyComputation computeWithMovementScale(
			double velocityX,
			double velocityZ,
			double verticalSpeed,
			boolean airborne,
			double previousAirState,
			double elapsedSeconds,
			double movementScale,
			AccuracyProfile profile
	) {
		requireUnitInterval(movementScale, "movementScale");
		double horizontalSpeed = horizontalSpeed(velocityX, velocityZ);
		return computeResolved(
				horizontalSpeed,
				verticalSpeed,
				airborne,
				previousAirState,
				elapsedSeconds,
				movementScale,
				profile
		);
	}

	private static AccuracyComputation computeResolved(
			double horizontalSpeed,
			double verticalSpeed,
			boolean airborne,
			double previousAirState,
			double elapsedSeconds,
			double movementScale,
			AccuracyProfile profile
	) {
		double movementSlope = profile.maxMovementSlope() * movementScale;
		double verticalAirScale = airborne ? verticalAirScale(verticalSpeed, profile) : 0.0;
		double liveAirSlope = airborne
				? profile.airBaseSlope() + profile.verticalAirBaseSlope() * verticalAirScale
				: 0.0;
		double airStateSlope = updateAirState(
				previousAirState,
				airborne,
				verticalSpeed,
				elapsedSeconds,
				profile
		);
		double totalSlope = totalSlope(movementSlope, airStateSlope, profile);

		return new AccuracyComputation(
				horizontalSpeed,
				movementScale,
				movementSlope,
				verticalAirScale,
				liveAirSlope,
				airStateSlope,
				totalSlope,
				halfAngleRadians(totalSlope)
		);
	}

	private static double clamp(double value, double minimum, double maximum) {
		return Math.max(minimum, Math.min(maximum, value));
	}

	private static void requireNonNegativeFinite(double value, String name) {
		requireFinite(value, name);
		if (value < 0.0) {
			throw new IllegalArgumentException(name + " must not be negative");
		}
	}

	private static void requireUnitInterval(double value, String name) {
		requireFinite(value, name);
		if (value < 0.0 || value > 1.0) {
			throw new IllegalArgumentException(name + " must be within [0, 1]");
		}
	}

	private static void requireFinite(double value, String name) {
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException(name + " must be finite");
		}
	}
}
