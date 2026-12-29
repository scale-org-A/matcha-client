package matchaclient.client.ui.screen;

import java.util.List;

import matchaclient.client.MatchaClient;
import matchaclient.client.mod.hud.HudMod;
import matchaclient.client.mod.hud.HudPosition;
import matchaclient.client.render.Draw;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.render.Scissor;
import matchaclient.client.render.font.Fonts;
import matchaclient.client.ui.Theme;
import matchaclient.client.ui.anim.Easing;
import matchaclient.client.ui.anim.Transition;
import matchaclient.client.ui.core.Element;
import matchaclient.client.ui.widget.Panel;
import org.lwjgl.input.Keyboard;

import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;

/**
 * Direct-manipulation editor for HUD elements.
 *
 * <p>Every enabled HUD mod is drawn with sample content and framed by a selection box. The
 * body of the box moves the element; the corner handles resize it, anchoring the opposite
 * corner so the element grows away from where it is dragged. A gear in the middle opens that
 * mod's settings.
 */
public final class HudEditorScreen extends MatchaScreen {
	/** Distance in GUI units within which a snap target attracts the dragged element. */
	private static final float SNAP_DISTANCE = 4f;

	/** Side length of the square corner grips. */
	private static final float HANDLE = 5f;

	/** Radius of the central settings button. */
	private static final float GEAR_RADIUS = 7f;

	/** Size of the mark in the intro animation. */
	private static final float INTRO_MARK_SIZE = 22f;

	/** Horizontal gap between the mark and the wordmark beside it. */
	private static final float INTRO_LOCKUP_GAP = 5f;

	/** Length of the intro, which every part of it shares. */
	private static final float INTRO_DURATION = 1f;

	/** Gap between the wordmark and the settings button below it. */
	private static final float BUTTON_GAP = 12f;

	private static final float BUTTON_WIDTH = 92f;
	private static final float BUTTON_HEIGHT = 18f;

	private static final String BUTTON_LABEL = "Mod Settings";

	private enum Mode {
		NONE,
		MOVE,
		RESIZE
	}

	private HudMod active;
	private Mode mode = Mode.NONE;

	/** Which corner is being dragged, as unit offsets from the top-left. */
	private int grabCornerX;
	private int grabCornerY;

	/** Cursor offset within the element when moving, so it does not jump on grab. */
	private float grabOffsetX;
	private float grabOffsetY;

	/** Element geometry captured when a resize began. */
	private float resizeAnchorX;
	private float resizeAnchorY;
	private float resizeStartScale;
	private float resizeStartDistance;

	/** Guides to draw this frame; NaN when inactive. */
	private float guideX = Float.NaN;
	private float guideY = Float.NaN;

	/**
	 * Which of the dragged element's lines snapped this frame, per axis, or null if none did.
	 * Becomes the element's anchor, so it keeps growing away from whatever it snapped to.
	 */
	private HudPosition.Anchor snappedAnchorX;
	private HudPosition.Anchor snappedAnchorY;

	/** When the screen opened, driving the intro animation. */
	private long openedAt;

	/** Bounds of the settings button, recomputed each frame from the intro layout. */
	private float buttonX;
	private float buttonY;

	@Override
	public void initGui() {
		super.initGui();

		this.openedAt = System.currentTimeMillis();
	}

	@Override
	protected Element buildContent() {
		// The editor paints the HUD and its own chrome directly.
		return new Panel();
	}

	private List<HudMod> hudMods() {
		return MatchaClient.getInstance().getModManager().getHudMods();
	}

	// --- Rendering --------------------------------------------------------------------

	@Override
	public void drawScreen(int mouseX, int mouseY, float partialTicks) {
		super.drawScreen(mouseX, mouseY, partialTicks);

		this.guideX = Float.NaN;
		this.guideY = Float.NaN;

		// Measured against the sample content the editor draws, before anything reads a position
		// or an extent this frame. The editor previews content the mod would not otherwise show,
		// so its live measurement is the wrong size to drag and snap against.
		for (HudMod mod : hudMods()) {
			if (!mod.isEnabled()) continue;

			mod.measureEditorPreviewNow();
		}

		if (this.mode == Mode.MOVE) {
			applyMove(mouseX, mouseY);
		} else if (this.mode == Mode.RESIZE) {
			applyResize(mouseX, mouseY);
		}

		for (HudMod mod : hudMods()) {
			if (!mod.isEnabled()) continue;

			renderElement(mod);
		}

		// Chrome is drawn in a second pass so one element's frame cannot sit under another's
		// content.
		for (HudMod mod : hudMods()) {
			if (!mod.isEnabled()) continue;

			renderChrome(mod, mouseX, mouseY);
		}

		renderGuides();
		renderIntro(mouseX, mouseY);
	}

	// --- Intro and settings button ------------------------------------------------------

	/**
	 * The branding intro and the settings button beneath it, centred on screen.
	 *
	 * <p>The mark and the wordmark sit side by side as one horizontal lockup. Everything animates
	 * on a single shared progress over roughly a second: the button rises, the mark drops in and
	 * slides left, and the wordmark emerges from behind the mark and travels right into the gap
	 * the mark leaves behind -- all at once, so the whole screen arrives as one motion rather
	 * than a sequence of arrivals.
	 *
	 * <p>The wordmark is clipped to the space right of the mark's trailing edge, so it is
	 * genuinely revealed from behind the mark rather than merely fading in over it. The mark
	 * moves left while the text moves right off the same progress value, which reads as the text
	 * being drawn out of the mark rather than the two independently sliding.
	 */
	private void renderIntro(int mouseX, int mouseY) {
		if (!Fonts.isLoaded()) return;

		ScaledResolution resolution = new ScaledResolution(this.mc);

		float elapsed = (System.currentTimeMillis() - this.openedAt) / 1000f;
		float centerX = resolution.getScaledWidth() / 2f;

		String name = MatchaClient.NAME.toUpperCase();
		float wordmarkWidth = Fonts.display.getStringWidth(name);
		float wordmarkHeight = Fonts.display.getFontHeight();

		// The finished lockup: mark, gap, wordmark, centred as a whole. Half of it is how far
		// the mark has to travel left from the centre it starts out on.
		float lockupWidth = INTRO_MARK_SIZE + INTRO_LOCKUP_GAP + wordmarkWidth;
		float markRestX = centerX - lockupWidth / 2f;
		float markTravel = (centerX - INTRO_MARK_SIZE / 2f) - markRestX;

		float groupHeight = INTRO_MARK_SIZE + BUTTON_GAP + BUTTON_HEIGHT;
		float groupTop = (resolution.getScaledHeight() - groupHeight) / 2f;

		float buttonTop = groupTop + INTRO_MARK_SIZE + BUTTON_GAP;

		// The button's hit box is fixed from the first frame -- clicking during the intro should
		// work even while the button is still sliding into place.
		this.buttonX = centerX - BUTTON_WIDTH / 2f;
		this.buttonY = buttonTop;

		// One curve drives every part, so they start and finish together.
		float progress = Easing.STANDARD.ease(Math.min(elapsed * 2, 1f));

		renderSettingsButton(this.buttonX, buttonTop,1f, mouseX, mouseY);

		float markX = centerX - INTRO_MARK_SIZE / 2f - markTravel * progress;

		MatchaMark.draw(markX, groupTop, INTRO_MARK_SIZE, elapsed, 1f);
		renderWordmark(name, markX + INTRO_MARK_SIZE, wordmarkWidth, groupTop + (INTRO_MARK_SIZE - wordmarkHeight) / 2f, progress);
	}

	/**
	 * The wordmark emerging rightward from the mark's trailing edge.
	 *
	 * @param revealX  the mark's right edge, which the text is clipped to and slides out of
	 * @param progress how far through the reveal, in {@code [0, 1]}
	 */
	private void renderWordmark(String name, float revealX, float width, float y,
								float progress) {
		float restX = revealX + INTRO_LOCKUP_GAP;

		// Starts tucked behind the mark and travels right to its resting place. The clip is what
		// hides the part still overlapping the mark, so the text appears to come out from under
		// it.
		float x = restX - (INTRO_LOCKUP_GAP + width) * (1f - progress);

		// Clipped from the mark's edge rather than from `restX`: the gap between them has to be
		// clear too, or the text would pop into view already detached from the mark. Generous
		// vertically -- only the horizontal edge does any real work here, and the drop shadow and
		// any glyph overshoot must not be clipped off.
		float height = Fonts.display.getFontHeight();

		Scissor.push(revealX, y - height, INTRO_LOCKUP_GAP + width + 2f, height * 3f);

		Fonts.display.drawString(name, x + 1.5f, y + 1.5f,
				MatchaColor.BLACK.scaleAlpha(0.55f * progress));
		Fonts.display.drawString(name, x, y, Theme.TEXT.scaleAlpha(progress));

		Scissor.pop();
	}

	/** The centre button that opens the mod settings menu. */
	private void renderSettingsButton(float x, float y, float opacity, int mouseX, int mouseY) {
		boolean hovered = mouseX >= x && mouseX < x + BUTTON_WIDTH
				&& mouseY >= y && mouseY < y + BUTTON_HEIGHT;

		Draw.roundedRect(x, y, BUTTON_WIDTH, BUTTON_HEIGHT, Theme.RADIUS,
				(hovered ? Theme.SURFACE_HOVER : Theme.SURFACE).scaleAlpha(opacity));
		Draw.outlineRoundedRect(x, y, BUTTON_WIDTH, BUTTON_HEIGHT, Theme.RADIUS, 1f,
				(hovered ? Theme.MATCHA_BRIGHT : Theme.BORDER_STRONG).scaleAlpha(opacity));

		Fonts.medium.drawCenteredBoth(BUTTON_LABEL, x + BUTTON_WIDTH / 2f,
				y + BUTTON_HEIGHT / 2f,
				(hovered ? Theme.MATCHA_BRIGHT : Theme.TEXT).scaleAlpha(opacity));
	}

	private boolean buttonContains(float x, float y) {
		return x >= this.buttonX && x < this.buttonX + BUTTON_WIDTH
				&& y >= this.buttonY && y < this.buttonY + BUTTON_HEIGHT;
	}

	private void renderElement(HudMod mod) {
		GlStateManager.pushMatrix();
		GlStateManager.translate(mod.getPosition().getX(), mod.getPosition().getY(), 0f);
		GlStateManager.scale(mod.getPosition().getScale(), mod.getPosition().getScale(), 1f);

		renderPreview(mod);

		GlStateManager.popMatrix();
	}

	/**
	 * Renders sample content where a mod provides it, so elements with nothing to show are
	 * still positionable.
	 */
	private void renderPreview(HudMod mod) {
		if (mod instanceof matchaclient.client.mod.hud.TextHudMod) {
			((matchaclient.client.mod.hud.TextHudMod) mod).renderEditorPreview();
		} else if (mod instanceof matchaclient.client.mod.mods.KeystrokesMod) {
			((matchaclient.client.mod.mods.KeystrokesMod) mod).renderEditorPreview();
		} else if (mod instanceof matchaclient.client.mod.mods.ArmorStatusMod) {
			((matchaclient.client.mod.mods.ArmorStatusMod) mod).renderEditorPreview();
		} else if (mod instanceof matchaclient.client.mod.mods.PotionStatusMod) {
			((matchaclient.client.mod.mods.PotionStatusMod) mod).renderEditorPreview();
		} else {
			mod.render();
		}
	}

	/** Selection frame, corner handles and the settings gear. */
	private void renderChrome(HudMod mod, int mouseX, int mouseY) {
		float x = mod.getPosition().getX();
		float y = mod.getPosition().getY();
		float width = mod.getScaledWidth();
		float height = mod.getScaledHeight();

		if (width <= 0f || height <= 0f) return;

		boolean isActive = mod == this.active;
		boolean hovered = isActive || contains(mod, mouseX, mouseY);

		MatchaColor frame = isActive ? Theme.MATCHA_BRIGHT : hovered ? Theme.MATCHA : Theme.BORDER_STRONG;

		Draw.outlineRoundedRect(x - 1f, y - 1f, width + 2f, height + 2f, 3f, 1f, frame);

		if (!hovered) return;

		// Corner grips.
		for (int cornerX = 0; cornerX <= 1; cornerX++) {
			for (int cornerY = 0; cornerY <= 1; cornerY++) {
				float handleX = x + width * cornerX - HANDLE / 2f;
				float handleY = y + height * cornerY - HANDLE / 2f;

				Draw.roundedRect(handleX, handleY, HANDLE, HANDLE, 1.5f, frame);
			}
		}

		renderGear(mod, x + width / 2f, y + height / 2f, mouseX, mouseY);
	}

	/**
	 * The settings button: a disc with three dots.
	 *
	 * <p>Drawn from primitives rather than as a glyph -- Inter has no gear character, so a
	 * text icon would render as nothing at all.
	 */
	private void renderGear(HudMod mod, float centerX, float centerY, int mouseX, int mouseY) {
		boolean hovered = distance(mouseX, mouseY, centerX, centerY) <= GEAR_RADIUS;

		Draw.circle(centerX, centerY, GEAR_RADIUS,
				hovered ? Theme.MATCHA_BRIGHT : MatchaColor.rgba(12, 14, 12, 200));
		Draw.circle(centerX, centerY, GEAR_RADIUS - 1f,
				hovered ? Theme.MATCHA : MatchaColor.rgba(28, 30, 28, 230));

		MatchaColor dot = hovered ? Theme.TEXT_ON_ACCENT : Theme.TEXT;
		float spacing = GEAR_RADIUS * 0.42f;

		for (int i = -1; i <= 1; i++) {
			Draw.circle(centerX + i * spacing, centerY, 0.9f, dot);
		}
	}

	private void renderGuides() {
		ScaledResolution resolution = new ScaledResolution(this.mc);

		if (!Float.isNaN(this.guideX)) {
			Draw.rect(this.guideX, 0f, 1f, resolution.getScaledHeight(),
					Theme.MATCHA_BRIGHT.withAlpha(0.55f));
		}

		if (!Float.isNaN(this.guideY)) {
			Draw.rect(0f, this.guideY, resolution.getScaledWidth(), 1f,
					Theme.MATCHA_BRIGHT.withAlpha(0.55f));
		}
	}

	// --- Dragging ---------------------------------------------------------------------

	private void applyMove(int mouseX, int mouseY) {
		ScaledResolution resolution = new ScaledResolution(this.mc);
		float screenWidth = resolution.getScaledWidth();
		float screenHeight = resolution.getScaledHeight();

		float width = this.active.getScaledWidth();
		float height = this.active.getScaledHeight();

		float x = mouseX - this.grabOffsetX;
		float y = mouseY - this.grabOffsetY;

		// Reset before snapping; each axis sets its own if one of the element's lines caught.
		this.snappedAnchorX = null;
		this.snappedAnchorY = null;

		x = snapAxis(x, width, screenWidth, true);
		y = snapAxis(y, height, screenHeight, false);

		x = clamp(x, 0f, Math.max(0f, screenWidth - width));
		y = clamp(y, 0f, Math.max(0f, screenHeight - height));

		// A snapped line anchors to itself, so the element stays attached to that guide as its
		// content resizes it. Unsnapped axes fall back to inferring from the drop position.
		if (this.snappedAnchorX != null) {
			this.active.getPosition().setX(x, this.snappedAnchorX);
		} else {
			this.active.getPosition().setX(x);
		}

		if (this.snappedAnchorY != null) {
			this.active.getPosition().setY(y, this.snappedAnchorY);
		} else {
			this.active.getPosition().setY(y);
		}
	}

	/**
	 * Snaps one axis of the dragged element to the nearest attractive line.
	 *
	 * <p>Three of the element's own lines can snap -- its leading edge, its centre and its
	 * trailing edge -- and each is tested against every candidate line on that axis. The
	 * closest pairing within {@link #SNAP_DISTANCE} wins, so dragging an element's right edge
	 * near a gridline snaps that edge rather than dragging the left edge to it.
	 *
	 * @param position the unsnapped leading-edge position
	 * @param length   the element's extent along this axis
	 * @param axis     whether this is the horizontal axis, which selects which guide to record
	 * @return the snapped leading-edge position
	 */
	private float snapAxis(float position, float length, float screenLength, boolean axis) {
		float[] candidates = snapCandidates(screenLength, axis);

		// The element's own lines, as offsets from its leading edge.
		float[] offsets = {0f, length / 2f, length};

		// Which of the element's own lines each offset represents, so the winner can become the
		// anchor. Index order matches `offsets`.
		HudPosition.Anchor[] anchors = {
				HudPosition.Anchor.START,
				HudPosition.Anchor.CENTER,
				HudPosition.Anchor.END
		};

		float bestPosition = position;
		float bestGuide = Float.NaN;
		float bestDistance = SNAP_DISTANCE;
		HudPosition.Anchor bestAnchor = null;

		for (int i = 0; i < offsets.length; i++) {
			float offset = offsets[i];
			float line = position + offset;

			for (float candidate : candidates) {
				float distance = Math.abs(line - candidate);

				if (distance >= bestDistance) continue;

				bestDistance = distance;
				bestPosition = candidate - offset;
				bestGuide = candidate;
				bestAnchor = anchors[i];
			}
		}

		if (axis) {
			this.snappedAnchorX = bestAnchor;
		} else {
			this.snappedAnchorY = bestAnchor;
		}

		if (!Float.isNaN(bestGuide)) {
			// A guide drawn exactly on the far edge would fall outside the screen.
			float guide = Math.min(bestGuide, screenLength - 1f);

			if (axis) {
				this.guideX = guide;
			} else {
				this.guideY = guide;
			}
		}

		return bestPosition;
	}

	/**
	 * Every line the dragged element may snap to on one axis: the screen's edges and its
	 * halves, thirds and quarters, plus the leading edge, centre and trailing edge of every
	 * other visible HUD element.
	 *
	 * <p>Aligning to another element is what makes a row of HUD pieces line up, and the
	 * fractional gridlines cover the layouts people actually build -- a third of the way across
	 * the screen is a common place to put something, and eyeballing it never quite lands.
	 */
	private float[] snapCandidates(float screenLength, boolean axis) {
		java.util.List<Float> candidates = new java.util.ArrayList<>();

		// Screen edges, plus halves, thirds and quarters. The divisors overlap at the midpoint
		// and the edges; duplicates are harmless, since the nearest match wins either way.
		for (int divisor : new int[] {2, 3, 4}) {
			for (int step = 0; step <= divisor; step++) {
				candidates.add(screenLength * step / divisor);
			}
		}

		for (HudMod mod : hudMods()) {
			if (!mod.isEnabled() || mod == this.active) continue;

			float otherLength = axis ? mod.getScaledWidth() : mod.getScaledHeight();

			if (otherLength <= 0f) continue;

			float start = axis ? mod.getPosition().getX() : mod.getPosition().getY();

			candidates.add(start);
			candidates.add(start + otherLength / 2f);
			candidates.add(start + otherLength);
		}

		float[] result = new float[candidates.size()];

		for (int i = 0; i < result.length; i++) {
			result[i] = candidates.get(i);
		}

		return result;
	}

	/**
	 * Resizes from a corner. Scale follows how far the cursor is from the anchored opposite
	 * corner, and the element is repositioned so that anchor stays put -- so dragging a corner
	 * outward grows the element away from the corner you did not grab.
	 */
	private void applyResize(int mouseX, int mouseY) {
		if (this.resizeStartDistance <= 0f) return;

		float distance = distance(mouseX, mouseY, this.resizeAnchorX, this.resizeAnchorY);
		float scale = this.resizeStartScale * (distance / this.resizeStartDistance);

		this.active.getPosition().setScale(scale);

		// Re-derive the position from the anchor, which is whichever corner was not grabbed.
		float width = this.active.getScaledWidth();
		float height = this.active.getScaledHeight();

		float x = this.grabCornerX == 0 ? this.resizeAnchorX - width : this.resizeAnchorX;
		float y = this.grabCornerY == 0 ? this.resizeAnchorY - height : this.resizeAnchorY;

		ScaledResolution resolution = new ScaledResolution(this.mc);

		x = clamp(x, 0f, Math.max(0f, resolution.getScaledWidth() - width));
		y = clamp(y, 0f, Math.max(0f, resolution.getScaledHeight() - height));

		// The corner left in place during the resize is the one to keep anchoring to: having just
		// grown the element away from it, that is plainly the edge the user is holding fixed.
		this.active.getPosition().setX(x,
				this.grabCornerX == 0 ? HudPosition.Anchor.END : HudPosition.Anchor.START);
		this.active.getPosition().setY(y,
				this.grabCornerY == 0 ? HudPosition.Anchor.END : HudPosition.Anchor.START);
	}

	// --- Hit testing ------------------------------------------------------------------

	private boolean contains(HudMod mod, float x, float y) {
		float left = mod.getPosition().getX();
		float top = mod.getPosition().getY();

		return x >= left && x < left + mod.getScaledWidth()
				&& y >= top && y < top + mod.getScaledHeight();
	}

	private HudMod findAt(float x, float y) {
		List<HudMod> mods = hudMods();

		// Backwards, so the element drawn last and therefore on top wins.
		for (int i = mods.size() - 1; i >= 0; i--) {
			HudMod mod = mods.get(i);

			if (mod.isEnabled() && contains(mod, x, y)) return mod;
		}

		return null;
	}

	/** The corner grip under the cursor for a mod, or null. Index 0 is x, index 1 is y. */
	private int[] handleAt(HudMod mod, float x, float y) {
		float left = mod.getPosition().getX();
		float top = mod.getPosition().getY();
		float width = mod.getScaledWidth();
		float height = mod.getScaledHeight();

		for (int cornerX = 0; cornerX <= 1; cornerX++) {
			for (int cornerY = 0; cornerY <= 1; cornerY++) {
				float handleX = left + width * cornerX;
				float handleY = top + height * cornerY;

				if (Math.abs(x - handleX) <= HANDLE && Math.abs(y - handleY) <= HANDLE) {
					return new int[] {cornerX, cornerY};
				}
			}
		}

		return null;
	}

	// --- Input ------------------------------------------------------------------------

	@Override
	protected void mouseClicked(int mouseX, int mouseY, int button) {
		super.mouseClicked(mouseX, mouseY, button);

		if (button != 0) return;

		// The settings button sits above the HUD chrome, so it takes the click first.
		if (buttonContains(mouseX, mouseY)) {
			this.mc.displayGuiScreen(new ModMenuScreen(this));
			return;
		}

		// Handles and the gear extend past the element, so check every mod's chrome before
		// falling back to a plain hit test on the bodies.
		List<HudMod> mods = hudMods();

		for (int i = mods.size() - 1; i >= 0; i--) {
			HudMod mod = mods.get(i);

			if (!mod.isEnabled() || mod.getScaledWidth() <= 0f) continue;

			float centerX = mod.getPosition().getX() + mod.getScaledWidth() / 2f;
			float centerY = mod.getPosition().getY() + mod.getScaledHeight() / 2f;

			if (distance(mouseX, mouseY, centerX, centerY) <= GEAR_RADIUS) {
				this.mc.displayGuiScreen(new ModMenuScreen(mod, this));
				return;
			}

			int[] handle = handleAt(mod, mouseX, mouseY);

			if (handle != null) {
				beginResize(mod, handle[0], handle[1]);
				return;
			}
		}

		HudMod target = findAt(mouseX, mouseY);

		if (target == null) {
			this.active = null;
			return;
		}

		this.active = target;
		this.mode = Mode.MOVE;
		this.grabOffsetX = mouseX - target.getPosition().getX();
		this.grabOffsetY = mouseY - target.getPosition().getY();
	}

	private void beginResize(HudMod mod, int cornerX, int cornerY) {
		this.active = mod;
		this.mode = Mode.RESIZE;
		this.grabCornerX = cornerX;
		this.grabCornerY = cornerY;

		float left = mod.getPosition().getX();
		float top = mod.getPosition().getY();
		float width = mod.getScaledWidth();
		float height = mod.getScaledHeight();

		// Anchor is the corner opposite the one grabbed.
		this.resizeAnchorX = cornerX == 0 ? left + width : left;
		this.resizeAnchorY = cornerY == 0 ? top + height : top;

		float grabX = left + width * cornerX;
		float grabY = top + height * cornerY;

		this.resizeStartScale = mod.getPosition().getScale();
		this.resizeStartDistance = distance(grabX, grabY, this.resizeAnchorX, this.resizeAnchorY);
	}

	@Override
	protected void mouseReleased(int mouseX, int mouseY, int button) {
		super.mouseReleased(mouseX, mouseY, button);

		// Releasing writes through the settings, which queues the debounced save.
		this.mode = Mode.NONE;
	}

	@Override
	protected void keyTyped(char typedChar, int keyCode) {
		if (keyCode == Keyboard.KEY_ESCAPE) {
			this.mc.displayGuiScreen(null);
			return;
		}

		super.keyTyped(typedChar, keyCode);
	}

	@Override
	protected void renderBackdrop(int mouseX, int mouseY, float partialTicks) {
		ScaledResolution resolution = new ScaledResolution(this.mc);

		Draw.rect(0f, 0f, resolution.getScaledWidth(), resolution.getScaledHeight(),
				Theme.SCRIM_WORLD);
	}

	private static float distance(float x1, float y1, float x2, float y2) {
		float deltaX = x2 - x1;
		float deltaY = y2 - y1;

		return (float) Math.sqrt(deltaX * deltaX + deltaY * deltaY);
	}

	private static float clamp(float value, float min, float max) {
		if (value < min) return min;
		if (value > max) return max;

		return value;
	}
}
