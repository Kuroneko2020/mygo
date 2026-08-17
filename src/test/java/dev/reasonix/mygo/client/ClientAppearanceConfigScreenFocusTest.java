package dev.reasonix.mygo.client;

import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.components.events.AbstractContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientAppearanceConfigScreenFocusTest {
	@Test
	void findsFocusedLeafThroughNestedContainerChain() {
		TestLeaf input = new TestLeaf();
		TestContainer scrollContainer = new TestContainer(List.of(input));
		TestContainer screen = new TestContainer(List.of(scrollContainer));
		screen.setFocused(scrollContainer);
		scrollContainer.setFocused(input);

		assertSame(input, ClientAppearanceConfigScreen.focusedLeaf(screen));
	}

	@Test
	void restoresTheContainerChainToTheReplacementLeaf() {
		TestLeaf replacementInput = new TestLeaf();
		TestContainer replacementScroll = new TestContainer(List.of(replacementInput));
		TestContainer screen = new TestContainer(List.of(replacementScroll));

		ComponentPath path = ClientAppearanceConfigScreen.focusPathTo(
				screen,
				replacementInput
		);
		assertNotNull(path);
		path.applyFocus(true);

		assertSame(replacementScroll, screen.getFocused());
		assertSame(replacementInput, replacementScroll.getFocused());
		assertTrue(replacementInput.isFocused());
	}

	private static final class TestContainer extends AbstractContainerEventHandler {
		private final List<? extends GuiEventListener> children;

		private TestContainer(List<? extends GuiEventListener> children) {
			this.children = children;
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return children;
		}
	}

	private static final class TestLeaf implements GuiEventListener {
		private boolean focused;

		@Override
		public void setFocused(boolean focused) {
			this.focused = focused;
		}

		@Override
		public boolean isFocused() {
			return focused;
		}
	}
}
