package matchaclient.client.ui.widget;

import matchaclient.client.ui.core.Element;
import matchaclient.client.ui.core.Layout;
import matchaclient.client.ui.layout.FlexLayout;
import matchaclient.client.ui.layout.GridLayout;

/**
 * A plain container. Adds nothing over {@link Element} beyond convenient constructors for
 * the common layouts.
 */
public class Panel extends Element {
	public Panel() {
	}

	public Panel(Layout layout) {
		setLayout(layout);
	}

	public static Panel row() {
		return new Panel(FlexLayout.row());
	}

	public static Panel row(float gap) {
		return new Panel(FlexLayout.row().gap(gap));
	}

	public static Panel column() {
		return new Panel(FlexLayout.column());
	}

	public static Panel column(float gap) {
		return new Panel(FlexLayout.column().gap(gap));
	}

	public static Panel grid(int columns, float gap) {
		return new Panel(GridLayout.columns(columns).gap(gap));
	}

	/** A container with no layout, used purely to host absolutely positioned children. */
	public static Panel absolute() {
		return new Panel();
	}
}
