package dev.reasonix.mygo.client;

import dev.reasonix.mygo.MyGo;
import dev.reasonix.mygo.client.protocol.ClientRuntimeState;
import dev.reasonix.mygo.config.ClientAppearanceConfig;
import dev.reasonix.mygo.config.CsCrosshairStyle;
import dev.reasonix.mygo.config.MyGoConfigException;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.ScrollableLayout;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

/** Client-owned presentation settings with immediate in-memory preview. */
final class ClientAppearanceConfigScreen extends Screen {
	private static final Component TITLE = Component.translatable(
			"mygo.config.appearance.title"
	);
	private static final int CONTROL_HEIGHT = 20;
	private static final int CONTROL_SPACING = 4;
	private static final int COLOR_SWATCH_SIZE = 20;
	private final Screen parent;
	private final ClientConfigManager manager;
	private final ClientRuntimeState runtime;
	private final EnumMap<ColorField, ArgbEditorState> colorEditors =
			new EnumMap<>(ColorField.class);
	private final EnumMap<ColorField, ColorEditorWidgets> colorWidgets =
			new EnumMap<>(ColorField.class);
	private final DeferredRebuildGate deferredRebuilds = new DeferredRebuildGate();
	private ClientAppearanceDraft draft;
	private Button doneButton;
	private ColorFocusSnapshot colorFocusSnapshot;
	private Component errorMessage;
	private boolean finished;

	ClientAppearanceConfigScreen(Screen parent) {
		super(TITLE);
		this.parent = parent;
		this.manager = MyGoClient.configManager();
		this.runtime = MyGoClient.runtime();
		ClientAppearanceConfig current = manager.current();
		this.draft = ClientAppearanceDraft.from(current);
		setColorEditorsFrom(current);
	}

	@Override
	protected void init() {
		colorWidgets.clear();
		addCenteredNote(
				Component.translatable("mygo.config.appearance.preview_note")
						.withStyle(ChatFormatting.GRAY),
				28,
				1
		);

		int totalWidth = Math.min(330, this.width - 24);
		int contentWidth = Math.max(120, totalWidth - 14);
		int scrollTop = 44;
		int scrollHeight = Math.max(40, this.height - scrollTop - 42);
		LinearLayout content = LinearLayout.vertical().spacing(CONTROL_SPACING);
		ClientAppearanceConfig current = draft.toConfig();

		content.addChild(toggle(
				contentWidth,
				"mygo.config.appearance.enabled",
				current.appearanceEnabled(),
				ClientAppearanceDraft::withAppearanceEnabled,
				true
		));
		content.addChild(toggle(
				contentWidth,
				"mygo.config.appearance.cs.enabled",
				current.csCrosshairEnabled(),
				ClientAppearanceDraft::withCsCrosshairEnabled,
				true
		));

		CycleButton<CsCrosshairStyle> style = CycleButton
				.builder(ClientAppearanceConfigScreen::styleName, current.csCrosshair().style())
				.withValues(List.of(CsCrosshairStyle.values()))
				.create(
						0,
						0,
						contentWidth,
						CONTROL_HEIGHT,
						Component.translatable("mygo.config.appearance.cs.style"),
						styleLayoutChangeCallback()
				);
		style.active = current.csCrosshairEnabled();
		content.addChild(style);

		content.addChild(slider(
				contentWidth,
				"mygo.config.appearance.cs.length",
				0.5,
				32.0,
				0.5,
				1,
				current.csCrosshair().length(),
				() -> draft.toConfig().csCrosshair().length(),
				value -> draft.withLength(value),
				current.csCrosshairEnabled()
		));
		content.addChild(slider(
				contentWidth,
				"mygo.config.appearance.cs.thickness",
				1.0,
				8.0,
				1.0,
				0,
				current.csCrosshair().thickness(),
				() -> draft.toConfig().csCrosshair().thickness(),
				value -> draft.withThickness(value),
				current.csCrosshairEnabled()
		));
		content.addChild(slider(
				contentWidth,
				"mygo.config.appearance.cs.gap",
				-8.0,
				32.0,
				1.0,
				0,
				current.csCrosshair().gap(),
				() -> draft.toConfig().csCrosshair().gap(),
				value -> draft.withGap(value),
				current.csCrosshairEnabled()
		));
		content.addChild(colorEditor(
				contentWidth,
				ColorField.CS_BODY,
				"mygo.config.appearance.cs.color"
		));
		content.addChild(toggle(
				contentWidth,
				"mygo.config.appearance.cs.t_style",
				current.csCrosshair().tStyle(),
				ClientAppearanceDraft::withTStyle,
				current.csCrosshairEnabled()
		));
		content.addChild(toggle(
				contentWidth,
				"mygo.config.appearance.cs.center_dot",
				current.csCrosshair().centerDot(),
				ClientAppearanceDraft::withCsCenterDot,
				current.csCrosshairEnabled()
		));
		content.addChild(toggle(
				contentWidth,
				"mygo.config.appearance.cs.outline",
				current.csCrosshair().outline(),
				ClientAppearanceDraft::withOutline,
				current.csCrosshairEnabled()
		));
		content.addChild(colorEditor(
				contentWidth,
				ColorField.CS_OUTLINE,
				"mygo.config.appearance.cs.outline_color"
		));
		content.addChild(note(
				"mygo.config.appearance.cs.style5_note",
				contentWidth,
				ChatFormatting.GRAY
		));
		AbstractWidget vanillaSpread = toggle(
				contentWidth,
				"mygo.config.appearance.dynamic_spread",
				current.vanillaCrosshairDynamicSpreadEnabled(),
				ClientAppearanceDraft::withVanillaDynamicSpread,
				!current.csCrosshairEnabled()
		);
		content.addChild(vanillaSpread);
		AbstractWidget vanillaDot = toggle(
				contentWidth,
				"mygo.config.appearance.center_dot",
				current.centerDotEnabled(),
				ClientAppearanceDraft::withVanillaCenterDot,
				!current.csCrosshairEnabled()
		);
		content.addChild(vanillaDot);

		content.addChild(toggle(
				contentWidth,
				"mygo.config.appearance.target_frame",
				current.blockTargetFrameEnabled(),
				ClientAppearanceDraft::withBlockTargetFrame,
				true
		));
		content.addChild(toggle(
				contentWidth,
				"mygo.config.appearance.full_frame",
				current.showFullSizeFrame(),
				ClientAppearanceDraft::withFullSizeFrame,
				true
		));
		content.addChild(slider(
				contentWidth,
				"mygo.config.appearance.frame_width",
				0.5,
				3.0,
				0.1,
				1,
				current.frameWidthMultiplier(),
				() -> draft.toConfig().frameWidthMultiplier(),
				value -> draft.withFrameWidth((float) value),
				true
		));
		content.addChild(colorEditor(
				contentWidth,
				ColorField.FRAME,
				"mygo.config.appearance.frame_color"
		));
		content.addChild(toggle(
				contentWidth,
				"mygo.config.appearance.action_marker",
				current.actionMarkerEnabled(),
				ClientAppearanceDraft::withActionMarker,
				true
		));
		content.addChild(slider(
				contentWidth,
				"mygo.config.appearance.action_marker_duration",
				0.05,
				ClientAppearanceConfig.MAX_ACTION_MARKER_DURATION_SECONDS,
				0.05,
				2,
				current.actionMarkerDurationSeconds(),
				() -> draft.toConfig().actionMarkerDurationSeconds(),
				liveDoubleUpdate(
						() -> draft,
						ClientAppearanceDraft::withActionMarkerDuration
				),
				true
		));
		content.addChild(colorEditor(
				contentWidth,
				ColorField.ACCEPTED_MARKER,
				"mygo.config.appearance.accepted_marker_color"
		));
		content.addChild(colorEditor(
				contentWidth,
				ColorField.REJECTED_MARKER,
				"mygo.config.appearance.rejected_marker_color"
		));
		content.addChild(toggle(
				contentWidth,
				"mygo.config.appearance.counter_stop_sound",
				current.counterStopSoundEnabled(),
				ClientAppearanceDraft::withCounterStopSoundEnabled,
				true
		));
		content.addChild(slider(
				contentWidth,
				"mygo.config.appearance.counter_stop_sound_volume",
				0.0,
				1.0,
				0.05,
				2,
				current.counterStopSoundVolume(),
				() -> draft.toConfig().counterStopSoundVolume(),
				liveDoubleUpdate(
						() -> draft,
						ClientAppearanceDraft::withCounterStopSoundVolume
				),
				true
		));

		if (errorMessage != null) {
			content.addChild(new MultiLineTextWidget(
					errorMessage.copy().withStyle(ChatFormatting.RED),
					this.font
			).setMaxWidth(contentWidth).setCentered(true));
		}

		ScrollableLayout scroll = new ScrollableLayout(this.minecraft, content, scrollHeight);
		scroll.setMinWidth(totalWidth);
		scroll.arrangeElements();
		scroll.setPosition((this.width - scroll.getWidth()) / 2, scrollTop);
		scroll.visitWidgets(this::addRenderableWidget);

		addFooter();
	}

	private void addFooter() {
		int gap = 8;
		int footerWidth = Math.min(330, this.width - 24);
		int buttonWidth = (footerWidth - gap * 2) / 3;
		int x = (this.width - footerWidth) / 2;
		int y = this.height - 28;
		doneButton = this.addRenderableWidget(Button.builder(
				CommonComponents.GUI_DONE,
				button -> saveAndClose()
		).bounds(x, y, buttonWidth, CONTROL_HEIGHT).build());
		doneButton.active = allColorEditorsValid();
		this.addRenderableWidget(Button.builder(
				Component.translatable("mygo.config.reset"),
				button -> resetDefaults()
		).bounds(x + buttonWidth + gap, y, buttonWidth, CONTROL_HEIGHT).build());
		this.addRenderableWidget(Button.builder(
				CommonComponents.GUI_CANCEL,
				button -> cancelAndClose()
		).bounds(x + (buttonWidth + gap) * 2, y, buttonWidth, CONTROL_HEIGHT).build());
	}

	private LinearLayout colorEditor(int width, ColorField field, String translationKey) {
		Component label = Component.translatable(translationKey);
		ArgbEditorState state = colorEditors.get(field);
		MultiLineTextWidget labelWidget = new MultiLineTextWidget(label, this.font)
				.setMaxWidth(width);
		ColorEditBox input = new ColorEditBox(
				this.font,
				width - COLOR_SWATCH_SIZE - CONTROL_SPACING,
				CONTROL_HEIGHT,
				label
		);
		input.setMaxLength(32);
		input.setValue(state.rawText());

		ColorSwatch swatch = new ColorSwatch(label, state.lastValidArgb(), !state.valid());
		MultiLineTextWidget error = new MultiLineTextWidget(
				Component.translatable("mygo.config.appearance.color_error")
						.withStyle(ChatFormatting.RED),
				this.font
		).setMaxWidth(width);
		error.visible = !state.valid();
		colorWidgets.put(field, new ColorEditorWidgets(input, swatch, error));

		input.setResponder(rawText -> {
			ArgbEditorState.EditResult result = colorEditors.get(field).edit(rawText);
			colorEditors.put(field, result.state());
			updateColorWidgets(field);
			if (result.acceptedArgb().isPresent()) {
				int argb = result.acceptedArgb().getAsInt();
				draft = switch (field) {
					case CS_BODY -> draft.withCsColor(argb);
					case CS_OUTLINE -> draft.withCsOutlineColor(argb);
					case FRAME -> draft.withFrameColor(argb);
					case ACCEPTED_MARKER -> draft.withAcceptedMarkerColor(argb);
					case REJECTED_MARKER -> draft.withRejectedMarkerColor(argb);
				};
				preview();
			}
			doneButton.active = allColorEditorsValid();
		});

		LinearLayout inputRow = LinearLayout.horizontal().spacing(CONTROL_SPACING);
		inputRow.addChild(input);
		inputRow.addChild(swatch);
		LinearLayout editor = LinearLayout.vertical().spacing(1);
		editor.addChild(labelWidget);
		editor.addChild(inputRow);
		editor.addChild(error);
		return editor;
	}

	private void updateColorWidgets(ColorField field) {
		ArgbEditorState state = colorEditors.get(field);
		ColorEditorWidgets widgets = colorWidgets.get(field);
		widgets.swatch().setState(state.lastValidArgb(), !state.valid());
		widgets.error().visible = !state.valid();
	}

	private boolean allColorEditorsValid() {
		for (ColorField field : ColorField.values()) {
			ArgbEditorState state = colorEditors.get(field);
			if (state == null || !state.valid()) {
				return false;
			}
		}
		return true;
	}

	private void setColorEditorsFrom(ClientAppearanceConfig config) {
		colorEditors.put(ColorField.CS_BODY, ArgbEditorState.fromArgb(
				config.csCrosshair().colorArgb()
		));
		colorEditors.put(ColorField.CS_OUTLINE, ArgbEditorState.fromArgb(
				config.csCrosshair().outlineColorArgb()
		));
		colorEditors.put(ColorField.FRAME, ArgbEditorState.fromArgb(config.frameColor()));
		colorEditors.put(ColorField.ACCEPTED_MARKER, ArgbEditorState.fromArgb(
				config.acceptedMarkerColor()
		));
		colorEditors.put(ColorField.REJECTED_MARKER, ArgbEditorState.fromArgb(
				config.rejectedMarkerColor()
		));
	}

	@Override
	protected void rebuildWidgets() {
		colorFocusSnapshot = null;
		try {
			rebuildWithFocusLifecycle(
					this,
					this::captureColorFocus,
					() -> super.rebuildWidgets(),
					this::replacementColorInput,
					this::changeFocus,
					this::restoreColorSelection
			);
		} finally {
			colorFocusSnapshot = null;
		}
	}

	private ColorFocusSnapshot captureColorFocus(GuiEventListener focused) {
		for (ColorField field : ColorField.values()) {
			ColorEditorWidgets widgets = colorWidgets.get(field);
			if (widgets != null && widgets.input() == focused) {
				colorFocusSnapshot = new ColorFocusSnapshot(
						field,
						widgets.input().getCursorPosition(),
						widgets.input().getHighlightPos()
				);
				return colorFocusSnapshot;
			}
		}
		return null;
	}

	private GuiEventListener replacementColorInput(ColorFocusSnapshot snapshot) {
		ColorEditorWidgets widgets = colorWidgets.get(snapshot.field());
		return widgets == null ? null : widgets.input();
	}

	private void restoreColorSelection(
			ColorFocusSnapshot snapshot,
			GuiEventListener focused
	) {
		EditBox input = (EditBox) focused;
		int textLength = input.getValue().length();
		input.setCursorPosition(clampTextIndex(snapshot.cursor(), textLength));
		input.setHighlightPos(clampTextIndex(snapshot.highlight(), textLength));
	}

	static <S> void rebuildWithFocusLifecycle(
			ContainerEventHandler root,
			Function<GuiEventListener, S> capture,
			Runnable rebuild,
			Function<S, ? extends GuiEventListener> replacement,
			Consumer<ComponentPath> applyFocus,
			BiConsumer<S, GuiEventListener> afterFocus
	) {
		FocusedElement focusedElement = focusedElement(root);
		S snapshot = focusedElement.leaf() == null
				? null
				: capture.apply(focusedElement.leaf());
		rebuild.run();
		if (focusedElement.scrollArea() != null) {
			AbstractScrollArea replacementScrollArea = scrollArea(root);
			if (replacementScrollArea != null) {
				replacementScrollArea.setScrollAmount(focusedElement.scrollAmount());
			}
		}
		if (snapshot == null) {
			return;
		}

		GuiEventListener focused = replacement.apply(snapshot);
		if (focused == null) {
			return;
		}
		FocusTarget focusTarget = focusTarget(root, focused);
		if (focusTarget == null) {
			return;
		}

		applyFocus.accept(focusTarget.path());
		if (focusTarget.scrollArea() != null) {
			ensureVisible(focusTarget.scrollArea(), focused);
		}
		afterFocus.accept(snapshot, focused);
	}

	static <T> Consumer<T> deferredLayoutChange(
			Consumer<T> change,
			DeferredRebuildGate gate,
			LayoutChangeKind kind
	) {
		Objects.requireNonNull(change, "change");
		Objects.requireNonNull(gate, "gate");
		Objects.requireNonNull(kind, "kind");
		return value -> {
			change.accept(value);
			gate.request(kind);
		};
	}

	private CycleButton.OnValueChange<CsCrosshairStyle> styleLayoutChangeCallback() {
		Consumer<CsCrosshairStyle> changeStyle = deferredLayoutChange(
				value -> {
					draft = draft.withStyle(value);
					preview();
				},
				deferredRebuilds,
				LayoutChangeKind.STYLE
		);
		return (button, value) -> changeStyle.accept(value);
	}

	private static FocusedElement focusedElement(ContainerEventHandler root) {
		GuiEventListener focused = root.getFocused();
		AbstractScrollArea activeScrollArea = null;
		double scrollAmount = 0.0;
		while (focused != null) {
			if (focused instanceof AbstractScrollArea scrollArea) {
				activeScrollArea = scrollArea;
				scrollAmount = scrollArea.scrollAmount();
			}
			if (!(focused instanceof ContainerEventHandler nested)
					|| nested.getFocused() == null) {
				break;
			}
			focused = nested.getFocused();
		}
		return new FocusedElement(focused, activeScrollArea, scrollAmount);
	}

	private static AbstractScrollArea scrollArea(ContainerEventHandler container) {
		if (container instanceof AbstractScrollArea scrollArea) {
			return scrollArea;
		}
		for (GuiEventListener child : container.children()) {
			if (child instanceof AbstractScrollArea scrollArea) {
				return scrollArea;
			}
			if (child instanceof ContainerEventHandler nested) {
				AbstractScrollArea scrollArea = scrollArea(nested);
				if (scrollArea != null) {
					return scrollArea;
				}
			}
		}
		return null;
	}

	private static FocusTarget focusTarget(
			ContainerEventHandler container,
			GuiEventListener target
	) {
		for (GuiEventListener child : container.children()) {
			FocusTarget childTarget;
			if (child == target) {
				childTarget = new FocusTarget(ComponentPath.leaf(child), null);
			} else if (child instanceof ContainerEventHandler nested) {
				childTarget = focusTarget(nested, target);
			} else {
				childTarget = null;
			}
			if (childTarget != null) {
				AbstractScrollArea scrollArea = childTarget.scrollArea();
				if (scrollArea == null && container instanceof AbstractScrollArea area) {
					scrollArea = area;
				}
				return new FocusTarget(
						ComponentPath.path(container, childTarget.path()),
						scrollArea
				);
			}
		}
		return null;
	}

	private static void ensureVisible(
			AbstractScrollArea scrollArea,
			GuiEventListener focused
	) {
		ScreenRectangle viewport = scrollArea.getRectangle();
		ScreenRectangle focusedRectangle = focused.getRectangle();
		int topDelta = focusedRectangle.top() - viewport.top();
		int bottomDelta = focusedRectangle.bottom() - viewport.bottom();
		if (topDelta < 0) {
			scrollArea.setScrollAmount(scrollArea.scrollAmount() + topDelta);
		} else if (bottomDelta > 0) {
			scrollArea.setScrollAmount(scrollArea.scrollAmount() + bottomDelta);
		}
	}

	private static int clampTextIndex(int index, int textLength) {
		return Math.max(0, Math.min(index, textLength));
	}

	private AbstractWidget toggle(
			int width,
			String translationKey,
			boolean initial,
			BiFunction<ClientAppearanceDraft, Boolean, ClientAppearanceDraft> update,
			boolean active
	) {
		CycleButton<Boolean> button = CycleButton.onOffBuilder(initial).create(
				0,
				0,
				width,
				CONTROL_HEIGHT,
				Component.translatable(translationKey),
				booleanToggleLayoutChangeCallback(update)
		);
		button.active = active;
		return button;
	}

	private CycleButton.OnValueChange<Boolean> booleanToggleLayoutChangeCallback(
			BiFunction<ClientAppearanceDraft, Boolean, ClientAppearanceDraft> update
	) {
		Consumer<Boolean> changeToggle = deferredLayoutChange(
				value -> {
					draft = update.apply(draft, value);
					preview();
				},
				deferredRebuilds,
				LayoutChangeKind.BOOLEAN_TOGGLE
		);
		return (button, value) -> changeToggle.accept(value);
	}

	private AbstractWidget slider(
			int width,
			String translationKey,
			double minimum,
			double maximum,
			double step,
			int decimals,
			double initial,
			DoubleSupplier currentValue,
			DoubleFunction<ClientAppearanceDraft> update,
			boolean active
	) {
		SteppedSlider slider = new SteppedSlider(
				width,
				translationKey,
				minimum,
				maximum,
				step,
				decimals,
				initial,
				currentValue,
				update
		);
		slider.active = active;
		return slider;
	}

	static DoubleFunction<ClientAppearanceDraft> liveDoubleUpdate(
			Supplier<ClientAppearanceDraft> currentDraft,
			BiFunction<ClientAppearanceDraft, Double, ClientAppearanceDraft> update
	) {
		return value -> update.apply(currentDraft.get(), value);
	}

	private MultiLineTextWidget note(String key, int width, ChatFormatting formatting) {
		return new MultiLineTextWidget(
				Component.translatable(key).withStyle(formatting),
				this.font
		).setMaxWidth(width).setCentered(true);
	}

	private void addCenteredNote(Component message, int y, int maxRows) {
		MultiLineTextWidget note = new MultiLineTextWidget(message, this.font)
				.setMaxWidth(Math.max(100, this.width - 40))
				.setMaxRows(maxRows)
				.setCentered(true);
		note.setPosition((this.width - note.getWidth()) / 2, y);
		this.addRenderableOnly(note);
	}

	private void preview() {
		runtime.applyAppearance(draft.toConfig());
	}

	private void resetDefaults() {
		deferredRebuilds.cancel();
		draft = draft.reset();
		setColorEditorsFrom(draft.toConfig());
		colorFocusSnapshot = null;
		clearFocus();
		errorMessage = null;
		preview();
		this.rebuildWidgets();
	}

	private void saveAndClose() {
		if (!allColorEditorsValid()) {
			return;
		}
		ClientAppearanceConfig replacement = draft.toConfig();
		try {
			manager.save(replacement);
			runtime.applyAppearance(replacement);
			finished = true;
			this.minecraft.gui.setScreen(parent);
		} catch (IOException | MyGoConfigException exception) {
			deferredRebuilds.cancel();
			MyGo.LOGGER.error(
					"Failed to save client appearance configuration at {}",
					manager.path(),
					exception
			);
			ClientAppearanceConfig original = draft.cancelledConfig();
			draft = ClientAppearanceDraft.from(original);
			setColorEditorsFrom(original);
			colorFocusSnapshot = null;
			clearFocus();
			runtime.applyAppearance(original);
			errorMessage = Component.translatable("mygo.config.appearance.save_failed");
			this.rebuildWidgets();
		}
	}

	private void cancelAndClose() {
		rollbackPreview();
		this.minecraft.gui.setScreen(parent);
	}

	private void rollbackPreview() {
		if (!finished) {
			runtime.applyAppearance(draft.cancelledConfig());
			finished = true;
		}
	}

	@Override
	public void onClose() {
		cancelAndClose();
	}

	@Override
	public void tick() {
		super.tick();
		deferredRebuilds.drain(
				this.minecraft.gui.screen() == this,
				this::rebuildWidgets
		);
	}

	@Override
	public void removed() {
		deferredRebuilds.cancel();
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
		graphics.centeredText(this.font, this.title, this.width / 2, 12, 0xFFFFFFFF);
	}

	private static Component styleName(CsCrosshairStyle style) {
		return Component.translatable(switch (style) {
			case STYLE_2_SPLIT -> "mygo.config.appearance.cs.style_2";
			case STYLE_3_DYNAMIC -> "mygo.config.appearance.cs.style_3";
			case STYLE_4_STATIC -> "mygo.config.appearance.cs.style_4";
			case STYLE_5_LEGACY -> "mygo.config.appearance.cs.style_5";
		});
	}

	private enum ColorField {
		CS_BODY,
		CS_OUTLINE,
		FRAME,
		ACCEPTED_MARKER,
		REJECTED_MARKER
	}

	enum LayoutChangeKind {
		STYLE,
		BOOLEAN_TOGGLE
	}

	static final class DeferredRebuildGate {
		private boolean requested;

		void request(LayoutChangeKind kind) {
			Objects.requireNonNull(kind, "kind");
			requested = true;
		}

		void drain(boolean screenCurrent, Runnable rebuild) {
			Objects.requireNonNull(rebuild, "rebuild");
			boolean shouldRebuild = requested && screenCurrent;
			requested = false;
			if (shouldRebuild) {
				rebuild.run();
			}
		}

		void cancel() {
			requested = false;
		}
	}

	private record ColorEditorWidgets(
			ColorEditBox input,
			ColorSwatch swatch,
			MultiLineTextWidget error
	) {
	}

	private record ColorFocusSnapshot(ColorField field, int cursor, int highlight) {
	}

	private record FocusedElement(
			GuiEventListener leaf,
			AbstractScrollArea scrollArea,
			double scrollAmount
	) {
	}

	private record FocusTarget(ComponentPath path, AbstractScrollArea scrollArea) {
	}

	private static final class ColorEditBox extends EditBox {
		private int highlightPosition;

		private ColorEditBox(Font font, int width, int height, Component label) {
			super(font, width, height, label);
		}

		@Override
		public void setHighlightPos(int position) {
			super.setHighlightPos(position);
			highlightPosition = clampTextIndex(position, getValue().length());
		}

		private int getHighlightPos() {
			return highlightPosition;
		}
	}

	private static final class ColorSwatch extends AbstractWidget {
		private int lastValidArgb;
		private boolean invalid;

		private ColorSwatch(Component label, int lastValidArgb, boolean invalid) {
			super(0, 0, COLOR_SWATCH_SIZE, COLOR_SWATCH_SIZE, label);
			setState(lastValidArgb, invalid);
		}

		private void setState(int lastValidArgb, boolean invalid) {
			this.lastValidArgb = lastValidArgb;
			this.invalid = invalid;
		}

		@Override
		protected void extractWidgetRenderState(
				GuiGraphicsExtractor graphics,
				int mouseX,
				int mouseY,
				float partialTick
		) {
			int left = getX() + 1;
			int top = getY() + 1;
			int right = getRight() - 1;
			int bottom = getBottom() - 1;
			int middleX = (left + right) / 2;
			int middleY = (top + bottom) / 2;
			graphics.fill(left, top, middleX, middleY, 0xFFC0C0C0);
			graphics.fill(middleX, top, right, middleY, 0xFFFFFFFF);
			graphics.fill(left, middleY, middleX, bottom, 0xFFFFFFFF);
			graphics.fill(middleX, middleY, right, bottom, 0xFFC0C0C0);
			graphics.fill(left, top, right, bottom, lastValidArgb);
			graphics.outline(
					getX(),
					getY(),
					getWidth(),
					getHeight(),
					invalid ? 0xFFFF5555 : 0xFF808080
			);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
			output.add(NarratedElementType.TITLE, getMessage());
		}
	}

	private final class SteppedSlider extends AbstractSliderButton {
		private final String translationKey;
		private final double minimum;
		private final double maximum;
		private final double step;
		private final int decimals;
		private final DoubleSupplier currentValue;
		private final DoubleFunction<ClientAppearanceDraft> update;

		private SteppedSlider(
				int width,
				String translationKey,
				double minimum,
				double maximum,
				double step,
				int decimals,
				double initial,
				DoubleSupplier currentValue,
				DoubleFunction<ClientAppearanceDraft> update
		) {
			super(
					0,
					0,
					width,
					CONTROL_HEIGHT,
					Component.empty(),
					clamp01((initial - minimum) / (maximum - minimum))
			);
			this.translationKey = translationKey;
			this.minimum = minimum;
			this.maximum = maximum;
			this.step = step;
			this.decimals = decimals;
			this.currentValue = currentValue;
			this.update = update;
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.translatable(
					translationKey,
					String.format(Locale.ROOT, "%." + decimals + "f", currentValue.getAsDouble())
			));
		}

		@Override
		protected void applyValue() {
			double raw = minimum + this.value * (maximum - minimum);
			double stepped = minimum + Math.round((raw - minimum) / step) * step;
			stepped = Math.max(minimum, Math.min(maximum, stepped));
			draft = update.apply(stepped);
			preview();
		}

		private static double clamp01(double value) {
			return Math.max(0.0, Math.min(1.0, value));
		}
	}
}
