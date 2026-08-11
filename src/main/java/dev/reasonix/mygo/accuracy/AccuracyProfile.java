package dev.reasonix.mygo.accuracy;

/**
 * Server-owned parameters for the MyGO accuracy model.
 *
 * <p>The two Minecraft reference values are intentionally required instead of
 * guessed. Production defaults must be created from measurements taken in the
 * target Minecraft version.</p>
 */
public record AccuracyProfile(
		double referenceSpeed,
		double jumpVerticalReference,
		double preciseRatio,
		double counterStopResetRatio,
		double groundCapRatio,
		double movementExponent,
		double maxMovementSlope,
		double airBaseSlope,
		double verticalAirBaseSlope,
		double verticalAirScaleCap,
		double totalSlopeCap,
		double landingRecoverySeconds,
		double naturalMovementRecoverySeconds,
		double counterStopRecoverySeconds,
		double sneakingMaxMovementScale,
		double sneakingReferenceSpeedRatio
) {
	public static final double CS_PRECISE_RATIO = 0.34;
	public static final double CS_COUNTER_STOP_RESET_RATIO = 0.36;
	public static final double CS_GROUND_CAP_RATIO = 0.95;
	public static final double CS_MOVEMENT_EXPONENT = 0.25;
	public static final double CS_REFERENCE_MAX_MOVEMENT_SLOPE = 0.17506;
	public static final double MYGO_MAX_MOVEMENT_HALF_ANGLE_DEGREES = 15.0;
	public static final double MYGO_MAX_MOVEMENT_SLOPE = Math.tan(
			Math.toRadians(MYGO_MAX_MOVEMENT_HALF_ANGLE_DEGREES)
	);
	public static final double CS_AIR_BASE_SLOPE = 0.14076;
	public static final double CS_VERTICAL_AIR_BASE_SLOPE = 0.10094;
	public static final double CS_VERTICAL_AIR_SCALE_CAP = 2.0;
	public static final double CS_TOTAL_SLOPE_CAP = 0.51770;
	public static final double CS_LANDING_RECOVERY_SECONDS = 0.368;
	public static final double DEFAULT_NATURAL_MOVEMENT_RECOVERY_SECONDS = 0.20;
	public static final double DEFAULT_COUNTER_STOP_RECOVERY_SECONDS = 0.08;
	public static final double DEFAULT_SNEAKING_MAX_MOVEMENT_SCALE = 0.15;
	public static final double DEFAULT_SNEAKING_REFERENCE_SPEED_RATIO = 3.0 / 13.0;

	public AccuracyProfile {
		requirePositiveFinite(referenceSpeed, "referenceSpeed");
		requirePositiveFinite(jumpVerticalReference, "jumpVerticalReference");
		requireFinite(preciseRatio, "preciseRatio");
		requireFinite(counterStopResetRatio, "counterStopResetRatio");
		requireFinite(groundCapRatio, "groundCapRatio");
		requirePositiveFinite(movementExponent, "movementExponent");
		requireNonNegativeFinite(maxMovementSlope, "maxMovementSlope");
		requireNonNegativeFinite(airBaseSlope, "airBaseSlope");
		requireNonNegativeFinite(verticalAirBaseSlope, "verticalAirBaseSlope");
		requireNonNegativeFinite(verticalAirScaleCap, "verticalAirScaleCap");
		requireNonNegativeFinite(totalSlopeCap, "totalSlopeCap");
		requirePositiveFinite(landingRecoverySeconds, "landingRecoverySeconds");
		requirePositiveFinite(naturalMovementRecoverySeconds, "naturalMovementRecoverySeconds");
		requirePositiveFinite(counterStopRecoverySeconds, "counterStopRecoverySeconds");
		requireNonNegativeFinite(sneakingMaxMovementScale, "sneakingMaxMovementScale");
		requirePositiveFinite(sneakingReferenceSpeedRatio, "sneakingReferenceSpeedRatio");

		if (preciseRatio < 0.0
				|| preciseRatio >= counterStopResetRatio
				|| counterStopResetRatio > groundCapRatio
				|| groundCapRatio > 1.0) {
			throw new IllegalArgumentException(
					"Ratios must satisfy 0 <= preciseRatio < counterStopResetRatio "
							+ "<= groundCapRatio <= 1"
			);
		}
		if (counterStopRecoverySeconds > naturalMovementRecoverySeconds) {
			throw new IllegalArgumentException(
					"counterStopRecoverySeconds must not exceed naturalMovementRecoverySeconds"
			);
		}
		if (sneakingMaxMovementScale > 1.0) {
			throw new IllegalArgumentException("sneakingMaxMovementScale must not exceed 1");
		}
		if (sneakingReferenceSpeedRatio > groundCapRatio) {
			throw new IllegalArgumentException(
					"sneakingReferenceSpeedRatio must not exceed groundCapRatio"
			);
		}
	}

	/**
	 * Source-compatible constructor using the locked movement-recovery and
	 * sneaking defaults.
	 */
	public AccuracyProfile(
			double referenceSpeed,
			double jumpVerticalReference,
			double preciseRatio,
			double counterStopResetRatio,
			double groundCapRatio,
			double movementExponent,
			double maxMovementSlope,
			double airBaseSlope,
			double verticalAirBaseSlope,
			double verticalAirScaleCap,
			double totalSlopeCap,
			double landingRecoverySeconds
	) {
		this(
				referenceSpeed,
				jumpVerticalReference,
				preciseRatio,
				counterStopResetRatio,
				groundCapRatio,
				movementExponent,
				maxMovementSlope,
				airBaseSlope,
				verticalAirBaseSlope,
				verticalAirScaleCap,
				totalSlopeCap,
				landingRecoverySeconds,
				DEFAULT_NATURAL_MOVEMENT_RECOVERY_SECONDS,
				DEFAULT_COUNTER_STOP_RECOVERY_SECONDS,
				DEFAULT_SNEAKING_MAX_MOVEMENT_SCALE,
				DEFAULT_SNEAKING_REFERENCE_SPEED_RATIO
		);
	}

	/**
	 * Creates the current CS-inspired MyGO handfeel profile after the Minecraft
	 * reference values have been measured.
	 */
	public static AccuracyProfile csStyle(double referenceSpeed, double jumpVerticalReference) {
		return new AccuracyProfile(
				referenceSpeed,
				jumpVerticalReference,
				CS_PRECISE_RATIO,
				CS_COUNTER_STOP_RESET_RATIO,
				CS_GROUND_CAP_RATIO,
				CS_MOVEMENT_EXPONENT,
				MYGO_MAX_MOVEMENT_SLOPE,
				CS_AIR_BASE_SLOPE,
				CS_VERTICAL_AIR_BASE_SLOPE,
				CS_VERTICAL_AIR_SCALE_CAP,
				CS_TOTAL_SLOPE_CAP,
				CS_LANDING_RECOVERY_SECONDS,
				DEFAULT_NATURAL_MOVEMENT_RECOVERY_SECONDS,
				DEFAULT_COUNTER_STOP_RECOVERY_SECONDS,
				DEFAULT_SNEAKING_MAX_MOVEMENT_SCALE,
				DEFAULT_SNEAKING_REFERENCE_SPEED_RATIO
		);
	}

	private static void requirePositiveFinite(double value, String name) {
		requireFinite(value, name);
		if (value <= 0.0) {
			throw new IllegalArgumentException(name + " must be greater than zero");
		}
	}

	private static void requireNonNegativeFinite(double value, String name) {
		requireFinite(value, name);
		if (value < 0.0) {
			throw new IllegalArgumentException(name + " must not be negative");
		}
	}

	private static void requireFinite(double value, String name) {
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException(name + " must be finite");
		}
	}
}
