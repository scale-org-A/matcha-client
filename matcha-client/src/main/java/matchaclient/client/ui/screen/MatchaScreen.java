package matchaclient.client.ui.screen;

import matchaclient.client.render.Scissor;
import matchaclient.client.ui.core.Element;
import matchaclient.client.ui.core.FocusManager;
import matchaclient.client.ui.core.Rect;
import lombok.Getter;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;

/**
 * Hosts a {@link Element} tree inside a vanilla {@code GuiScreen}.
 *
 * <p>Subclasses build their tree in {@link #buildContent()}. The screen re-lays-out whenever
 * the window size changes or an animation is running, and forwards mouse and keyboard events
 * into the tree.
 */
public abstract class MatchaScreen extends GuiScreen {
	@Getter protected Element root;

	/** Keyboard focus for this screen. One per screen, so focus resets when it reopens. */
	@Getter private final FocusManager focusManager = new FocusManager();

	/** Screen size the current layout was computed for. */
	private int laidOutWidth = -1;
	private int laidOutHeight = -1;

	/** Set when the tree changes structurally and must be measured again. */
	private boolean layoutDirty = true;

	@Override
	public void initGui() {
		super.initGui();

		this.root = buildContent();
		this.root.setFocusManager(this.focusManager);
		this.layoutDirty = true;
	}

	/** Builds the element tree. Called once when the screen opens. */
	protected abstract Element buildContent();

	/** Requests a fresh layout, for use after adding or removing elements. */
	public void invalidateLayout() {
		this.layoutDirty = true;
	}

	/** Discards and rebuilds the whole tree. */
	protected void rebuild() {
		this.focusManager.clear();

		this.root = buildContent();
		this.root.setFocusManager(this.focusManager);
		this.layoutDirty = true;
	}

	private void performLayout() {
		if (this.root == null) return;

		ScaledResolution resolution = new ScaledResolution(this.mc);

		this.root.layout(new Rect(0f, 0f, resolution.getScaledWidth(), resolution.getScaledHeight()));

		this.laidOutWidth = resolution.getScaledWidth();
		this.laidOutHeight = resolution.getScaledHeight();
		this.layoutDirty = false;
	}

	@Override
	public void drawScreen(int mouseX, int mouseY, float partialTicks) {
		if (this.root == null) return;

		ScaledResolution resolution = new ScaledResolution(this.mc);

		// Advance per-frame state first: a scroll box updates its offset here, and laying out
		// afterwards is what makes that offset visible this frame rather than the next one.
		this.root.tick();

		// Animations change measured sizes, so keep laying out until everything settles.
		if (this.layoutDirty
				|| resolution.getScaledWidth() != this.laidOutWidth
				|| resolution.getScaledHeight() != this.laidOutHeight
				|| this.root.isAnimating()) {
			performLayout();
		}

		renderBackdrop(mouseX, mouseY, partialTicks);

		this.root.render(mouseX, mouseY, partialTicks, 1f);

		super.drawScreen(mouseX, mouseY, partialTicks);
	}

	/** Painted beneath the tree; the default dims the world behind the menu. */
	protected void renderBackdrop(int mouseX, int mouseY, float partialTicks) {
		drawDefaultBackground();
	}

	@Override
	protected void mouseClicked(int mouseX, int mouseY, int button) {
		super.mouseClicked(mouseX, mouseY, button);

		if (this.root == null) return;

		Element previouslyFocused = this.focusManager.getFocused();

		boolean consumed = this.root.mouseClicked(mouseX, mouseY, button);

		// A click that no focusable control took means the user clicked away, so focus should
		// leave the old one -- otherwise a text field keeps its caret forever.
		if (!consumed || this.focusManager.getFocused() == previouslyFocused) {
			if (previouslyFocused != null && !previouslyFocused.getBounds().contains(mouseX, mouseY)) {
				this.focusManager.clear();
			}
		}
	}

	@Override
	protected void mouseReleased(int mouseX, int mouseY, int button) {
		super.mouseReleased(mouseX, mouseY, button);

		if (this.root != null) {
			this.root.mouseReleased(mouseX, mouseY, button);
		}
	}

	@Override
	protected void mouseClickMove(int mouseX, int mouseY, int button, long heldMillis) {
		super.mouseClickMove(mouseX, mouseY, button, heldMillis);

		if (this.root != null) {
			this.root.mouseDragged(mouseX, mouseY, button);
		}
	}

	@Override
	public void handleMouseInput() {
		super.handleMouseInput();

		int wheel = Mouse.getEventDWheel();

		if (wheel == 0 || this.root == null) return;

		ScaledResolution resolution = new ScaledResolution(this.mc);
		int mouseX = Mouse.getEventX() * resolution.getScaledWidth() / this.mc.displayWidth;
		int mouseY = resolution.getScaledHeight()
				- Mouse.getEventY() * resolution.getScaledHeight() / this.mc.displayHeight - 1;

		// Normalize the wheel to notches; LWJGL reports multiples of 120.
		this.root.mouseScrolled(mouseX, mouseY, wheel > 0 ? 1 : -1);
	}

	@Override
	protected void keyTyped(char typedChar, int keyCode) {
		if (this.root != null) {
			// Tab is handled here rather than in the tree: a focused text field would otherwise
			// consume it as input and focus could never leave.
			if (keyCode == Keyboard.KEY_TAB) {
				if (GuiScreen.isShiftKeyDown()) {
					this.focusManager.previous(this.root);
				} else {
					this.focusManager.next(this.root);
				}

				invalidateLayout();

				return;
			}

			// The focused widget sees the key first, so a text field can revert its value on
			// Escape or commit on Enter before focus is taken away from it.
			if (this.root.keyTyped(typedChar, keyCode)) return;

			// Escape and Enter with something focused release it rather than closing the screen;
			// the widget has already had its chance to act on them above.
			if ((keyCode == Keyboard.KEY_ESCAPE || keyCode == Keyboard.KEY_RETURN)
					&& this.focusManager.getFocused() != null) {
				this.focusManager.clear();

				return;
			}
		}

		super.keyTyped(typedChar, keyCode);
	}

	@Override
	public void onGuiClosed() {
		super.onGuiClosed();

		// A render that threw partway through could otherwise leave the game clipped.
		Scissor.reset();
	}

	@Override
	public boolean doesGuiPauseGame() {
		return false;
	}
}
