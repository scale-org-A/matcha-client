package matchaclient.client.ui.widget;

import java.util.function.Consumer;

import matchaclient.client.render.font.Fonts;
import matchaclient.client.render.font.MatchaFontRenderer;
import matchaclient.client.render.Draw;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.ui.Theme;
import matchaclient.client.ui.core.Element;
import lombok.Getter;
import lombok.Setter;
import org.lwjgl.input.Keyboard;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.ChatAllowedCharacters;

/** A single-line editable text box with a blinking caret. */
public class TextField extends Element {
	private static final long BLINK_MILLIS = 530L;

	/** Tall enough to be a comfortable click target rather than a hairline. */
	private static final float FIELD_HEIGHT = 16f;

	@Getter private String text;
	@Getter @Setter private String placeholder = "";
	@Getter @Setter private int maxLength = 128;

	/** The value when editing began, so Escape can put it back. */
	private String valueBeforeEdit;

	private int caret;

	/** Horizontal scroll, so a long value stays visible while typing at the end. */
	private float scrollOffset;

	private long focusedAtMillis;

	private final Consumer<String> changeListener;

	public TextField(String initial, Consumer<String> changeListener) {
		this.text = initial == null ? "" : initial;
		this.caret = this.text.length();
		this.valueBeforeEdit = this.text;
		this.changeListener = changeListener;

		setFocusable(true);

		getStyle()
				.height(FIELD_HEIGHT)
				.padding(0f, Theme.GAP)
				.cornerRadius(Theme.RADIUS_SMALL)
				.background(MatchaColor.rgba(0, 0, 0, 90))
				.hoverBackground(MatchaColor.rgba(0, 0, 0, 120))
				.border(1f, Theme.BORDER);

		getStyle().getBorderColor().setTransition(Theme.HOVER);
		getStyle().getBackgroundColor().setTransition(Theme.HOVER);
	}

	public void setText(String value) {
		String clamped = value == null ? "" : value;

		if (clamped.length() > this.maxLength) {
			clamped = clamped.substring(0, this.maxLength);
		}

		if (clamped.equals(this.text)) return;

		this.text = clamped;
		this.caret = clampCaret(this.caret);

		if (this.changeListener != null) {
			this.changeListener.accept(clamped);
		}
	}

	/**
	 * Keeps the caret within the text.
	 *
	 * <p>Backspacing the last character clamped the caret to 0 inside {@link #setText}, then
	 * decremented it again to -1, which blew up the next {@code substring} while rendering.
	 * Every caret write goes through here so the index can never leave the string.
	 */
	private int clampCaret(int index) {
		if (index < 0) return 0;

		return Math.min(index, this.text.length());
	}

	/**
	 * Focus now lives in the screen's {@code FocusManager}, so exactly one field can be focused
	 * at a time and clicking away releases it. This hook only updates appearance.
	 */
	@Override
	protected void onFocusChanged(boolean gained) {
		this.focusedAtMillis = System.currentTimeMillis();

		getStyle().getBorderColor().set(gained ? Theme.MATCHA : Theme.BORDER);

		if (gained) {
			this.valueBeforeEdit = this.text;
		}
	}

	/** Restores the value from when editing began, for Escape. */
	private void revert() {
		if (!this.valueBeforeEdit.equals(this.text)) {
			setText(this.valueBeforeEdit);
		}

		this.caret = clampCaret(this.caret);
	}

	private MatchaFontRenderer font() {
		return Fonts.regular;
	}

	@Override
	protected float[] measureContent(float availableWidth, float availableHeight) {
		return new float[] {Math.max(70f, availableWidth < 0f ? 70f : availableWidth), FIELD_HEIGHT};
	}

	@Override
	protected void renderContent(float mouseX, float mouseY, float partialTicks, float opacity) {
		MatchaFontRenderer font = font();

		if (font == null) return;

		// Hover brightens the border, but focus outranks it: a focused field stays accent-
		// coloured even as the pointer leaves, so the two states never fight each other.
		if (!isFocused()) {
			getStyle().getBorderColor().set(isHovered() ? Theme.BORDER_STRONG : Theme.BORDER);
		}

		float left = getBounds().getX() + getStyle().currentPadding().getLeft();
		float innerWidth = getBounds().getWidth() - getStyle().currentPadding().getHorizontal();
		float baseline = getBounds().getCenterY() - font.getFontHeight() / 2f;

		updateScroll(font, innerWidth);

		boolean focused = isFocused();
		boolean showPlaceholder = this.text.isEmpty() && !focused;
		String visible = showPlaceholder ? this.placeholder : this.text;

		MatchaColor color = showPlaceholder ? Theme.TEXT_FAINT : Theme.TEXT;

		// Clip by scissoring to the inner box so long text does not spill past the border.
		matchaclient.client.render.Scissor.push(left, getBounds().getY(), innerWidth, getBounds().getHeight());

		font.drawString(visible, left - this.scrollOffset, baseline, color.scaleAlpha(opacity));

		if (focused && caretVisible()) {
			float caretX = left - this.scrollOffset + font.getStringWidth(this.text.substring(0, this.caret));

			Draw.rect(caretX, baseline, 1f, font.getFontHeight(), Theme.MATCHA.scaleAlpha(opacity));
		}

		matchaclient.client.render.Scissor.pop();
	}

	/** Keeps the caret inside the visible region. */
	private void updateScroll(MatchaFontRenderer font, float innerWidth) {
		// Defensive: rendering must never be the thing that throws, whatever state the caret
		// has got into.
		this.caret = clampCaret(this.caret);

		float caretX = font.getStringWidth(this.text.substring(0, this.caret));

		if (caretX - this.scrollOffset > innerWidth) {
			this.scrollOffset = caretX - innerWidth;
		} else if (caretX - this.scrollOffset < 0f) {
			this.scrollOffset = caretX;
		}

		float total = font.getStringWidth(this.text);

		// Do not scroll past the end when characters are removed.
		if (total - this.scrollOffset < innerWidth) {
			this.scrollOffset = Math.max(0f, total - innerWidth);
		}
	}

	private boolean caretVisible() {
		return ((System.currentTimeMillis() - this.focusedAtMillis) / BLINK_MILLIS) % 2 == 0;
	}

	@Override
	protected boolean handleClick(float mouseX, float mouseY, int button) {
		if (!isEnabled()) return false;

		// Element focuses the widget once this returns true; no local flag to set.
		MatchaFontRenderer font = font();

		if (font != null) {
			// Place the caret at the character nearest the click.
			float localX = mouseX - getBounds().getX() - getStyle().currentPadding().getLeft()
					+ this.scrollOffset;

			this.caret = this.text.length();

			for (int i = 0; i <= this.text.length(); i++) {
				if (font.getStringWidth(this.text.substring(0, i)) >= localX) {
					this.caret = i;
					break;
				}
			}
		}

		this.focusedAtMillis = System.currentTimeMillis();

		return true;
	}

	/**
	 * Called only when this field holds focus, so it can never intercept keys meant for another
	 * widget the way the old tree-walking version could.
	 */
	@Override
	protected boolean handleKey(char typedChar, int keyCode) {
		this.focusedAtMillis = System.currentTimeMillis();

		// Escape abandons the edit; Enter keeps it. Both release focus, which the screen turns
		// into "close the menu" only on a second press.
		if (keyCode == Keyboard.KEY_ESCAPE) {
			revert();

			return false;
		}

		if (keyCode == Keyboard.KEY_RETURN) {
			this.valueBeforeEdit = this.text;

			return false;
		}

		if (GuiScreen.isKeyComboCtrlV(keyCode)) {
			insert(GuiScreen.getClipboardString());
			return true;
		}

		if (GuiScreen.isKeyComboCtrlC(keyCode)) {
			GuiScreen.setClipboardString(this.text);
			return true;
		}

		if (GuiScreen.isKeyComboCtrlA(keyCode)) {
			this.caret = this.text.length();
			return true;
		}

		switch (keyCode) {
			case Keyboard.KEY_BACK:
				if (this.caret > 0) {
					int target = this.caret - 1;
					setText(this.text.substring(0, target) + this.text.substring(this.caret));
					this.caret = clampCaret(target);
				}

				return true;

			case Keyboard.KEY_DELETE:
				if (this.caret < this.text.length()) {
					setText(this.text.substring(0, this.caret) + this.text.substring(this.caret + 1));
				}

				return true;

			case Keyboard.KEY_LEFT:
				this.caret = clampCaret(this.caret - 1);
				return true;

			case Keyboard.KEY_RIGHT:
				this.caret = clampCaret(this.caret + 1);
				return true;

			case Keyboard.KEY_HOME:
				this.caret = 0;
				return true;

			case Keyboard.KEY_END:
				this.caret = this.text.length();
				return true;

			default:
				if (ChatAllowedCharacters.isAllowedCharacter(typedChar)) {
					insert(String.valueOf(typedChar));
					return true;
				}

				return false;
		}
	}

	private void insert(String value) {
		if (value == null || value.isEmpty()) return;

		String filtered = ChatAllowedCharacters.filterAllowedCharacters(value);
		int room = this.maxLength - this.text.length();

		if (room <= 0) return;

		if (filtered.length() > room) {
			filtered = filtered.substring(0, room);
		}

		int target = this.caret + filtered.length();
		setText(this.text.substring(0, this.caret) + filtered + this.text.substring(this.caret));
		this.caret = clampCaret(target);
	}
}
