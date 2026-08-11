package dev.reasonix.mygo.client;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.config.ClientAppearanceConfig;
import dev.reasonix.mygo.config.MyGoConfigException;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.util.Locale;

/** Client-owned presentation settings with immediate in-memory preview. */
final class ClientAppearanceConfigScreen extends Screen {
	private static final Component TITLE = Component.translatable(
			"mygo.config.appearance.title"
	);
	private final Screen parent;
	private final ClientConfigManager manager;
	private final ClientRuntimeState runtime;
	private final ClientAppearanceConfig original;
	private AppearanceDraft draft;
	private Component errorMessage;
	private boolean finished;

	ClientAppearanceConfigScreen(Screen parent) {
		super(TITLE);
		this.parent = parent;
		this.manager = MyGoClient.configManager();
		this.runtime = MyGoClient.runtime();
		this.original = manager.current();
		this.draft = new AppearanceDraft(original);
	}

	@Override
	protected void init() {
		addCenteredNote(
				Component.translatable("mygo.config.appearance.preview_note")
						.withStyle(ChatFormatting.GRAY),
				30,
				2
		);
		int totalWidth = Math.min(318, this.width - 20);
		int gap = 8;
		int columnWidth = (totalWidth - gap) / 2;
		int left = (this.width - totalWidth) / 2;
		int right = left + columnWidth + gap;
		int y = 52;

		addToggle(
				left,
				y,
				columnWidth,
				"mygo.config.appearance.enabled",
				draft.appearanceEnabled,
				value -> draft.appearanceEnabled = value
		);
		addToggle(
				right,
				y,
				columnWidth,
				"mygo.config.appearance.dynamic_spread",
				draft.dynamicSpreadEnabled,
				value -> draft.dynamicSpreadEnabled = value
		);
		addToggle(
				left,
				y + 24,
				columnWidth,
				"mygo.config.appearance.center_dot",
				draft.centerDotEnabled,
				value -> draft.centerDotEnabled = value
		);
		addToggle(
				right,
				y + 24,
				columnWidth,
				"mygo.config.appearance.target_frame",
				draft.blockTargetFrameEnabled,
				value -> draft.blockTargetFrameEnabled = value
		);
		addToggle(
				left,
				y + 48,
				columnWidth,
				"mygo.config.appearance.full_frame",
				draft.showFullSizeFrame,
				value -> draft.showFullSizeFrame = value
		);
		this.addRenderableWidget(new FrameWidthSlider(
				right,
				y + 48,
				columnWidth,
				draft.frameWidthMultiplier
		));
		addToggle(
				left,
				y + 72,
				columnWidth,
				"mygo.config.appearance.action_marker",
				draft.actionMarkerEnabled,
				value -> draft.actionMarkerEnabled = value
		);
		this.addRenderableWidget(new ActionMarkerDurationSlider(
				right,
				y + 72,
				columnWidth,
				draft.actionMarkerDurationSeconds
		));
		addCenteredNote(
				Component.translatable("mygo.config.appearance.future_note")
						.withStyle(ChatFormatting.GOLD),
				152,
				2
		);
		if (errorMessage != null) {
			addCenteredNote(errorMessage.copy().withStyle(ChatFormatting.RED), 172, 2);
		}

		int footerWidth = Math.min(318, this.width - 20);
		int footerButtonWidth = (footerWidth - gap * 2) / 3;
		int footerX = (this.width - footerWidth) / 2;
		int footerY = this.height - 28;
		this.addRenderableWidget(Button.builder(
				CommonComponents.GUI_DONE,
				button -> saveAndClose()
		).bounds(footerX, footerY, footerButtonWidth, 20).build());
		this.addRenderableWidget(Button.builder(
				Component.translatable("mygo.config.reset"),
				button -> resetDefaults()
		).bounds(
				footerX + footerButtonWidth + gap,
				footerY,
				footerButtonWidth,
				20
		).build());
		this.addRenderableWidget(Button.builder(
				CommonComponents.GUI_CANCEL,
				button -> cancelAndClose()
		).bounds(
				footerX + (footerButtonWidth + gap) * 2,
				footerY,
				footerButtonWidth,
				20
		).build());
	}

	private void addCenteredNote(Component message, int y, int maxRows) {
		MultiLineTextWidget note = new MultiLineTextWidget(message, this.font)
				.setMaxWidth(Math.max(100, this.width - 40))
				.setMaxRows(maxRows)
				.setCentered(true);
		note.setPosition((this.width - note.getWidth()) / 2, y);
		this.addRenderableOnly(note);
	}

	private void addToggle(
			int x,
			int y,
			int width,
			String translationKey,
			boolean initial,
			BooleanConsumer consumer
	) {
		this.addRenderableWidget(CycleButton.onOffBuilder(initial).create(
				x,
				y,
				width,
				20,
				Component.translatable(translationKey),
				(button, value) -> {
					consumer.accept(value);
					preview();
				}
		));
	}

	private void preview() {
		runtime.applyAppearance(draft.toConfig());
	}

	private void resetDefaults() {
		draft = new AppearanceDraft(ClientAppearanceConfig.defaults());
		preview();
		errorMessage = null;
		this.rebuildWidgets();
	}

	private void saveAndClose() {
		ClientAppearanceConfig replacement = draft.toConfig();
		try {
			manager.save(replacement);
			runtime.applyAppearance(replacement);
			finished = true;
			this.minecraft.gui.setScreen(parent);
		} catch (IOException | MyGoConfigException exception) {
			MyGo.LOGGER.error(
					"Failed to save client appearance configuration at {}",
					manager.path(),
					exception
			);
			draft = new AppearanceDraft(original);
			runtime.applyAppearance(original);
			errorMessage = Component.translatable(
					"mygo.config.appearance.save_failed"
			);
			this.rebuildWidgets();
		}
	}

	private void cancelAndClose() {
		rollbackPreview();
		this.minecraft.gui.setScreen(parent);
	}

	private void rollbackPreview() {
		if (!finished) {
			runtime.applyAppearance(original);
			finished = true;
		}
	}

	@Override
	public void onClose() {
		cancelAndClose();
	}

	@Override
	public void removed() {
		rollbackPreview();
	}

	@Override
	public void extractRenderState(
			GuiGraphicsExtractor graphics,
			int mouseX,
			int mouseY,
			float partialTick
	) {
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		graphics.centeredText(this.font, this.title, this.width / 2, 16, 0xFFFFFFFF);
	}

	@FunctionalInterface
	private interface BooleanConsumer {
		void accept(boolean value);
	}

	private final class FrameWidthSlider extends AbstractSliderButton {
		private static final double MINIMUM = 0.5;
		private static final double MAXIMUM = 3.0;

		private FrameWidthSlider(int x, int y, int width, float initial) {
			super(
					x,
					y,
					width,
					20,
					Component.empty(),
					clamp01((initial - MINIMUM) / (MAXIMUM - MINIMUM))
			);
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.translatable(
					"mygo.config.appearance.frame_width",
					String.format(Locale.ROOT, "%.1f", draft.frameWidthMultiplier)
			));
		}

		@Override
		protected void applyValue() {
			double raw = MINIMUM + this.value * (MAXIMUM - MINIMUM);
			draft.frameWidthMultiplier = (float) (Math.round(raw * 10.0) / 10.0);
			preview();
		}

		private static double clamp01(double value) {
			return Math.max(0.0, Math.min(1.0, value));
		}
	}

	private final class ActionMarkerDurationSlider extends AbstractSliderButton {
		private static final double MINIMUM = 0.05;
		private static final double MAXIMUM =
				ClientAppearanceConfig.MAX_ACTION_MARKER_DURATION_SECONDS;

		private ActionMarkerDurationSlider(int x, int y, int width, double initial) {
			super(
					x,
					y,
					width,
					20,
					Component.empty(),
					clamp01((initial - MINIMUM) / (MAXIMUM - MINIMUM))
			);
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.translatable(
					"mygo.config.appearance.action_marker_duration",
					String.format(Locale.ROOT, "%.2f", draft.actionMarkerDurationSeconds)
			));
		}

		@Override
		protected void applyValue() {
			double raw = MINIMUM + this.value * (MAXIMUM - MINIMUM);
			draft.actionMarkerDurationSeconds = Math.round(raw * 20.0) / 20.0;
			preview();
		}

		private static double clamp01(double value) {
			return Math.max(0.0, Math.min(1.0, value));
		}
	}

	private static final class AppearanceDraft {
		private final ClientAppearanceConfig base;
		private boolean appearanceEnabled;
		private boolean dynamicSpreadEnabled;
		private boolean centerDotEnabled;
		private boolean blockTargetFrameEnabled;
		private boolean showFullSizeFrame;
		private float frameWidthMultiplier;
		private boolean actionMarkerEnabled;
		private double actionMarkerDurationSeconds;

		private AppearanceDraft(ClientAppearanceConfig config) {
			base = config;
			appearanceEnabled = config.appearanceEnabled();
			dynamicSpreadEnabled = config.vanillaCrosshairDynamicSpreadEnabled();
			centerDotEnabled = config.centerDotEnabled();
			blockTargetFrameEnabled = config.blockTargetFrameEnabled();
			showFullSizeFrame = config.showFullSizeFrame();
			frameWidthMultiplier = config.frameWidthMultiplier();
			actionMarkerEnabled = config.actionMarkerEnabled();
			actionMarkerDurationSeconds = config.actionMarkerDurationSeconds();
		}

		private ClientAppearanceConfig toConfig() {
			return new ClientAppearanceConfig(
					base.formatVersion(),
					appearanceEnabled,
					base.csCrosshairEnabled(),
					base.csCrosshair(),
					dynamicSpreadEnabled,
					centerDotEnabled,
					blockTargetFrameEnabled,
					showFullSizeFrame,
					base.frameColor(),
					frameWidthMultiplier,
					actionMarkerEnabled,
					actionMarkerDurationSeconds,
					base.acceptedMarkerColor(),
					base.rejectedMarkerColor(),
					base.counterStopSoundEnabled(),
					base.counterStopSoundVolume()
			);
		}
	}
}
