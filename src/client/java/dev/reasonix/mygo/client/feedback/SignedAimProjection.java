package dev.reasonix.mygo.client.feedback;

/** Projects a signed relative aim slope onto GUI coordinates. */
public final class SignedAimProjection {
	private SignedAimProjection() {
	}

	/**
	 * Projects {@code offsetX} toward screen-right and {@code offsetY} toward
	 * screen-up. The projection scales are the positive magnitudes of the
	 * perspective matrix's {@code m00} and {@code m11} entries.
	 */
	public static GuiPoint project(
			double offsetX,
			double offsetY,
			double horizontalProjectionScale,
			double verticalProjectionScale,
			int guiWidth,
			int guiHeight
	) {
		requireFinite(offsetX, "offsetX");
		requireFinite(offsetY, "offsetY");
		requirePositiveProjection(horizontalProjectionScale, "horizontalProjectionScale");
		requirePositiveProjection(verticalProjectionScale, "verticalProjectionScale");
		if (guiWidth <= 0 || guiHeight <= 0) {
			throw new IllegalArgumentException("GUI dimensions must be greater than zero");
		}

		double halfWidth = guiWidth * 0.5;
		double halfHeight = guiHeight * 0.5;
		double guiX = halfWidth + offsetX * horizontalProjectionScale * halfWidth;
		double guiY = halfHeight - offsetY * verticalProjectionScale * halfHeight;
		if (!Double.isFinite(guiX) || !Double.isFinite(guiY)) {
			throw new IllegalArgumentException("projected GUI coordinates must be finite");
		}
		return new GuiPoint(guiX, guiY);
	}

	private static void requireFinite(double value, String name) {
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException(name + " must be finite");
		}
	}

	private static void requirePositiveProjection(double value, String name) {
		if (!Double.isFinite(value) || value <= 0.0) {
			throw new IllegalArgumentException(name + " must be finite and greater than zero");
		}
	}

	public record GuiPoint(double x, double y) {
		public GuiPoint {
			if (!Double.isFinite(x) || !Double.isFinite(y)) {
				throw new IllegalArgumentException("GUI coordinates must be finite");
			}
		}
	}
}
