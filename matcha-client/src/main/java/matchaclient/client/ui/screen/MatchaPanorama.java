package matchaclient.client.ui.screen;

import matchaclient.client.render.MatchaColor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;
import org.lwjgl.util.glu.Project;

/**
 * The slowly drifting cubemap behind the main menu.
 *
 * <p>This is a reimplementation of vanilla's panorama rather than a call into it, for a
 * resource-loading reason. Vanilla's paths are
 * {@code assets/minecraft/textures/gui/title/background/panorama_N.png}, and the Minecraft
 * client jar already contains files at exactly those paths. Resources resolve through
 * {@code Class.getResourceAsStream}, which returns the first classpath match, and the game jar
 * precedes the mod on the classpath -- so bundling replacements at the vanilla paths silently
 * loses to vanilla's own copies. The images therefore live under {@code matcha/skybox/}, a
 * path the game jar has nothing at, and are drawn here.
 *
 * <p>The domain is still {@code minecraft}: {@code DefaultResourcePack} hardcodes its set of
 * resource domains to {@code minecraft} and {@code realms}, so a custom domain would not
 * resolve at all.
 */
public final class MatchaPanorama {
	private static final ResourceLocation[] FACES = {
			new ResourceLocation("matcha/skybox/panorama_0.png"),
			new ResourceLocation("matcha/skybox/panorama_1.png"),
			new ResourceLocation("matcha/skybox/panorama_2.png"),
			new ResourceLocation("matcha/skybox/panorama_3.png"),
			new ResourceLocation("matcha/skybox/panorama_4.png"),
			new ResourceLocation("matcha/skybox/panorama_5.png")
	};

	/** Resolution of the offscreen buffer the cubemap is rendered into before blurring. */
	private static final int BUFFER_SIZE = 256;

	/** Blur passes. Each is a cheap copy-and-smear of the buffer onto itself. */
	private static final int BLUR_PASSES = 7;

	/** Grid of offset copies vanilla composites to fake depth of field. */
	private static final int JITTER_GRID = 8;

	private final DynamicTexture viewportTexture = new DynamicTexture(BUFFER_SIZE, BUFFER_SIZE);
	private final ResourceLocation backgroundTexture;

	/**
	 * Wall-clock start shared by every {@link MatchaPanorama} instance, so the splash screen's
	 * panorama and the main menu's each independently constructed instance -- read the same
	 * camera position at the same real moment instead of each restarting its drift from zero
	 * when constructed. {@code tick()} is kept as a no-op call site rather than removed outright,
	 * so callers driving it once per client tick do not need to change.
	 */
	private static final long START_MILLIS = System.currentTimeMillis();

	public MatchaPanorama() {
		this.backgroundTexture = Minecraft.getMinecraft().getTextureManager()
				.getDynamicTextureLocation("matcha_panorama", this.viewportTexture);
	}

	/** No longer needed: the drift is driven by wall-clock time, shared across every instance. */
	public void tick() {
	}

	/** The shared drift clock, in the same units {@code timer} used to be: ticks since start. */
	private static float sharedTimer() {
		return (System.currentTimeMillis() - START_MILLIS) / 50f;
	}

	/**
	 * Draws the panorama, scaled to fill the screen.
	 *
	 * <p>Alpha is disabled around the render because the cubemap composite relies on additive
	 * coverage rather than alpha testing; leaving it on drops most of the jittered copies.
	 *
	 * <p>Routes through vanilla's main framebuffer ({@code minecraft.getFramebuffer()}) around
	 * the offscreen square render, purely so the blur's viewport switch does not disturb
	 * whatever else that framebuffer is doing (post-processing, anti-aliasing) once the normal
	 * game loop is managing it every frame. See {@link #renderDirect} for the earlier-startup
	 * case, before that framebuffer exists in any meaningful state to preserve.
	 */
	public void render(float partialTicks) {
		Minecraft minecraft = Minecraft.getMinecraft();

		minecraft.getFramebuffer().unbindFramebuffer();
		renderSquareBlurred(partialTicks);
		minecraft.getFramebuffer().bindFramebuffer(true);

		GlStateManager.viewport(0, 0, Display.getWidth(), Display.getHeight());

		drawToScreen();

		GlStateManager.shadeModel(GL11.GL_FLAT);
		GlStateManager.enableAlpha();
	}

	/**
	 * Same rendering {@link #render} does, but without touching
	 * {@code minecraft.getFramebuffer()} (vanilla's main framebuffer) -- a dependency that only
	 * behaves correctly once {@code EntityRenderer} exists and is cycling that framebuffer every
	 * frame, which is not the case yet during the splash screen (shown before {@code startGame}
	 * has gotten anywhere near constructing {@code EntityRenderer}). Using {@link #render} there
	 * produced a tiny, wrongly-scaled square instead of a full-window blurred background.
	 *
	 * <p>The blur itself never actually needed {@code framebufferMc}: {@link #blurPass} only
	 * calls {@code glCopyTexSubImage2D}, which reads back whatever is already in the currently
	 * bound color buffer at the current viewport. {@code framebufferMc}'s bind/unbind in
	 * {@link #render} exists only to keep the blur's viewport switch from disturbing vanilla's
	 * own post-processing FBO -- not something the blur mechanism itself requires -- so skipping
	 * it and blurring straight against the default framebuffer produces the same result here.
	 */
	public void renderDirect(float partialTicks) {
		renderSquareBlurred(partialTicks);

		GlStateManager.viewport(0, 0, Display.getWidth(), Display.getHeight());

		drawToScreen();

		GlStateManager.shadeModel(GL11.GL_FLAT);
		GlStateManager.enableAlpha();
	}

	/** The square, blurred cubemap render shared by {@link #render} and {@link #renderDirect}. */
	private void renderSquareBlurred(float partialTicks) {
		GlStateManager.disableAlpha();

		// Vanilla's list widgets leave the global shade model at GL_FLAT, and nothing tracks it,
		// so it is set explicitly here rather than inherited from whatever drew last.
		GlStateManager.shadeModel(GL11.GL_SMOOTH);

		GlStateManager.viewport(0, 0, BUFFER_SIZE, BUFFER_SIZE);

		drawCubemap(partialTicks, 1f, true);

		for (int pass = 0; pass < BLUR_PASSES; pass++) {
			blurPass();
		}
	}

	/**
	 * Renders the six cube faces from inside, jittered into a grid to soften the result.
	 *
	 * @param rollForSquareBuffer applies an extra 90-degree roll that only reads correctly once
	 * {@link #render} crops its square offscreen buffer back down and stretches it to the real
	 * aspect ratio in {@link #drawToScreen}; a direct, non-square draw at the true aspect ratio
	 * must skip it or the whole scene renders on its side, as {@link #renderDirect} was doing.
	 */
	private void drawCubemap(float partialTicks, float aspect, boolean rollForSquareBuffer) {
		Tessellator tessellator = Tessellator.getInstance();
		WorldRenderer renderer = tessellator.getWorldRenderer();

		GlStateManager.matrixMode(GL11.GL_PROJECTION);
		GlStateManager.pushMatrix();
		GlStateManager.loadIdentity();
		Project.gluPerspective(120f, aspect, 0.05f, 10f);

		GlStateManager.matrixMode(GL11.GL_MODELVIEW);
		GlStateManager.pushMatrix();
		GlStateManager.loadIdentity();

		GlStateManager.color(1f, 1f, 1f, 1f);
		GlStateManager.rotate(180f, 1f, 0f, 0f);

		if (rollForSquareBuffer) {
			GlStateManager.rotate(90f, 0f, 0f, 1f);
		}

		GlStateManager.enableBlend();
		GlStateManager.disableAlpha();
		GlStateManager.disableCull();
		GlStateManager.depthMask(false);
		GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);

		float time = sharedTimer() + partialTicks;

		for (int cell = 0; cell < JITTER_GRID * JITTER_GRID; cell++) {
			GlStateManager.pushMatrix();

			// Sub-pixel offsets across the grid; averaging them is what produces the softness.
			float offsetX = ((cell % JITTER_GRID) / (float) JITTER_GRID - 0.5f) / 64f;
			float offsetY = ((cell / JITTER_GRID) / (float) JITTER_GRID - 0.5f) / 64f;

			GlStateManager.translate(offsetX, offsetY, 0f);

			// A slow bob plus a continuous yaw, so the view never sits still.
			GlStateManager.rotate(MathHelper.sin(time / 400f) * 25f + 20f, 1f, 0f, 0f);
			GlStateManager.rotate(-time * 0.1f, 0f, 1f, 0f);

			// Each successive copy contributes less, so the composite stays in range.
			int alpha = 255 / (cell + 1);

			for (int face = 0; face < 6; face++) {
				GlStateManager.pushMatrix();
				orientFace(face);

				Minecraft.getMinecraft().getTextureManager().bindTexture(FACES[face]);

				renderer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
				renderer.pos(-1d, -1d, 1d).tex(0d, 0d).color(255, 255, 255, alpha).endVertex();
				renderer.pos(1d, -1d, 1d).tex(1d, 0d).color(255, 255, 255, alpha).endVertex();
				renderer.pos(1d, 1d, 1d).tex(1d, 1d).color(255, 255, 255, alpha).endVertex();
				renderer.pos(-1d, 1d, 1d).tex(0d, 1d).color(255, 255, 255, alpha).endVertex();
				tessellator.draw();

				GlStateManager.popMatrix();
			}

			GlStateManager.popMatrix();

			// Keep alpha out of the accumulation; only colour should build up.
			GlStateManager.colorMask(true, true, true, false);
		}

		renderer.setTranslation(0d, 0d, 0d);
		GlStateManager.colorMask(true, true, true, true);

		GlStateManager.matrixMode(GL11.GL_PROJECTION);
		GlStateManager.popMatrix();
		GlStateManager.matrixMode(GL11.GL_MODELVIEW);
		GlStateManager.popMatrix();

		GlStateManager.depthMask(true);
		GlStateManager.enableCull();
		GlStateManager.enableDepth();
	}

	/** Rotates the modelview so face {@code index} lands on the +Z side of the cube. */
	private void orientFace(int index) {
		switch (index) {
			case 1:
				GlStateManager.rotate(90f, 0f, 1f, 0f);
				break;
			case 2:
				GlStateManager.rotate(180f, 0f, 1f, 0f);
				break;
			case 3:
				GlStateManager.rotate(-90f, 0f, 1f, 0f);
				break;
			case 4:
				GlStateManager.rotate(90f, 1f, 0f, 0f);
				break;
			case 5:
				GlStateManager.rotate(-90f, 1f, 0f, 0f);
				break;
			default:
				break;
		}
	}

	/**
	 * One horizontal smear: copies the framebuffer into a texture and redraws it as three
	 * slightly offset, fading layers.
	 */
	private void blurPass() {
		Minecraft.getMinecraft().getTextureManager().bindTexture(this.backgroundTexture);

		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
		GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, BUFFER_SIZE, BUFFER_SIZE);

		GlStateManager.enableBlend();
		GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
		GlStateManager.colorMask(true, true, true, false);
		GlStateManager.disableAlpha();

		ScaledResolution resolution = new ScaledResolution(Minecraft.getMinecraft());
		float width = resolution.getScaledWidth();
		float height = resolution.getScaledHeight();

		Tessellator tessellator = Tessellator.getInstance();
		WorldRenderer renderer = tessellator.getWorldRenderer();

		renderer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);

		int layers = 3;

		for (int layer = 0; layer < layers; layer++) {
			float alpha = 1f / (layer + 1);
			float shift = (layer - layers / 2) / 256f;

			renderer.pos(width, height, 0d).tex(shift, 1d).color(1f, 1f, 1f, alpha).endVertex();
			renderer.pos(width, 0d, 0d).tex(1f + shift, 1d).color(1f, 1f, 1f, alpha).endVertex();
			renderer.pos(0d, 0d, 0d).tex(1f + shift, 0d).color(1f, 1f, 1f, alpha).endVertex();
			renderer.pos(0d, height, 0d).tex(shift, 0d).color(1f, 1f, 1f, alpha).endVertex();
		}

		tessellator.draw();

		GlStateManager.enableAlpha();
		GlStateManager.colorMask(true, true, true, true);
	}

	/** Stretches the blurred buffer across the screen, cropping to preserve aspect ratio. */
	private void drawToScreen() {
		ScaledResolution resolution = new ScaledResolution(Minecraft.getMinecraft());
		float width = resolution.getScaledWidth();
		float height = resolution.getScaledHeight();

		// Fit the square buffer to the longer screen axis so neither axis is squashed.
		float scale = width > height ? 120f / width : 120f / height;
		float halfHeight = height * scale / BUFFER_SIZE;
		float halfWidth = width * scale / BUFFER_SIZE;

		Tessellator tessellator = Tessellator.getInstance();
		WorldRenderer renderer = tessellator.getWorldRenderer();

		GlStateManager.color(1f, 1f, 1f, 1f);

		renderer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
		renderer.pos(0d, height, 0d).tex(0.5f - halfHeight, 0.5f + halfWidth)
				.color(1f, 1f, 1f, 1f).endVertex();
		renderer.pos(width, height, 0d).tex(0.5f - halfHeight, 0.5f - halfWidth)
				.color(1f, 1f, 1f, 1f).endVertex();
		renderer.pos(width, 0d, 0d).tex(0.5f + halfHeight, 0.5f - halfWidth)
				.color(1f, 1f, 1f, 1f).endVertex();
		renderer.pos(0d, 0d, 0d).tex(0.5f + halfHeight, 0.5f + halfWidth)
				.color(1f, 1f, 1f, 1f).endVertex();
		tessellator.draw();
	}

	/** True when every face resolved, so callers can fall back to a flat fill. */
	public static boolean texturesPresent() {
		for (ResourceLocation face : FACES) {
			try {
				Minecraft.getMinecraft().getResourceManager().getResource(face);
			} catch (Exception e) {
				return false;
			}
		}

		return true;
	}

	/** A flat wash used when the panorama images are unavailable. */
	public static MatchaColor fallbackColor() {
		return MatchaColor.hex("#10160F");
	}
}
