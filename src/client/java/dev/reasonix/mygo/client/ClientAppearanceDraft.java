package dev.reasonix.mygo.client;

import dev.reasonix.mygo.config.ClientAppearanceConfig;
import dev.reasonix.mygo.config.CsCrosshairConfig;
import dev.reasonix.mygo.config.CsCrosshairStyle;

import java.util.Objects;

/** Immutable appearance editor state that retains the opening rollback snapshot. */
final class ClientAppearanceDraft {
	private final ClientAppearanceConfig original;
	private final ClientAppearanceConfig current;

	private ClientAppearanceDraft(
			ClientAppearanceConfig original,
			ClientAppearanceConfig current
	) {
		this.original = Objects.requireNonNull(original, "original");
		this.current = Objects.requireNonNull(current, "current");
	}

	static ClientAppearanceDraft from(ClientAppearanceConfig config) {
		return new ClientAppearanceDraft(config, config);
	}

	ClientAppearanceConfig toConfig() {
		return current;
	}

	ClientAppearanceConfig cancelledConfig() {
		return original;
	}

	ClientAppearanceDraft reset() {
		return new ClientAppearanceDraft(original, ClientAppearanceConfig.defaults());
	}

	ClientAppearanceDraft withAppearanceEnabled(boolean value) {
		return withAppearance(
				value,
				current.csCrosshairEnabled(),
				current.csCrosshair(),
				current.vanillaCrosshairDynamicSpreadEnabled(),
				current.centerDotEnabled(),
				current.blockTargetFrameEnabled(),
				current.showFullSizeFrame(),
				current.frameColor(),
				current.frameWidthMultiplier(),
				current.actionMarkerEnabled(),
				current.actionMarkerDurationSeconds(),
				current.acceptedMarkerColor(),
				current.rejectedMarkerColor(),
				current.counterStopSoundEnabled(),
				current.counterStopSoundVolume()
		);
	}

	ClientAppearanceDraft withCsCrosshairEnabled(boolean value) {
		return withAppearanceField(current.appearanceEnabled(), value, current.csCrosshair());
	}

	ClientAppearanceDraft withStyle(CsCrosshairStyle value) {
		Objects.requireNonNull(value, "value");
		CsCrosshairConfig cs = current.csCrosshair();
		return withCrosshair(new CsCrosshairConfig(
				value, cs.length(), cs.thickness(), cs.gap(), cs.tStyle(),
				cs.centerDot(), cs.centerDotSize(), cs.colorArgb(),
				cs.outline(), cs.outlineColorArgb(), cs.outlineThickness()
		));
	}

	ClientAppearanceDraft withLength(double value) {
		CsCrosshairConfig cs = current.csCrosshair();
		return withCrosshair(new CsCrosshairConfig(
				cs.style(), value, cs.thickness(), cs.gap(), cs.tStyle(),
				cs.centerDot(), cs.centerDotSize(), cs.colorArgb(),
				cs.outline(), cs.outlineColorArgb(), cs.outlineThickness()
		));
	}

	ClientAppearanceDraft withThickness(double value) {
		CsCrosshairConfig cs = current.csCrosshair();
		return withCrosshair(new CsCrosshairConfig(
				cs.style(), cs.length(), value, cs.gap(), cs.tStyle(),
				cs.centerDot(), cs.centerDotSize(), cs.colorArgb(),
				cs.outline(), cs.outlineColorArgb(), cs.outlineThickness()
		));
	}

	ClientAppearanceDraft withGap(double value) {
		CsCrosshairConfig cs = current.csCrosshair();
		return withCrosshair(new CsCrosshairConfig(
				cs.style(), cs.length(), cs.thickness(), value, cs.tStyle(),
				cs.centerDot(), cs.centerDotSize(), cs.colorArgb(),
				cs.outline(), cs.outlineColorArgb(), cs.outlineThickness()
		));
	}

	ClientAppearanceDraft withTStyle(boolean value) {
		CsCrosshairConfig cs = current.csCrosshair();
		return withCrosshair(new CsCrosshairConfig(
				cs.style(), cs.length(), cs.thickness(), cs.gap(), value,
				cs.centerDot(), cs.centerDotSize(), cs.colorArgb(),
				cs.outline(), cs.outlineColorArgb(), cs.outlineThickness()
		));
	}

	ClientAppearanceDraft withCsCenterDot(boolean value) {
		CsCrosshairConfig cs = current.csCrosshair();
		return withCrosshair(new CsCrosshairConfig(
				cs.style(), cs.length(), cs.thickness(), cs.gap(), cs.tStyle(),
				value, cs.centerDotSize(), cs.colorArgb(),
				cs.outline(), cs.outlineColorArgb(), cs.outlineThickness()
		));
	}

	ClientAppearanceDraft withOutline(boolean value) {
		CsCrosshairConfig cs = current.csCrosshair();
		return withCrosshair(new CsCrosshairConfig(
				cs.style(), cs.length(), cs.thickness(), cs.gap(), cs.tStyle(),
				cs.centerDot(), cs.centerDotSize(), cs.colorArgb(),
				value, cs.outlineColorArgb(), cs.outlineThickness()
		));
	}

	ClientAppearanceDraft withCsColor(int value) {
		CsCrosshairConfig cs = current.csCrosshair();
		return withCrosshair(new CsCrosshairConfig(
				cs.style(), cs.length(), cs.thickness(), cs.gap(), cs.tStyle(),
				cs.centerDot(), cs.centerDotSize(), value,
				cs.outline(), cs.outlineColorArgb(), cs.outlineThickness()
		));
	}

	ClientAppearanceDraft withCsOutlineColor(int value) {
		CsCrosshairConfig cs = current.csCrosshair();
		return withCrosshair(new CsCrosshairConfig(
				cs.style(), cs.length(), cs.thickness(), cs.gap(), cs.tStyle(),
				cs.centerDot(), cs.centerDotSize(), cs.colorArgb(),
				cs.outline(), value, cs.outlineThickness()
		));
	}

	ClientAppearanceDraft withFrameColor(int value) {
		return withAppearance(
				current.appearanceEnabled(), current.csCrosshairEnabled(), current.csCrosshair(),
				current.vanillaCrosshairDynamicSpreadEnabled(), current.centerDotEnabled(),
				current.blockTargetFrameEnabled(), current.showFullSizeFrame(), value,
				current.frameWidthMultiplier(), current.actionMarkerEnabled(),
				current.actionMarkerDurationSeconds(), current.acceptedMarkerColor(),
				current.rejectedMarkerColor(), current.counterStopSoundEnabled(),
				current.counterStopSoundVolume()
		);
	}

	ClientAppearanceDraft withAcceptedMarkerColor(int value) {
		return withAppearance(
				current.appearanceEnabled(), current.csCrosshairEnabled(), current.csCrosshair(),
				current.vanillaCrosshairDynamicSpreadEnabled(), current.centerDotEnabled(),
				current.blockTargetFrameEnabled(), current.showFullSizeFrame(), current.frameColor(),
				current.frameWidthMultiplier(), current.actionMarkerEnabled(),
				current.actionMarkerDurationSeconds(), value, current.rejectedMarkerColor(),
				current.counterStopSoundEnabled(), current.counterStopSoundVolume()
		);
	}

	ClientAppearanceDraft withRejectedMarkerColor(int value) {
		return withAppearance(
				current.appearanceEnabled(), current.csCrosshairEnabled(), current.csCrosshair(),
				current.vanillaCrosshairDynamicSpreadEnabled(), current.centerDotEnabled(),
				current.blockTargetFrameEnabled(), current.showFullSizeFrame(), current.frameColor(),
				current.frameWidthMultiplier(), current.actionMarkerEnabled(),
				current.actionMarkerDurationSeconds(), current.acceptedMarkerColor(), value,
				current.counterStopSoundEnabled(), current.counterStopSoundVolume()
		);
	}

	ClientAppearanceDraft withVanillaDynamicSpread(boolean value) {
		return withAppearance(
				current.appearanceEnabled(), current.csCrosshairEnabled(),
				current.csCrosshair(), value, current.centerDotEnabled(),
				current.blockTargetFrameEnabled(), current.showFullSizeFrame(),
				current.frameColor(), current.frameWidthMultiplier(), current.actionMarkerEnabled(),
				current.actionMarkerDurationSeconds(), current.acceptedMarkerColor(),
				current.rejectedMarkerColor(), current.counterStopSoundEnabled(),
				current.counterStopSoundVolume()
		);
	}

	ClientAppearanceDraft withVanillaCenterDot(boolean value) {
		return withAppearance(
				current.appearanceEnabled(), current.csCrosshairEnabled(),
				current.csCrosshair(), current.vanillaCrosshairDynamicSpreadEnabled(),
				value, current.blockTargetFrameEnabled(), current.showFullSizeFrame(),
				current.frameColor(), current.frameWidthMultiplier(), current.actionMarkerEnabled(),
				current.actionMarkerDurationSeconds(), current.acceptedMarkerColor(),
				current.rejectedMarkerColor(), current.counterStopSoundEnabled(),
				current.counterStopSoundVolume()
		);
	}

	ClientAppearanceDraft withBlockTargetFrame(boolean value) {
		return withAppearance(
				current.appearanceEnabled(), current.csCrosshairEnabled(),
				current.csCrosshair(), current.vanillaCrosshairDynamicSpreadEnabled(),
				current.centerDotEnabled(), value, current.showFullSizeFrame(),
				current.frameColor(), current.frameWidthMultiplier(), current.actionMarkerEnabled(),
				current.actionMarkerDurationSeconds(), current.acceptedMarkerColor(),
				current.rejectedMarkerColor(), current.counterStopSoundEnabled(),
				current.counterStopSoundVolume()
		);
	}

	ClientAppearanceDraft withFullSizeFrame(boolean value) {
		return withAppearance(
				current.appearanceEnabled(), current.csCrosshairEnabled(),
				current.csCrosshair(), current.vanillaCrosshairDynamicSpreadEnabled(),
				current.centerDotEnabled(), current.blockTargetFrameEnabled(), value,
				current.frameColor(), current.frameWidthMultiplier(), current.actionMarkerEnabled(),
				current.actionMarkerDurationSeconds(), current.acceptedMarkerColor(),
				current.rejectedMarkerColor(), current.counterStopSoundEnabled(),
				current.counterStopSoundVolume()
		);
	}

	ClientAppearanceDraft withFrameWidth(float value) {
		return withAppearance(
				current.appearanceEnabled(), current.csCrosshairEnabled(),
				current.csCrosshair(), current.vanillaCrosshairDynamicSpreadEnabled(),
				current.centerDotEnabled(), current.blockTargetFrameEnabled(),
				current.showFullSizeFrame(), current.frameColor(), value, current.actionMarkerEnabled(),
				current.actionMarkerDurationSeconds(), current.acceptedMarkerColor(),
				current.rejectedMarkerColor(), current.counterStopSoundEnabled(),
				current.counterStopSoundVolume()
		);
	}

	ClientAppearanceDraft withActionMarker(boolean value) {
		return withAppearance(
				current.appearanceEnabled(), current.csCrosshairEnabled(),
				current.csCrosshair(), current.vanillaCrosshairDynamicSpreadEnabled(),
				current.centerDotEnabled(), current.blockTargetFrameEnabled(),
				current.showFullSizeFrame(), current.frameColor(), current.frameWidthMultiplier(), value,
				current.actionMarkerDurationSeconds(), current.acceptedMarkerColor(),
				current.rejectedMarkerColor(), current.counterStopSoundEnabled(),
				current.counterStopSoundVolume()
		);
	}

	ClientAppearanceDraft withActionMarkerDuration(double value) {
		return withAppearance(
				current.appearanceEnabled(), current.csCrosshairEnabled(),
				current.csCrosshair(), current.vanillaCrosshairDynamicSpreadEnabled(),
				current.centerDotEnabled(), current.blockTargetFrameEnabled(),
				current.showFullSizeFrame(), current.frameColor(), current.frameWidthMultiplier(),
				current.actionMarkerEnabled(), value, current.acceptedMarkerColor(),
				current.rejectedMarkerColor(), current.counterStopSoundEnabled(),
				current.counterStopSoundVolume()
		);
	}

	ClientAppearanceDraft withCounterStopSoundEnabled(boolean value) {
		return withAppearance(
				current.appearanceEnabled(), current.csCrosshairEnabled(),
				current.csCrosshair(), current.vanillaCrosshairDynamicSpreadEnabled(),
				current.centerDotEnabled(), current.blockTargetFrameEnabled(),
				current.showFullSizeFrame(), current.frameColor(), current.frameWidthMultiplier(),
				current.actionMarkerEnabled(), current.actionMarkerDurationSeconds(),
				current.acceptedMarkerColor(), current.rejectedMarkerColor(), value,
				current.counterStopSoundVolume()
		);
	}

	ClientAppearanceDraft withCounterStopSoundVolume(double value) {
		return withAppearance(
				current.appearanceEnabled(), current.csCrosshairEnabled(),
				current.csCrosshair(), current.vanillaCrosshairDynamicSpreadEnabled(),
				current.centerDotEnabled(), current.blockTargetFrameEnabled(),
				current.showFullSizeFrame(), current.frameColor(), current.frameWidthMultiplier(),
				current.actionMarkerEnabled(), current.actionMarkerDurationSeconds(),
				current.acceptedMarkerColor(), current.rejectedMarkerColor(),
				current.counterStopSoundEnabled(), value
		);
	}

	private ClientAppearanceDraft withCrosshair(CsCrosshairConfig value) {
		return withAppearanceField(current.appearanceEnabled(), current.csCrosshairEnabled(), value);
	}

	private ClientAppearanceDraft withAppearanceField(
			boolean appearanceEnabled,
			boolean csCrosshairEnabled,
			CsCrosshairConfig crosshair
	) {
		return withAppearance(
				appearanceEnabled, csCrosshairEnabled, crosshair,
				current.vanillaCrosshairDynamicSpreadEnabled(), current.centerDotEnabled(),
				current.blockTargetFrameEnabled(), current.showFullSizeFrame(),
				current.frameColor(), current.frameWidthMultiplier(), current.actionMarkerEnabled(),
				current.actionMarkerDurationSeconds(), current.acceptedMarkerColor(),
				current.rejectedMarkerColor(), current.counterStopSoundEnabled(),
				current.counterStopSoundVolume()
		);
	}

	private ClientAppearanceDraft withAppearance(
			boolean appearanceEnabled,
			boolean csCrosshairEnabled,
			CsCrosshairConfig crosshair,
			boolean vanillaDynamicSpread,
			boolean vanillaCenterDot,
			boolean blockTargetFrame,
			boolean showFullSizeFrame,
			int frameColor,
			float frameWidth,
			boolean actionMarker,
			double actionMarkerDuration,
			int acceptedMarkerColor,
			int rejectedMarkerColor,
			boolean counterStopSound,
			double counterStopSoundVolume
	) {
		return new ClientAppearanceDraft(original, new ClientAppearanceConfig(
				current.formatVersion(),
				appearanceEnabled,
				csCrosshairEnabled,
				crosshair,
				vanillaDynamicSpread,
				vanillaCenterDot,
				blockTargetFrame,
				showFullSizeFrame,
				frameColor,
				frameWidth,
				actionMarker,
				actionMarkerDuration,
				acceptedMarkerColor,
				rejectedMarkerColor,
				counterStopSound,
				counterStopSoundVolume
		));
	}
}
