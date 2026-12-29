package matchaclient.client.ui.core;

import java.util.List;

/**
 * Arranges an element's children within its content box.
 *
 * <p>Layouts are stateless strategies: {@link #measure} reports how much room the children
 * need so {@code auto}-sized ancestors can size themselves, and {@link #arrange} assigns each
 * child its final {@link Rect}.
 */
public interface Layout {
	/**
	 * Intrinsic size of {@code children} when laid out by this strategy.
	 *
	 * @param availableWidth  width the parent can offer, or a negative value if unconstrained
	 * @param availableHeight height the parent can offer, or a negative value if unconstrained
	 */
	float[] measure(List<Element> children, float availableWidth, float availableHeight);

	/** Positions each child inside {@code contentBox}, in absolute GUI coordinates. */
	void arrange(List<Element> children, Rect contentBox);
}
