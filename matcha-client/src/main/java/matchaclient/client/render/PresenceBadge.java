package matchaclient.client.render;

import matchaclient.client.MatchaClient;
import matchaclient.client.ui.screen.MatchaMark;

import org.lwjgl.opengl.GL11;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;

/**
 * Draws the small Matcha badge next to a player's nametag when they are also online with Matcha
 * Client.
 *
 * <p>Not a mixin itself: Mixin forbids a mixin class from exposing any non-private member (even
 * to another mixin in the same package), so the drawing logic shared by both of the actual
 * nametag hook points -- {@code MixinRender} for standing/walking players, and
 * {@code MixinRendererLivingEntity} for the sneaking branch, which draws its label entirely
 * inline and never reaches {@code Render.renderLivingLabel} at all -- lives here instead. Both
 * branches build an identical billboarded transform and background-quad box, so the same draw
 * call and offset math apply unchanged to either.
 *
 * <p>Both hook points inject right before vanilla's own {@code popMatrix()} call, not at
 * {@code @At("TAIL")}: bytecode inspection confirmed {@code TAIL} resolves to the method's final
 * {@code return} instruction, which in both methods comes <em>after</em> {@code popMatrix()} --
 * meaning the billboarded local transform has already been torn down by the time a {@code TAIL}
 * injection runs. Drawing there emits geometry in the outer (world) transform instead, which is
 * what first showed up as a razor-thin, far-away sliver instead of a badge next to the name.
 *
 * <p>Depth and lighting are both explicitly reset around the draw for the same reason: vanilla
 * re-enables both partway through each method, well before its own {@code popMatrix()} -- by the
 * time either injection point runs, depth and lighting are already back on. Leaving lighting on
 * let the 3D scene's lighting tint the badge instead of it reading as a flat HUD-style icon;
 * leaving normal depth testing on let it be silently discarded by the depth buffer, and even
 * disabling depth outright (matching how nametag text itself renders) only stops existing
 * content from covering it -- it does nothing about entities/water/particles drawn afterward in
 * the same frame painting over it. Depth is instead forced to always-pass-and-write
 * ({@code GL_ALWAYS}) so the badge's own depth value ends up in the depth buffer, and anything
 * drawn later is correctly tested against it.
 */
public final class PresenceBadge {
	/** Roughly matches the nametag's own text height -- the badge's actual on-screen footprint. */
	private static final float BADGE_SIZE = 8f;

	/** Gap between the end of the name and the badge. */
	private static final float BADGE_GAP = 3f;

	/**
	 * The size {@link MatchaMark#draw} is actually called with, matching the main menu's own
	 * wordmark usage. Several of its internal proportions (outline stroke width, stem/vein
	 * thickness, sway amplitude) are a {@code Math.max(fixedFloor, size * factor)} of a fixed
	 * pixel floor and a proportional term; at {@link #BADGE_SIZE} directly, those floors -- never
	 * exercised at the mark's normal ~46px sizes, where the proportional term already clears them
	 * -- would dominate instead and throw off the whole shape's proportions (an outline as thick
	 * as the corner radius, a stem nearly as thick as it is tall, sway too small to see at all).
	 * Drawing at this reference size instead keeps every one of those formulas in the range they
	 * were actually tuned for, and the surrounding {@code scale()} shrinks the whole result down
	 * to the real badge footprint afterward.
	 */
	private static final float REFERENCE_SIZE = 46f;

	private static final float SCALE = BADGE_SIZE / REFERENCE_SIZE;

	// Raw epoch millis/seconds has so little float precision left at this magnitude (~1.7e9) that
	// sin(time * 0.8f) barely changes between frames -- effectively frozen. Measuring from a fixed
	// start point keeps the value small enough for float trig to stay smooth, the same way
	// MatchaPanorama's sharedTimer() avoids the same trap for the panorama drift.
	private static final long START_MILLIS = System.currentTimeMillis();

	private static long matcha$lastLog;

	private PresenceBadge() {
	}

	public static void drawIfOnline(Entity entity, String text) {
		boolean isPlayer = entity instanceof AbstractClientPlayer;
		MatchaClient client = MatchaClient.getInstance();
		boolean online = isPlayer && client != null && client.getMatchaTag().isOnline(entity.getUniqueID());

		if (!isPlayer || !online) return;

		FontRenderer vanillaFont = Minecraft.getMinecraft().fontRendererObj;

		if (vanillaFont == null) return;

		// Matches vanilla's own background quad bounds for this label exactly: (-halfWidth-1, -1)
		// to (halfWidth+1, 8), in both the standing and sneaking branches -- so the badge sits
		// flush against the actual visible text box instead of a guessed offset.
		float halfTextWidth = vanillaFont.getStringWidth(text) / 2f;
		float badgeX = halfTextWidth + 1f + BADGE_GAP;
		float badgeTop = -1f;

		GlStateManager.pushMatrix();

		// See this class's javadoc for why both of these are reset here rather than trusted from
		// vanilla's own state at this point in the method.
		GlStateManager.disableLighting();
		GlStateManager.enableDepth();
		GlStateManager.depthFunc(GL11.GL_ALWAYS);
		GlStateManager.depthMask(true);

		// Translate to where the badge's top-left should land, then scale the whole draw down so
		// MatchaMark itself still draws at REFERENCE_SIZE (see the field's javadoc for why) but
		// occupies only BADGE_SIZE on screen.
		GlStateManager.translate(badgeX, badgeTop, 0f);
		GlStateManager.scale(SCALE, SCALE, 1f);

		// MatchaMark.draw manages its own texture/blend/colour state internally (via Draw's
		// enable2D/disable2D) the same way it does everywhere else it's used. Elapsed time since
		// START_MILLIS, not raw epoch time -- see that field's comment for why.
		float time = (System.currentTimeMillis() - START_MILLIS) / 1000f;
		MatchaMark.draw(0f, 0f, REFERENCE_SIZE, time, 1f);

		// GL_LEQUAL is vanilla's own normal depth function (set once at startup); restoring it
		// rather than leaving GL_ALWAYS active is what lets later draws in the same frame be
		// properly occluded by this quad's freshly written depth instead of ignoring depth too.
		// Lighting is restored since vanilla's own code (in both branches) re-enables it right
		// after this point and expects it to already be off up to here.
		GlStateManager.depthFunc(GL11.GL_LEQUAL);
		GlStateManager.enableLighting();
		GlStateManager.popMatrix();
	}
}
