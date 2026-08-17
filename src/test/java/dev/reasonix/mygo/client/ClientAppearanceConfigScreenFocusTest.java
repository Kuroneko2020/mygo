package dev.reasonix.mygo.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.components.events.AbstractContainerEventHandler;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientAppearanceConfigScreenFocusTest {
	@Test
	void rebuildLifecycleRestoresMouseFocusedLeafScrollAndForcesItVisible() {
		TestLeaf oldInput = new TestLeaf(90, 20);
		TestScrollContainer oldScroll = new TestScrollContainer(60, 220, oldInput);
		oldScroll.setScrollAmount(80.0);
		TestContainer screen = new TestContainer(List.of(oldScroll));
		screen.setFocused(oldScroll);
		oldScroll.setFocused(oldInput);

		TestLeaf replacementInput = new TestLeaf(200, 20);
		TestScrollContainer replacementScroll = new TestScrollContainer(
				60,
				260,
				replacementInput
		);
		AtomicBoolean selectionRestored = new AtomicBoolean();
		assertEquals(0.0, replacementScroll.scrollAmount());
		assertTrue(
				replacementInput.getRectangle().bottom()
						> replacementScroll.getRectangle().bottom()
		);

		ClientAppearanceConfigScreen.rebuildWithFocusLifecycle(
				screen,
				focused -> focused == oldInput ? "body" : null,
				() -> {
					screen.setFocused(null);
					screen.setChildren(List.of(replacementScroll));
				},
				field -> replacementInput,
				path -> path.applyFocus(true),
				(field, focused) -> selectionRestored.set(true)
		);

		assertEquals(160.0, replacementScroll.scrollAmount());
		assertSame(replacementScroll, screen.getFocused());
		assertSame(replacementInput, replacementScroll.getFocused());
		assertTrue(selectionRestored.get());
		assertTrue(
				replacementInput.getRectangle().top()
						>= replacementScroll.getRectangle().top()
		);
		assertTrue(
				replacementInput.getRectangle().bottom()
						<= replacementScroll.getRectangle().bottom()
		);
	}

	@Test
	void rebuildLifecycleClampsOldScrollToTheReplacementMaximum() {
		TestLeaf oldInput = new TestLeaf(150, 20);
		TestScrollContainer oldScroll = new TestScrollContainer(60, 200, oldInput);
		oldScroll.setScrollAmount(140.0);
		TestContainer screen = new TestContainer(List.of(oldScroll));
		screen.setFocused(oldScroll);
		oldScroll.setFocused(oldInput);

		TestLeaf replacementInput = new TestLeaf(100, 20);
		TestScrollContainer replacementScroll = new TestScrollContainer(
				60,
				150,
				replacementInput
		);

		ClientAppearanceConfigScreen.rebuildWithFocusLifecycle(
				screen,
				focused -> focused == oldInput ? "body" : null,
				() -> {
					screen.setFocused(null);
					screen.setChildren(List.of(replacementScroll));
				},
				field -> replacementInput,
				path -> path.applyFocus(true),
				(field, focused) -> {
				}
		);

		assertEquals(90.0, replacementScroll.scrollAmount());
		assertEquals(replacementScroll.maxScrollAmount(), replacementScroll.scrollAmount());
	}

	private static final class TestContainer extends AbstractContainerEventHandler {
		private List<? extends GuiEventListener> children;

		private TestContainer(List<? extends GuiEventListener> children) {
			this.children = children;
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return children;
		}

		private void setChildren(List<? extends GuiEventListener> children) {
			this.children = children;
		}
	}

	private static final class TestScrollContainer extends AbstractScrollArea
			implements ContainerEventHandler {
		private final List<? extends GuiEventListener> children;
		private final int contentHeight;
		private GuiEventListener focused;
		private boolean dragging;

		private TestScrollContainer(int height, int contentHeight, TestLeaf child) {
			super(
					0,
					0,
					100,
					height,
					Component.empty(),
					AbstractScrollArea.defaultSettings(10)
			);
			this.children = List.of(child);
			this.contentHeight = contentHeight;
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return children;
		}

		@Override
		public GuiEventListener getFocused() {
			return focused;
		}

		@Override
		public void setFocused(GuiEventListener focused) {
			if (this.focused != null) {
				this.focused.setFocused(false);
			}
			if (focused != null) {
				focused.setFocused(true);
			}
			this.focused = focused;
		}

		@Override
		public boolean isDragging() {
			return dragging;
		}

		@Override
		public void setDragging(boolean dragging) {
			this.dragging = dragging;
		}

		@Override
		public void setScrollAmount(double amount) {
			int previous = (int) scrollAmount();
			super.setScrollAmount(amount);
			int delta = (int) scrollAmount() - previous;
			for (GuiEventListener child : children) {
				((TestLeaf) child).moveVertically(-delta);
			}
		}

		@Override
		protected int contentHeight() {
			return contentHeight;
		}

		@Override
		protected void extractWidgetRenderState(
				GuiGraphicsExtractor graphics,
				int mouseX,
				int mouseY,
				float partialTick
		) {
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
		}
	}

	private static final class TestLeaf implements GuiEventListener {
		private int y;
		private final int height;
		private boolean focused;

		private TestLeaf(int y, int height) {
			this.y = y;
			this.height = height;
		}

		private void moveVertically(int delta) {
			y += delta;
		}

		@Override
		public void setFocused(boolean focused) {
			this.focused = focused;
		}

		@Override
		public boolean isFocused() {
			return focused;
		}

		@Override
		public ScreenRectangle getRectangle() {
			return new ScreenRectangle(0, y, 80, height);
		}
	}
}
