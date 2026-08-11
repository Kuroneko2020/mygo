package dev.reasonix.mygo.accuracy;

/**
 * Projects a direction-space slope into GUI pixels without changing gameplay
 * math. The two projection scales are the perspective matrix's m00 and m11.
 */
public final class CrosshairGapMath {
	private CrosshairGapMath() {
	}

	public static ProjectedGap project(
			double totalSlope,
			double horizontalProjectionScale,
			double verticalProjectionScale,
			int guiWidth,
			int guiHeight
	) {
		if (!Double.isFinite(totalSlope) || totalSlope < 0.0) {
			throw new IllegalArgumentException("totalSlope must be finite and non-negative");
		}
		if (!Double.isFinite(horizontalProjectionScale)
				|| horizontalProjectionScale <= 0.0) {
			throw new IllegalArgumentException(
					"horizontalProjectionScale must be finite and greater than zero"
			);
		}
		if (!Double.isFinite(verticalProjectionScale)
				|| verticalProjectionScale <= 0.0) {
			throw new IllegalArgumentException(
					"verticalProjectionScale must be finite and greater than zero"
			);
		}
		if (guiWidth < 0 || guiHeight < 0) {
			throw new IllegalArgumentException("GUI dimensions must not be negative");
		}

		return new ProjectedGap(
				axisPixels(totalSlope, horizontalProjectionScale, guiWidth),
				axisPixels(totalSlope, verticalProjectionScale, guiHeight)
		);
	}

	private static int axisPixels(double slope, double projectionScale, int guiSize) {
		double pixels = slope * projectionScale * guiSize * 0.5;

		if (pixels >= Integer.MAX_VALUE) {
			return Integer.MAX_VALUE;
		}
		return (int) Math.round(pixels);
	}

	public record ProjectedGap(int horizontalPixels, int verticalPixels) {
		public ProjectedGap {
			if (horizontalPixels < 0 || verticalPixels < 0) {
				throw new IllegalArgumentException("Projected gaps must not be negative");
			}
		}
	}
}
