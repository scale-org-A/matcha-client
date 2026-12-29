package matchaclient.client.ui.screen;

import matchaclient.client.MatchaClient;
import matchaclient.client.render.Draw;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.render.font.Fonts;
import matchaclient.client.render.splash.LoadingProgress;
import matchaclient.client.ui.Theme;
import matchaclient.client.ui.core.Element;
import matchaclient.client.ui.core.Insets;
import matchaclient.client.ui.core.Size;
import matchaclient.client.ui.layout.FlexLayout;
import matchaclient.client.ui.widget.LoadingBar;
import matchaclient.client.ui.widget.Panel;
import matchaclient.client.ui.widget.Text;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;

/**
 * Shown in place of the Mojang splash while the game finishes its own startup: resource pack
 * discovery, texture stitching and renderer construction, all reported through
 * {@link LoadingProgress} by {@code MixinMinecraftLoading}.
 *
 * <p>Built as a normal {@link MatchaScreen} rather than a bespoke framebuffer painter, so it
 * shares the same panorama backdrop and element tree every other screen in this mod uses. It is
 * driven by {@code MixinMinecraft}'s manual repaint loop, since the real game loop -- which
 * would otherwise call {@code drawScreen} on its own -- does not exist yet at this point in
 * startup. Released the instant {@code startGame} shows the main menu.
 */
public final class MatchaSplashScreen extends MatchaScreen {
	private static final float BAR_WIDTH_FRACTION = 0.34f;

	/**
	 * The splash still on screen while the game finishes loading, if any.
	 *
	 * <p>Held statically because the code that repaints it -- mixins reporting vanilla's own
	 * loading steps -- has no reference to the instance the splash mixin created.
	 */
	private static volatile MatchaSplashScreen active;

	private MatchaPanorama panorama;

	@Override
	public void initGui() {
		// Not constructed here: MatchaPanorama reaches through Minecraft.getTextureManager(),
		// which is null until vanilla constructs renderEngine partway through startGame -- well
		// after this screen can first appear (shown from createDisplay's tail). See
		// ensurePanorama(), called lazily once that dependency actually exists.

		super.initGui();
	}

	@Override
	protected Element buildContent() {
		Panel root = new Panel(FlexLayout.column().gap(Theme.GAP_LOOSE).align(FlexLayout.Align.CENTER)
				.justify(FlexLayout.Justify.CENTER));
		root.getStyle().width(Size.FULL).height(Size.FULL);

		root.add(buildWordmark());
		root.add(buildProgress());

		return root;
	}

	/** Matches the wordmark {@code MixinGuiMainMenu} draws: uppercase, plain colour, drop shadow. */
	private Element buildWordmark() {
		Text wordmark = Text.of(MatchaClient.NAME.toUpperCase(), Fonts.display);
		wordmark.color(Theme.TEXT);
		wordmark.shadow(true);
		wordmark.getStyle().margin(Insets.of(0f, 0f, Theme.GAP_LOOSE, 0f));

		return wordmark;
	}

	private Element buildProgress() {
		Panel wrapper = new Panel(FlexLayout.column().gap(Theme.GAP).align(FlexLayout.Align.CENTER));
		wrapper.getStyle().width(Size.FULL);

		LoadingBar bar = new LoadingBar(LoadingProgress::getProgress);
		bar.getStyle().width(Size.percent(BAR_WIDTH_FRACTION));

		Text status = Text.live(LoadingProgress::getStatus, Fonts.small);
		status.align(Text.Alignment.CENTER);
		status.getStyle().textColor(Theme.TEXT_MUTED).width(Size.percent(BAR_WIDTH_FRACTION));

		wrapper.addAll(bar, status);

		return wrapper;
	}

	/**
	 * Builds the panorama the first time it is safe to: once {@code renderEngine} exists.
	 * Before that -- shown as early as {@code createDisplay}'s tail -- {@link MatchaPanorama}'s
	 * constructor would NPE reaching through {@code Minecraft.getTextureManager()}.
	 */
	private boolean ensurePanorama() {
		if (this.panorama != null) return true;
		if (Minecraft.getMinecraft().getTextureManager() == null) return false;

		this.panorama = new MatchaPanorama();

		return true;
	}

	@Override
	protected void renderBackdrop(int mouseX, int mouseY, float partialTicks) {
		ScaledResolution resolution = new ScaledResolution(this.mc);
		float width = resolution.getScaledWidth();
		float height = resolution.getScaledHeight();

		ensurePanorama();

		if (this.panorama != null && MatchaPanorama.texturesPresent()) {
			this.panorama.renderDirect(partialTicks);
		} else {
			Draw.rect(0f, 0f, width, height, MatchaPanorama.fallbackColor());
		}

		Draw.rect(0f, 0f, width, height, MatchaColor.rgba(22, 23, 23, 50));
	}

	/** Keeps a splash on screen after startup, so it can keep being repainted. */
	public static void hold(MatchaSplashScreen splash) {
		active = splash;
	}

	/**
	 * Repaints the held splash, if there is one, and presents the frame.
	 *
	 * <p>Called from the game's own loading steps so the status text keeps up with them. Safe
	 * to call when nothing is held.
	 *
	 * <p>Presenting is not optional here: nothing else pumps {@code Display.update()} between
	 * this screen being shown and the real game loop starting, so without it every one of these
	 * repaints would draw into the back buffer and never actually reach the window.
	 */
	public static void repaint() {
		MatchaSplashScreen splash = active;

		if (splash == null) return;

		try {
			setUpGuiProjection();

			splash.drawScreen(0, 0, 1f);

			Minecraft.getMinecraft().updateDisplay();
		} catch (RuntimeException e) {
			// A failure here would take down startup for a purely cosmetic frame.
			active = null;

			System.err.println("matcha: splash repaint failed: " + e);
		}
	}

	/**
	 * Sets up the ortho GUI projection {@code EntityRenderer} normally applies before every
	 * {@code GuiScreen.drawScreen} call.
	 *
	 * <p>{@code EntityRenderer} does not exist yet this early in startup -- it is constructed
	 * much later in {@code startGame} -- so nothing is doing this setup on the splash's behalf.
	 * Without it, {@code drawScreen} paints into whatever projection and depth/blend state
	 * happened to be left over from vanilla's own texture/model setup, which is why the window
	 * showed nothing at all rather than a mis-rendered frame.
	 */
	private static void setUpGuiProjection() {
		Minecraft minecraft = Minecraft.getMinecraft();
		ScaledResolution resolution = new ScaledResolution(minecraft);

		// The real, live window size in physical pixels -- not minecraft.displayWidth/Height,
		// which this early in startup may not yet have been refreshed to match, and not
		// whatever viewport MatchaPanorama's own cubemap pass last left bound (a 256x256 square,
		// which is exactly the "tiny square in the corner" this was showing as instead of filling
		// the window).
		GlStateManager.viewport(0, 0, Display.getWidth(), Display.getHeight());

		// The real game loop's very first frame clears the screen (runGameLoop's GlStateManager
		// .clear call, before EntityRenderer/GuiMainMenu have painted anything over it yet) using
		// whatever glClearColor happens to already be set. Nothing pins that color to anything in
		// particular this early, so pinning it to black here -- on every splash frame, including
		// the last one before the splash releases -- means that first real-loop clear reads as a
		// black flash if it's visible at all, instead of whatever the driver/OptiFine default
		// clear color is (seen as a white flash at the splash-to-menu handoff).
		GlStateManager.clearColor(0f, 0f, 0f, 1f);
		GlStateManager.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
		GlStateManager.matrixMode(GL11.GL_PROJECTION);
		GlStateManager.loadIdentity();
		GlStateManager.ortho(0d, resolution.getScaledWidth_double(), resolution.getScaledHeight_double(),
				0d, 1000d, 3000d);
		GlStateManager.matrixMode(GL11.GL_MODELVIEW);
		GlStateManager.loadIdentity();
		GlStateManager.translate(0f, 0f, -2000f);

		GlStateManager.disableLighting();
		GlStateManager.disableFog();
		GlStateManager.disableDepth();
		GlStateManager.enableTexture2D();
		GlStateManager.enableAlpha();
		GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F);
		GlStateManager.enableBlend();
		GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
	}

	/** Drops the held splash reference. The screen itself is torn down by vanilla's own GuiScreen lifecycle. */
	public static void release() {
		active = null;
	}

	public static MatchaSplashScreen getActive() {
		return active;
	}
}
