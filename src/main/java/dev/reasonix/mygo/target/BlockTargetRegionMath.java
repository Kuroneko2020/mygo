package dev.reasonix.mygo.target;

import java.util.Objects;

/**
 * Pure Java formulas for the centered block target region.
 *
 * <p>All configured region ratios are side-length ratios. For example, a
 * ratio of {@code 0.5} accepts a centered square with one quarter of the
 * original face area.</p>
 */
public final class BlockTargetRegionMath {
	public static final double DEFAULT_DYNAMIC_MINIMUM_SIDE_LENGTH_RATIO = 0.40;
	public static final double DEFAULT_FIXED_SIDE_LENGTH_RATIO = 0.5;

	private BlockTargetRegionMath() {
	}

	/**
	 * Converts the resolved total slope into the shared target-region pressure.
	 * Ground maximum spread maps to one; any additional air or landing spread
	 * remains capped at one.
	 */
	public static double inaccuracyScale(
			double resolvedTotalSlope,
			double groundMaximumSlope
	) {
		requireNonNegativeFinite(resolvedTotalSlope, "resolvedTotalSlope");
		requireNonNegativeFinite(groundMaximumSlope, "groundMaximumSlope");
		if (groundMaximumSlope == 0.0) {
			return resolvedTotalSlope == 0.0 ? 0.0 : 1.0;
		}
		return Math.min(resolvedTotalSlope / groundMaximumSlope, 1.0);
	}

	/**
	 * Resolves the accepted side length for the selected mode.
	 *
	 * <p>Dynamic mode interpolates linearly from the complete face at an
	 * inaccuracy scale of zero to {@code configuredSideLengthRatio} at an
	 * inaccuracy scale of one. The caller may derive that scale from movement,
	 * airborne spread, landing residue, or their resolved total.</p>
	 */
	public static double sideLengthRatio(
			BlockTargetRegionMode mode,
			double inaccuracyScale,
			double configuredSideLengthRatio
	) {
		Objects.requireNonNull(mode, "mode");
		requireUnitInterval(inaccuracyScale, "inaccuracyScale");
		requirePositiveUnitInterval(
				configuredSideLengthRatio,
				"configuredSideLengthRatio"
		);

		return switch (mode) {
			case OFF -> 1.0;
			case DYNAMIC -> 1.0
					- inaccuracyScale * (1.0 - configuredSideLengthRatio);
			case FIXED -> configuredSideLengthRatio;
		};
	}

	/**
	 * Returns the face-area fraction represented by a side-length ratio.
	 */
	public static double areaRatio(double sideLengthRatio) {
		requirePositiveUnitInterval(sideLengthRatio, "sideLengthRatio");
		return sideLengthRatio * sideLengthRatio;
	}

	/**
	 * Returns the normalized inset from each edge for a centered square.
	 */
	public static double centeredInset(double sideLengthRatio) {
		requirePositiveUnitInterval(sideLengthRatio, "sideLengthRatio");
		return (1.0 - sideLengthRatio) * 0.5;
	}

	private static void requireUnitInterval(double value, String name) {
		requireFinite(value, name);
		if (value < 0.0 || value > 1.0) {
			throw new IllegalArgumentException(name + " must be between 0 and 1");
		}
	}

	private static void requirePositiveUnitInterval(double value, String name) {
		requireFinite(value, name);
		if (value <= 0.0 || value > 1.0) {
			throw new IllegalArgumentException(name + " must be greater than 0 and at most 1");
		}
	}

	private static void requireFinite(double value, String name) {
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException(name + " must be finite");
		}
	}

	private static void requireNonNegativeFinite(double value, String name) {
		requireFinite(value, name);
		if (value < 0.0) {
			throw new IllegalArgumentException(name + " must not be negative");
		}
	}
}
