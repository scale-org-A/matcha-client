package matchaclient.client.ui.widget;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import matchaclient.client.render.Draw;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.render.font.Fonts;
import matchaclient.client.render.font.MatchaFontRenderer;
import matchaclient.client.ui.Theme;
import matchaclient.client.ui.core.Element;
import lombok.Getter;
import lombok.Setter;
import org.lwjgl.input.Keyboard;

/**
 * A closed list of choices: shows the current one, and opens to reveal the rest.
 *
 * <p>Like {@link ColorPicker}, the open list is part of this element's own measured height
 * rather than an overlay. Bounds gate hit testing, so a fixed height would leave the options
 * drawn but unclickable.
 */
public class Dropdown extends Element {
	private static final float ROW_HEIGHT = 16f;
	private static final float OPTION_HEIGHT = 15f;
	private static final float GAP = 2f;
	private static final float PADDING_X = 6f;

	/** Size of the caret marking the control as openable. */
	private static final float CARET = 3f;

	private final List<String> options;

	@Getter private int selectedIndex;
	@Getter private boolean expanded;

	private final Consumer<Integer> changeListener;

	/** Notified when the list opens or closes, so the screen can re-run layout. */
	@Setter private Runnable expansionListener;

	/** While open, the option the keyboard is on, which may differ from the selection. */
	private int highlightedIndex;

	public Dropdown(List<String> options, int selectedIndex, Consumer<Integer> changeListener) {
		this.options = new ArrayList<>(options);
		this.selectedIndex = Math.max(0, Math.min(selectedIndex, this.options.size() - 1));
		this.highlightedIndex = this.selectedIndex;
		this.changeListener = changeListener;

		setFocusable(true);

		getStyle().cornerRadius(Theme.RADIUS_SMALL);
	}

	/**
	 * Keyboard control: Enter or Space opens and confirms, arrows move through the options,
	 * and Escape closes without changing the selection.
	 */
	@Override
	protected boolean handleKey(char typedChar, int keyCode) {
		if (!isEnabled() || this.options.isEmpty()) return false;

		switch (keyCode) {
			case Keyboard.KEY_RETURN:
			case Keyboard.KEY_SPACE:
				if (this.expanded) {
					select(this.highlightedIndex);
				} else {
					this.highlightedIndex = this.selectedIndex;
					setExpanded(true);
				}

				return true;

			case Keyboard.KEY_ESCAPE:
				if (!this.expanded) return false;

				setExpanded(false);

				return true;

			case Keyboard.KEY_UP:
				moveHighlight(-1);
				return true;

			case Keyboard.KEY_DOWN:
				moveHighlight(1);
				return true;

			case Keyboard.KEY_HOME:
				this.highlightedIndex = 0;
				return true;

			case Keyboard.KEY_END:
				this.highlightedIndex = this.options.size() - 1;
				return true;

			default:
				return false;
		}
	}

	/**
	 * Moves the keyboard highlight, or the selection itself when closed -- so the value can be
	 * changed with the arrows without opening the list at all.
	 */
	private void moveHighlight(int direction) {
		int size = this.options.size();

		if (!this.expanded) {
			select(((this.selectedIndex + direction) % size + size) % size);

			return;
		}

		this.highlightedIndex = ((this.highlightedIndex + direction) % size + size) % size;
	}

	private void setExpanded(boolean value) {
		if (this.expanded == value) return;

		this.expanded = value;

		if (this.expansionListener != null) {
			this.expansionListener.run();
		}
	}

	@Override
	protected void onFocusChanged(boolean gained) {
		// An open list left behind when focus moves away would float over the pane.
		if (!gained) {
			setExpanded(false);
		}
	}

	public String getSelected() {
		return this.options.isEmpty() ? "" : this.options.get(this.selectedIndex);
	}

	/** Closes the list without changing the selection. */
	public void collapse() {
		if (!this.expanded) return;

		this.expanded = false;

		if (this.expansionListener != null) {
			this.expansionListener.run();
		}
	}

	private float expandedHeight() {
		return ROW_HEIGHT + GAP + this.options.size() * OPTION_HEIGHT;
	}

	@Override
	protected float[] measureContent(float availableWidth, float availableHeight) {
		float width = availableWidth < 0f ? 82f : availableWidth;

		return new float[] {width, this.expanded ? expandedHeight() : ROW_HEIGHT};
	}

	private float optionTop(int index) {
		return getBounds().getY() + ROW_HEIGHT + GAP + index * OPTION_HEIGHT;
	}

	// --- Rendering --------------------------------------------------------------------

	@Override
	protected void renderContent(float mouseX, float mouseY, float partialTicks, float opacity) {
		MatchaFontRenderer font = Fonts.small;

		if (font == null) return;

		float x = getBounds().getX();
		float y = getBounds().getY();
		float width = getBounds().getWidth();

		float alpha = isEnabled() ? opacity : opacity * 0.45f;

		drawClosedRow(font, x, y, width, alpha, mouseY);

		if (!this.expanded) return;

		drawOptions(font, x, width, alpha, mouseX, mouseY);
	}

	private void drawClosedRow(MatchaFontRenderer font, float x, float y, float width, float alpha,
			float mouseY) {
		boolean rowHovered = isHovered() && mouseY < y + ROW_HEIGHT;

		Draw.roundedRect(x, y, width, ROW_HEIGHT, Theme.RADIUS_SMALL,
				MatchaColor.rgba(255, 255, 255, rowHovered ? 20 : 12).scaleAlpha(alpha));
		Draw.outlineRoundedRect(x, y, width, ROW_HEIGHT, Theme.RADIUS_SMALL, 1f,
				(rowHovered ? Theme.BORDER_STRONG : Theme.BORDER).scaleAlpha(alpha));

		float textY = y + (ROW_HEIGHT - font.getFontHeight()) / 2f;

		font.drawString(getSelected(), x + PADDING_X, textY, Theme.TEXT.scaleAlpha(alpha), false);

		drawCaret(x + width - PADDING_X - CARET * 2f, y + ROW_HEIGHT / 2f, alpha);
	}

	/** A small triangle, pointing down when closed and up when open. */
	private void drawCaret(float centerX, float centerY, float alpha) {
		MatchaColor color = Theme.TEXT_MUTED.scaleAlpha(alpha);
		float direction = this.expanded ? -1f : 1f;

		// Drawn as stacked rows so it needs no triangle primitive.
		for (int row = 0; row < CARET; row++) {
			float inset = row;
			float rowY = centerY + direction * (row - CARET / 2f);

			Draw.rect(centerX + inset, rowY, (CARET - inset) * 2f, 1f, color);
		}
	}

	private void drawOptions(MatchaFontRenderer font, float x, float width, float alpha,
			float mouseX, float mouseY) {
		float listTop = getBounds().getY() + ROW_HEIGHT + GAP;
		float listHeight = this.options.size() * OPTION_HEIGHT;

		Draw.roundedRect(x, listTop, width, listHeight, Theme.RADIUS_SMALL,
				MatchaColor.rgba(0, 0, 0, 140).scaleAlpha(alpha));
		Draw.outlineRoundedRect(x, listTop, width, listHeight, Theme.RADIUS_SMALL, 1f,
				Theme.BORDER.scaleAlpha(alpha));

		for (int index = 0; index < this.options.size(); index++) {
			float top = optionTop(index);
			boolean hovered = (isHovered() && within(mouseX, mouseY, top))
					|| (isFocused() && index == this.highlightedIndex);
			boolean selected = index == this.selectedIndex;

			if (hovered) {
				Draw.roundedRect(x + 1f, top, width - 2f, OPTION_HEIGHT, Theme.RADIUS_SMALL,
						MatchaColor.rgba(255, 255, 255, 22).scaleAlpha(alpha));
			}

			MatchaColor color = selected ? Theme.MATCHA_BRIGHT : Theme.TEXT_MUTED;
			float textY = top + (OPTION_HEIGHT - font.getFontHeight()) / 2f;

			font.drawString(this.options.get(index), x + PADDING_X, textY, color.scaleAlpha(alpha), false);
		}
	}

	private boolean within(float mouseX, float mouseY, float top) {
		return mouseX >= getBounds().getX() && mouseX <= getBounds().getX() + getBounds().getWidth()
				&& mouseY >= top && mouseY < top + OPTION_HEIGHT;
	}

	// --- Input ------------------------------------------------------------------------

	@Override
	protected boolean handleClick(float mouseX, float mouseY, int button) {
		if (button != 0 || !isEnabled()) return false;

		if (mouseY < getBounds().getY() + ROW_HEIGHT) {
			this.highlightedIndex = this.selectedIndex;

			// The measured height changes with the open state, so everything below has to be
			// laid out again -- setExpanded notifies the screen for us.
			setExpanded(!this.expanded);

			return true;
		}

		if (!this.expanded) return false;

		for (int index = 0; index < this.options.size(); index++) {
			if (!within(mouseX, mouseY, optionTop(index))) continue;

			select(index);

			return true;
		}

		// Inside the element but on no option: swallow the click rather than letting it fall
		// through to whatever is behind the open list.
		return true;
	}

	private void select(int index) {
		boolean changed = index != this.selectedIndex;

		this.selectedIndex = index;
		this.highlightedIndex = index;
		this.expanded = false;

		if (changed && this.changeListener != null) {
			this.changeListener.accept(index);
		}

		if (this.expansionListener != null) {
			this.expansionListener.run();
		}
	}
}
