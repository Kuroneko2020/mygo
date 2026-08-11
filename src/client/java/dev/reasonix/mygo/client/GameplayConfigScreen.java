package dev.reasonix.mygo.client;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.config.GameplayConfig;
import dev.reasonix.mygo.config.MyGoConfigException;
import dev.reasonix.mygo.config.MyGoConfigs;
import dev.reasonix.mygo.target.BlockTargetProfile;
import dev.reasonix.mygo.target.BlockTargetRegionMode;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/** Local/single-player gameplay settings staged strictly for a full restart. */
final class GameplayConfigScreen extends Screen {
	private static final Component TITLE = Component.translatable(
			"mygo.config.gameplay.title"
	);
	private final Screen parent;
	private final boolean remoteConnection;
	private final boolean remoteConfigAvailable;
	private GameplayDraft draft;
	private Component errorMessage;
	private boolean editable;

	GameplayConfigScreen(Screen parent) {
		super(TITLE);
		this.parent = parent;
		remoteConnection = this.minecraft.getConnection() != null
				&& !this.minecraft.isLocalServer();
		ClientRuntimeState.Snapshot snapshot = MyGoClient.runtime().snapshot();
		remoteConfigAvailable = remoteConnection
				&& snapshot.configRevision() > 0L
				&& snapshot.authorityEpoch() > 0L;
		GameplayConfig shown = remoteConfigAvailable
				? snapshot.gameplayConfig()
				: MyGoConfigs.gameplayForNextRestart();
		this.draft = new GameplayDraft(shown);
	}

	@Override
	protected void init() {
		editable = !remoteConnection;
		boolean showSettings = editable || remoteConfigAvailable;
		if (editable) {
			addCenteredNote(
					Component.translatable("mygo.config.gameplay.restart_note")
							.withStyle(ChatFormatting.GOLD),
					30,
					2
			);
			addCenteredNote(
					Component.translatable("mygo.config.gameplay.local_note")
							.withStyle(ChatFormatting.GRAY),
					48,
					2
			);
		} else if (remoteConfigAvailable) {
			addCenteredNote(
					Component.translatable("mygo.config.gameplay.remote_read_only")
							.withStyle(ChatFormatting.GOLD),
					36,
					2
			);
		} else {
			addCenteredNote(
					Component.translatable("mygo.config.gameplay.remote_unavailable")
							.withStyle(ChatFormatting.RED),
					52,
					3
			);
		}

		int totalWidth = Math.min(318, this.width - 20);
		int gap = 8;
		int columnWidth = (totalWidth - gap) / 2;
		int left = (this.width - totalWidth) / 2;
		int right = left + columnWidth + gap;
		int y = editable ? 72 : 58;

		if (showSettings) {
			addToggle(
				left,
				y,
				columnWidth,
				"mygo.config.gameplay.enabled",
				draft.gameplayEnabled,
				value -> draft.gameplayEnabled = value
			);
			addToggle(
				right,
				y,
				columnWidth,
				"mygo.config.gameplay.left_random",
				draft.leftClickRandomizationEnabled,
				value -> draft.leftClickRandomizationEnabled = value
			);
			addToggle(
				left,
				y + 24,
				columnWidth,
				"mygo.config.gameplay.right_random",
				draft.rightClickRandomizationEnabled,
				value -> draft.rightClickRandomizationEnabled = value
			);
			CycleButton<BlockTargetRegionMode> modeButton = CycleButton.builder(
				GameplayConfigScreen::modeName,
				draft.targetMode
		).withValues(List.of(BlockTargetRegionMode.values())).create(
				right,
				y + 24,
				columnWidth,
				20,
				Component.translatable("mygo.config.gameplay.target_mode"),
				(button, value) -> draft.targetMode = value
			);
			addEditableWidget(modeButton);

			addEditableWidget(new SideRatioSlider(
				left,
				y + 48,
				columnWidth,
				draft.dynamicMinimumSideLengthRatio,
				true
			));
			addEditableWidget(new SideRatioSlider(
				right,
				y + 48,
				columnWidth,
				draft.fixedSideLengthRatio,
				false
			));
		}

		if (editable) {
			addCenteredNote(
					Component.translatable("mygo.config.gameplay.future_note")
							.withStyle(ChatFormatting.GRAY),
					148,
					2
			);
		}
		if (errorMessage != null) {
			addCenteredNote(errorMessage.copy().withStyle(ChatFormatting.RED), 168, 2);
		}

		int footerWidth = Math.min(318, this.width - 20);
		int footerX = (this.width - footerWidth) / 2;
		int footerY = this.height - 28;
		if (!editable) {
			this.addRenderableWidget(Button.builder(
					CommonComponents.GUI_DONE,
					button -> this.onClose()
			).bounds(footerX, footerY, footerWidth, 20).build());
			return;
		}

		int footerButtonWidth = (footerWidth - gap * 2) / 3;
		Button save = Button.builder(
				CommonComponents.GUI_DONE,
				button -> saveAndClose()
		).bounds(footerX, footerY, footerButtonWidth, 20).build();
		this.addRenderableWidget(save);
		Button reset = Button.builder(
				Component.translatable("mygo.config.reset"),
				button -> resetDefaults()
		).bounds(
				footerX + footerButtonWidth + gap,
				footerY,
				footerButtonWidth,
				20
		).build();
		this.addRenderableWidget(reset);
		this.addRenderableWidget(Button.builder(
				CommonComponents.GUI_CANCEL,
				button -> this.onClose()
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
		CycleButton<Boolean> toggle = CycleButton.onOffBuilder(initial).create(
				x,
				y,
				width,
				20,
				Component.translatable(translationKey),
				(button, value) -> consumer.accept(value)
		);
		addEditableWidget(toggle);
	}

	private <T extends AbstractWidget> T addEditableWidget(T widget) {
		widget.active = editable;
		return this.addRenderableWidget(widget);
	}

	private void resetDefaults() {
		draft = new GameplayDraft(GameplayConfig.defaults());
		errorMessage = null;
		this.rebuildWidgets();
	}

	private void saveAndClose() {
		try {
			MyGoConfigs.saveGameplayForNextRestart(draft.toConfig());
			this.minecraft.gui.setScreen(parent);
		} catch (IOException | MyGoConfigException exception) {
			MyGo.LOGGER.error(
					"Failed to stage gameplay configuration at {}",
					MyGoConfigs.gameplayPath(),
					exception
			);
			errorMessage = Component.translatable("mygo.config.gameplay.save_failed");
			this.rebuildWidgets();
		}
	}

	private static Component modeName(BlockTargetRegionMode mode) {
		return Component.translatable(
				"mygo.config.gameplay.target_mode." + mode.name().toLowerCase(Locale.ROOT)
		);
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(parent);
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

	private final class SideRatioSlider extends AbstractSliderButton {
		private static final double MINIMUM = 0.10;
		private static final double MAXIMUM = 1.00;
		private final boolean dynamic;

		private SideRatioSlider(
				int x,
				int y,
				int width,
				double initial,
				boolean dynamic
		) {
			super(
					x,
					y,
					width,
					20,
					Component.empty(),
					clamp01((initial - MINIMUM) / (MAXIMUM - MINIMUM))
			);
			this.dynamic = dynamic;
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			double ratio = dynamic
					? draft.dynamicMinimumSideLengthRatio
					: draft.fixedSideLengthRatio;
			setMessage(Component.translatable(
					dynamic
							? "mygo.config.gameplay.dynamic_side"
							: "mygo.config.gameplay.fixed_side",
					String.format(Locale.ROOT, "%.2f", ratio)
			));
		}

		@Override
		protected void applyValue() {
			double raw = MINIMUM + this.value * (MAXIMUM - MINIMUM);
			double ratio = Math.round(raw * 20.0) / 20.0;
			if (dynamic) {
				draft.dynamicMinimumSideLengthRatio = ratio;
			} else {
				draft.fixedSideLengthRatio = ratio;
			}
		}

		private static double clamp01(double value) {
			return Math.max(0.0, Math.min(1.0, value));
		}
	}

	private static final class GameplayDraft {
		private final GameplayConfig base;
		private boolean gameplayEnabled;
		private boolean leftClickRandomizationEnabled;
		private boolean rightClickRandomizationEnabled;
		private BlockTargetRegionMode targetMode;
		private double dynamicMinimumSideLengthRatio;
		private double fixedSideLengthRatio;

		private GameplayDraft(GameplayConfig config) {
			base = config;
			gameplayEnabled = config.gameplayEnabled();
			leftClickRandomizationEnabled = config.leftClickRandomizationEnabled();
			rightClickRandomizationEnabled = config.rightClickRandomizationEnabled();
			targetMode = config.blockTarget().mode();
			dynamicMinimumSideLengthRatio = config
					.blockTarget()
					.dynamicMinimumSideLengthRatio();
			fixedSideLengthRatio = config.blockTarget().fixedSideLengthRatio();
		}

		private GameplayConfig toConfig() {
			return new GameplayConfig(
					base.formatVersion(),
					gameplayEnabled,
					leftClickRandomizationEnabled,
					rightClickRandomizationEnabled,
					base.accuracy(),
					new BlockTargetProfile(
							targetMode,
							dynamicMinimumSideLengthRatio,
							fixedSideLengthRatio
					)
			);
		}
	}
}
