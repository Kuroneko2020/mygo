package dev.reasonix.mygo.crosshair;

import dev.reasonix.mygo.accuracy.CrosshairGapMath;
import dev.reasonix.mygo.config.CsCrosshairConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Minecraft-independent conversion from appearance values to fill commands. */
public final class CsCrosshairLayout {
	private static final int OUTLINE_ARGB = 0xFF000000;

	private CsCrosshairLayout() {
	}

	public static List<CsCrosshairRect> compute(
			int viewportWidth,
			int viewportHeight,
			int centerX,
			int centerY,
			CsCrosshairConfig config,
			CrosshairGapMath.ProjectedGap movementGap,
			double legacyPulsePixels
	) {
		if (viewportWidth < 0 || viewportHeight < 0) {
			throw new IllegalArgumentException("viewport dimensions must not be negative");
		}
		Objects.requireNonNull(config, "config");
		Objects.requireNonNull(movementGap, "movementGap");
		if (!Double.isFinite(legacyPulsePixels) || legacyPulsePixels < 0.0) {
			throw new IllegalArgumentException("legacyPulsePixels must be finite and non-negative");
		}

		int length = roundedPixels(config.length());
		int thickness = roundedPixels(config.thickness());
		long baseGap = Math.round(config.gap());
		List<RawRect> colorRects = new ArrayList<>(9);

		switch (config.style()) {
			case STYLE_2_SPLIT -> addSplitArms(
					colorRects, centerX, centerY, length, thickness,
					baseGap, movementGap, config.tStyle()
			);
			case STYLE_3_DYNAMIC -> addCompleteArms(
					colorRects, centerX, centerY, length, thickness,
					baseGap + movementGap.horizontalPixels(),
					baseGap + movementGap.verticalPixels(),
					config.tStyle()
			);
			case STYLE_4_STATIC -> addCompleteArms(
					colorRects, centerX, centerY, length, thickness,
					baseGap, baseGap, config.tStyle()
			);
			case STYLE_5_LEGACY -> {
				long pulse = Math.round(Math.min(6.0, legacyPulsePixels));
				addCompleteArms(
						colorRects, centerX, centerY, length, thickness,
						baseGap + pulse, baseGap + pulse, config.tStyle()
				);
			}
		}

		if (config.centerDot()) {
			int dotSize = roundedPixels(config.centerDotSize());
			colorRects.add(centeredSquare(centerX, centerY, dotSize));
		}

		List<CsCrosshairRect> commands = new ArrayList<>(
				colorRects.size() * (config.outline() ? 2 : 1)
		);
		if (config.outline()) {
			int outline = roundedPixels(config.outlineThickness());
			for (RawRect rect : colorRects) {
				addClipped(commands, rect.expanded(outline), viewportWidth, viewportHeight, OUTLINE_ARGB);
			}
		}
		for (RawRect rect : colorRects) {
			addClipped(commands, rect, viewportWidth, viewportHeight, config.colorArgb());
		}
		return List.copyOf(commands);
	}

	private static void addSplitArms(
			List<RawRect> output,
			long centerX,
			long centerY,
			int length,
			int thickness,
			long baseGap,
			CrosshairGapMath.ProjectedGap movement,
			boolean tStyle
	) {
		int innerLength = (length + 1) / 2;
		int outerLength = length - innerLength;
		long horizontalStart = centeredStart(centerY, thickness);
		long verticalStart = centeredStart(centerX, thickness);

		long leftInnerEnd = centerX - baseGap;
		long leftInnerStart = leftInnerEnd - innerLength;
		output.add(new RawRect(leftInnerStart, horizontalStart, innerLength, thickness));
		if (outerLength > 0) {
			long leftOuterEnd = leftInnerStart - movement.horizontalPixels();
			output.add(new RawRect(leftOuterEnd - outerLength, horizontalStart, outerLength, thickness));
		}

		long rightInnerStart = centerX + 1L + baseGap;
		output.add(new RawRect(rightInnerStart, horizontalStart, innerLength, thickness));
		if (outerLength > 0) {
			long rightOuterStart = rightInnerStart + innerLength + movement.horizontalPixels();
			output.add(new RawRect(rightOuterStart, horizontalStart, outerLength, thickness));
		}

		if (!tStyle) {
			long upInnerEnd = centerY - baseGap;
			long upInnerStart = upInnerEnd - innerLength;
			output.add(new RawRect(verticalStart, upInnerStart, thickness, innerLength));
			if (outerLength > 0) {
				long upOuterEnd = upInnerStart - movement.verticalPixels();
				output.add(new RawRect(verticalStart, upOuterEnd - outerLength, thickness, outerLength));
			}
		}

		long downInnerStart = centerY + 1L + baseGap;
		output.add(new RawRect(verticalStart, downInnerStart, thickness, innerLength));
		if (outerLength > 0) {
			long downOuterStart = downInnerStart + innerLength + movement.verticalPixels();
			output.add(new RawRect(verticalStart, downOuterStart, thickness, outerLength));
		}
	}

	private static void addCompleteArms(
			List<RawRect> output,
			long centerX,
			long centerY,
			int length,
			int thickness,
			long horizontalGap,
			long verticalGap,
			boolean tStyle
	) {
		long horizontalStart = centeredStart(centerY, thickness);
		long verticalStart = centeredStart(centerX, thickness);
		long leftEnd = centerX - horizontalGap;
		output.add(new RawRect(leftEnd - length, horizontalStart, length, thickness));
		output.add(new RawRect(centerX + 1L + horizontalGap, horizontalStart, length, thickness));
		if (!tStyle) {
			long upEnd = centerY - verticalGap;
			output.add(new RawRect(verticalStart, upEnd - length, thickness, length));
		}
		output.add(new RawRect(
				verticalStart,
				centerY + 1L + verticalGap,
				thickness,
				length
		));
	}

	private static RawRect centeredSquare(long centerX, long centerY, int size) {
		return new RawRect(centeredStart(centerX, size), centeredStart(centerY, size), size, size);
	}

	private static long centeredStart(long center, int size) {
		long start = center - size / 2L;
		// Even spans use the positive tie at even centers and the negative tie at
		// odd centers, so adjacent centers reuse one interval without fixed bias.
		return (size & 1) == 0 && (center & 1L) == 0L ? start + 1L : start;
	}

	private static int roundedPixels(double value) {
		return Math.max(1, (int) Math.round(value));
	}

	private static void addClipped(
			List<CsCrosshairRect> output,
			RawRect raw,
			int viewportWidth,
			int viewportHeight,
			int argb
	) {
		long left = Math.max(0L, raw.x());
		long top = Math.max(0L, raw.y());
		long right = Math.min((long) viewportWidth, raw.x() + raw.width());
		long bottom = Math.min((long) viewportHeight, raw.y() + raw.height());
		if (right <= left || bottom <= top) {
			return;
		}
		output.add(new CsCrosshairRect(
				(int) left,
				(int) top,
				(int) (right - left),
				(int) (bottom - top),
				argb
		));
	}

	private record RawRect(long x, long y, long width, long height) {
		RawRect expanded(long amount) {
			return new RawRect(
					x - amount,
					y - amount,
					width + amount * 2L,
					height + amount * 2L
			);
		}
	}
}
