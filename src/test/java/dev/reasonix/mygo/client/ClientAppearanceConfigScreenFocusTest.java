package dev.reasonix.mygo.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.components.events.AbstractContainerEventHandler;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientAppearanceConfigScreenFocusTest {
	@Test
	void styleClickDefersOneRebuildUntilParentFocusSettles() {
		assertLayoutClickDefersOneRebuild(
				ClientAppearanceConfigScreen.LayoutChangeKind.STYLE
		);
	}

	@Test
	void booleanToggleClickDefersOneRebuildUntilParentFocusSettles() {
		assertLayoutClickDefersOneRebuild(
				ClientAppearanceConfigScreen.LayoutChangeKind.BOOLEAN_TOGGLE
		);
	}

	@Test
	void deferredRebuildIsDiscardedWhenTheScreenIsNoLongerCurrent() {
		ClientAppearanceConfigScreen.DeferredRebuildGate gate =
				new ClientAppearanceConfigScreen.DeferredRebuildGate();
		AtomicInteger rebuilds = new AtomicInteger();
		gate.request(ClientAppearanceConfigScreen.LayoutChangeKind.STYLE);

		gate.drain(false, rebuilds::incrementAndGet);
		gate.drain(true, rebuilds::incrementAndGet);

		assertEquals(0, rebuilds.get());
	}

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

	private static void assertLayoutClickDefersOneRebuild(
			ClientAppearanceConfigScreen.LayoutChangeKind kind
	) {
		TestLeaf oldInput = new TestLeaf(90, 20);
		TestScrollContainer oldScroll = new TestScrollContainer(60, 220, oldInput);
		oldScroll.setScrollAmount(80.0);
		ClientAppearanceConfigScreen.DeferredRebuildGate gate =
				new ClientAppearanceConfigScreen.DeferredRebuildGate();
		AtomicInteger updates = new AtomicInteger();
		AtomicInteger rebuilds = new AtomicInteger();
		AtomicBoolean rebuiltInsideOnPress = new AtomicBoolean();
		AtomicBoolean oldFocusObservedInsideOnPress = new AtomicBoolean();
		TestContainer[] screenReference = new TestContainer[1];
		TestClickable layoutControl = new TestClickable(
				200,
				10,
				ClientAppearanceConfigScreen.deferredLayoutChange(
						ignored -> {
							updates.incrementAndGet();
							oldFocusObservedInsideOnPress.set(
									screenReference[0].getFocused() == oldScroll
							);
						},
						gate,
						kind
				),
				rebuilds,
				rebuiltInsideOnPress
		);
		TestContainer screen = new TestContainer(List.of(oldScroll, layoutControl));
		screenReference[0] = screen;
		screen.setFocused(oldScroll);
		oldScroll.setFocused(oldInput);

		assertTrue(screen.mouseClicked(leftClick(205, 15), false));

		assertEquals(1, updates.get());
		assertEquals(0, rebuilds.get());
		assertFalse(rebuiltInsideOnPress.get());
		assertTrue(oldFocusObservedInsideOnPress.get());
		assertSame(layoutControl, screen.getFocused());

		TestLeaf replacementInput = new TestLeaf(200, 20);
		TestScrollContainer replacementScroll = new TestScrollContainer(
				60,
				260,
				replacementInput
		);
		gate.request(kind);
		gate.drain(true, () -> {
			rebuilds.incrementAndGet();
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
		});

		assertEquals(1, rebuilds.get());
		assertEquals(0.0, replacementScroll.scrollAmount());
		assertFalse(replacementInput.isFocused());
		assertNull(screen.getFocused());
		gate.drain(true, rebuilds::incrementAndGet);
		assertEquals(1, rebuilds.get());
	}

	private static MouseButtonEvent leftClick(double x, double y) {
		return new MouseButtonEvent(x, y, new MouseButtonInfo(0, 0));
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

	private static final class TestClickable implements GuiEventListener {
		private final ScreenRectangle rectangle;
		private final Consumer<Boolean> onPress;
		private final AtomicInteger rebuilds;
		private final AtomicBoolean rebuiltInsideOnPress;
		private boolean focused;

		private TestClickable(
				int x,
				int y,
				Consumer<Boolean> onPress,
				AtomicInteger rebuilds,
				AtomicBoolean rebuiltInsideOnPress
		) {
			this.rectangle = new ScreenRectangle(x, y, 40, 20);
			this.onPress = onPress;
			this.rebuilds = rebuilds;
			this.rebuiltInsideOnPress = rebuiltInsideOnPress;
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			onPress.accept(true);
			rebuiltInsideOnPress.set(rebuilds.get() != 0);
			return true;
		}

		@Override
		public boolean isMouseOver(double mouseX, double mouseY) {
			return rectangle.containsPoint((int) mouseX, (int) mouseY);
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
			return rectangle;
		}
	}
}
