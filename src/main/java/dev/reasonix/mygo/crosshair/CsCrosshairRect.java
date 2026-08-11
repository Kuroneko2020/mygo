package dev.reasonix.mygo.crosshair;

/** One viewport-clipped ARGB fill command. */
public record CsCrosshairRect(int x, int y, int width, int height, int argb) {
	public CsCrosshairRect {
		if (x < 0 || y < 0) {
			throw new IllegalArgumentException("crosshair rectangle coordinates must not be negative");
		}
		if (width <= 0 || height <= 0) {
			throw new IllegalArgumentException("crosshair rectangle dimensions must be positive");
		}
	}
}
