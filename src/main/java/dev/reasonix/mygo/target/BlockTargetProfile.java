package dev.reasonix.mygo.target;

import java.util.Objects;

/**
 * Server-owned block target-region parameters. Clients use the synchronized
 * profile only to preview the authoritative region.
 */
public record BlockTargetProfile(
		BlockTargetRegionMode mode,
		double dynamicMinimumSideLengthRatio,
		double fixedSideLengthRatio
) {
	public BlockTargetProfile {
		Objects.requireNonNull(mode, "mode");
		BlockTargetRegionMath.areaRatio(dynamicMinimumSideLengthRatio);
		BlockTargetRegionMath.areaRatio(fixedSideLengthRatio);
	}

	public static BlockTargetProfile defaults() {
		return new BlockTargetProfile(
				BlockTargetRegionMode.DYNAMIC,
				BlockTargetRegionMath.DEFAULT_DYNAMIC_MINIMUM_SIDE_LENGTH_RATIO,
				BlockTargetRegionMath.DEFAULT_FIXED_SIDE_LENGTH_RATIO
		);
	}

	public double sideLengthRatio(double inaccuracyScale) {
		double configuredRatio = switch (mode) {
			case FIXED -> fixedSideLengthRatio;
			case OFF, DYNAMIC -> dynamicMinimumSideLengthRatio;
		};
		return BlockTargetRegionMath.sideLengthRatio(
				mode,
				inaccuracyScale,
				configuredRatio
		);
	}
}
