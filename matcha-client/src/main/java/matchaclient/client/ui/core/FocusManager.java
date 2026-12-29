package matchaclient.client.ui.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Tracks which element has keyboard focus within one screen.
 *
 * <p>Focus lives here rather than on the widgets so there can only ever be one focused element:
 * widgets that owned a private flag could each believe they were focused at once, which is what
 * produced several blinking carets in the old text field.
 */
public final class FocusManager {
	private Element focused;

	public Element getFocused() {
		return this.focused;
	}

	public boolean isFocused(Element element) {
		return this.focused == element;
	}

	/** Moves focus, notifying the element losing it and the one gaining it. */
	public void focus(Element element) {
		if (this.focused == element) return;

		Element previous = this.focused;

		this.focused = element;

		if (previous != null) {
			previous.onFocusChanged(false);
		}

		if (element != null) {
			element.onFocusChanged(true);
		}
	}

	public void clear() {
		focus(null);
	}

	/**
	 * Drops focus if it is on {@code element} or anything inside it.
	 *
	 * <p>Called before a subtree is discarded, so focus cannot be left pointing at a widget that
	 * is no longer in the tree.
	 */
	public void clearIfWithin(Element element) {
		if (element == null || this.focused == null) return;

		for (Element cursor = this.focused; cursor != null; cursor = cursor.getParent()) {
			if (cursor == element) {
				clear();
				return;
			}
		}
	}

	/** Moves to the next focusable element, wrapping at the end. */
	public void next(Element root) {
		step(root, 1);
	}

	/** Moves to the previous focusable element, wrapping at the start. */
	public void previous(Element root) {
		step(root, -1);
	}

	private void step(Element root, int direction) {
		List<Element> candidates = new ArrayList<>();

		collectFocusable(root, candidates);

		if (candidates.isEmpty()) {
			clear();
			return;
		}

		int index = candidates.indexOf(this.focused);

		// Nothing focused yet: enter at whichever end the direction implies.
		if (index < 0) {
			focus(candidates.get(direction > 0 ? 0 : candidates.size() - 1));
			return;
		}

		int size = candidates.size();

		focus(candidates.get(((index + direction) % size + size) % size));
	}

	/**
	 * Gathers focusable elements in tree order, which matches reading order because layout
	 * arranges children in the order they were added.
	 */
	private void collectFocusable(Element element, List<Element> into) {
		if (element == null || !element.getStyle().isVisible() || !element.isEnabled()) return;

		if (element.isFocusable()) {
			into.add(element);
		}

		for (Element child : element.getChildren()) {
			collectFocusable(child, into);
		}
	}
}
