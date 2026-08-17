package dev.reasonix.mygo.config;

import java.util.Objects;

/** Immutable client-only CS crosshair appearance. */
public record CsCrosshairConfig(
		CsCrosshairStyle style,
		double length,
		double thickness,
		double gap,
		boolean tStyle,
		boolean centerDot,
		double centerDotSize,
		int colorArgb,
		boolean outline,
		int outlineColorArgb,
		double outlineThickness
) {
	public CsCrosshairConfig {
		Objects.requireNonNull(style, "style");
		requireRange("length", length, 0.5, 32.0);
		requireRange("thickness", thickness, 1.0, 8.0);
		requireRange("gap", gap, -8.0, 32.0);
		requireRange("centerDotSize", centerDotSize, 1.0, 8.0);
		requireRange("outlineThickness", outlineThickness, 1.0, 4.0);
	}

	public static CsCrosshairConfig defaults() {
		return new CsCrosshairConfig(
				CsCrosshairStyle.STYLE_2_SPLIT,
				4.0,
				1.0,
				3.0,
				false,
				false,
				1.0,
				0xFF00FF00,
				true,
				0xFF000000,
				1.0
		);
	}

	private static void requireRange(String name, double value, double minimum, double maximum) {
		if (!Double.isFinite(value) || value < minimum || value > maximum) {
			throw new IllegalArgumentException(
					name + " must be finite and between " + minimum + " and " + maximum
			);
		}
	}
}
