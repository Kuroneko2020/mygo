package dev.reasonix.mygo.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** Landing page shared by Mod Menu and any future direct entrypoint. */
final class MyGoConfigScreen extends Screen {
	private static final Component TITLE = Component.translatable("mygo.config.title");
	private final Screen parent;

	MyGoConfigScreen(Screen parent) {
		super(TITLE);
		this.parent = parent;
	}

	@Override
	protected void init() {
		int buttonWidth = Math.min(240, this.width - 40);
		int x = (this.width - buttonWidth) / 2;
		int y = Math.max(64, this.height / 2 - 45);

		this.addRenderableWidget(Button.builder(
				Component.translatable("mygo.config.appearance.open"),
				button -> this.minecraft.gui.setScreen(
						new ClientAppearanceConfigScreen(this)
				)
		).bounds(x, y, buttonWidth, 20).build());
		this.addRenderableWidget(Button.builder(
				Component.translatable("mygo.config.gameplay.open"),
				button -> this.minecraft.gui.setScreen(
						new GameplayConfigScreen(this)
				)
		).bounds(x, y + 24, buttonWidth, 20).build());
		this.addRenderableWidget(Button.builder(
				CommonComponents.GUI_DONE,
				button -> this.onClose()
		).bounds(x, y + 62, buttonWidth, 20).build());
		boolean localGameplay = this.minecraft.getConnection() == null
				|| this.minecraft.isLocalServer();
		if (localGameplay) {
			MultiLineTextWidget restartNote = new MultiLineTextWidget(
					Component.translatable("mygo.config.gameplay.restart_note")
							.withStyle(ChatFormatting.GOLD),
					this.font
			).setMaxWidth(Math.max(100, this.width - 40))
					.setMaxRows(2)
					.setCentered(true);
			restartNote.setPosition(
					(this.width - restartNote.getWidth()) / 2,
					this.height - 38
			);
			this.addRenderableOnly(restartNote);
		}
	}

	@Override
	public void extractRenderState(
			GuiGraphicsExtractor graphics,
			int mouseX,
			int mouseY,
			float partialTick
	) {
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		graphics.centeredText(this.font, this.title, this.width / 2, 20, 0xFFFFFFFF);
		graphics.centeredText(
				this.font,
				Component.translatable(
						"mygo.config.runtime",
						MyGoClient.runtime().snapshot().mode().name()
				),
				this.width / 2,
				38,
				0xFFAAAAAA
		);
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(parent);
	}
}
