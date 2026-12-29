package matchaclient.client.mod.hud;

import matchaclient.client.mod.config.SettingGroup;
import matchaclient.client.mod.AbstractMod;
import matchaclient.client.mod.ModCategory;
import lombok.Getter;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;

/**
 * A mod that draws onto the in-game HUD.
 *
 * <p>Subclasses render in their own local space starting at the origin; the manager applies
 * the position and scale transform around {@link #render()}. Reported width and height feed
 * the HUD editor's drag handles, so they must reflect what was actually drawn.
 */
public abstract class HudMod extends AbstractMod {
	/** Placement persists with the mod's other settings but is edited by dragging. */
	@SettingGroup(visible = false)
	@Getter private final HudPosition position;

	/** Set by {@link #render()} implementations so the editor knows the element's extent. */
	@Getter protected float width;
	@Getter protected float height;

	/** The extent last handed to the position, so it is only pushed through when it changes. */
	private float syncedWidth = Float.NaN;
	private float syncedHeight = Float.NaN;

	protected HudMod(String id, String name, String description, double defaultX, double defaultY) {
		super(id, name, description, ModCategory.HUD);

		this.position = new HudPosition(defaultX, defaultY);
	}

	/**
	 * Draws the element with its top-left corner at the origin. Called inside a transform that
	 * has already applied position and scale.
	 */
	public abstract void render();

	/**
	 * Sets {@link #width} and {@link #height} to what {@link #render()} is about to draw, without
	 * drawing anything.
	 *
	 * <p>Called immediately before the transform is set up, so an anchored position resolves
	 * against this frame's size rather than the previous frame's. Overriding it is what keeps a
	 * right- or centre-anchored element from visibly jumping on the frame its content changes
	 * width: without it, the element is placed using the old size and only corrects itself next
	 * frame, which reads as a one-frame twitch.
	 *
	 * <p>The default does nothing, which falls back to the previous frame's measurement. That is
	 * correct but one frame stale, so it only suits elements whose size never changes.
	 * Implementations must be pure measurement -- no drawing, no GL state -- since this runs
	 * outside the transform.
	 */
	protected void measure() {
	}

	/**
	 * Draws the element at its configured place on screen, applying the position and scale
	 * transform. This is what the HUD mixin and the editor both call.
	 */
	public void renderTransformed() {
		float scale = this.position.getScale();

		// Measured before the transform, so an anchored position resolves against the size the
		// element is about to have rather than the size it had last frame.
		measureNow();

		GlStateManager.pushMatrix();
		GlStateManager.translate(this.position.getX(), this.position.getY(), 0f);
		GlStateManager.scale(scale, scale, 1f);

		render();

		GlStateManager.popMatrix();

		// render() is the authority on the extent -- measure() only predicts it. Re-syncing here
		// keeps hit testing honest if the two ever disagree, and costs nothing when they agree.
		syncExtent();
	}

	/**
	 * Re-measures and pushes the result through to the position.
	 *
	 * <p>Public so the editor can bring an element's geometry up to date before hit testing it,
	 * which it does before anything has rendered this frame.
	 */
	public void measureNow() {
		measure();
		syncExtent();
	}

	/**
	 * Measures against the sample content the editor draws rather than the live content.
	 *
	 * <p>Mods whose preview differs from their real output override this; the default measures
	 * normally. Without it an element with nothing currently to show -- no potion effects, an
	 * empty armour slot -- would be hit-tested as zero-sized while the editor visibly draws
	 * placeholder content, leaving something on screen that cannot be grabbed.
	 */
	public void measureEditorPreviewNow() {
		measureNow();
	}

	/**
	 * Pushes the measured extent into the position, so it can resolve an anchored placement.
	 */
	protected void syncExtent() {
		if (this.width == this.syncedWidth && this.height == this.syncedHeight) return;

		this.position.setExtent(this.width, this.height);

		this.syncedWidth = this.width;
		this.syncedHeight = this.height;
	}

	/**
	 * Width on screen after scaling, for hit testing in the editor.
	 *
	 * <p>Reports the last measurement rather than taking a fresh one. Re-measuring here would
	 * overwrite the editor's preview sizing -- which is deliberately of sample content, not live
	 * content -- part-way through a frame, and these are read many times per frame while hit
	 * testing and snapping.
	 */
	public float getScaledWidth() {
		return this.width * this.position.getScale();
	}

	public float getScaledHeight() {
		return this.height * this.position.getScale();
	}

	/**
	 * Whether the element should draw right now. HUD mods that need a player or world
	 * override this; the default requires both.
	 */
	public boolean shouldRender() {
		Minecraft minecraft = Minecraft.getMinecraft();

		return minecraft.thePlayer != null && minecraft.theWorld != null;
	}

	/**
	 * Sample content used while positioning in the editor, so an element with nothing to show
	 * (no potion effects, say) is still visible to drag.
	 */
	public boolean shouldRenderInEditor() {
		return true;
	}
}
