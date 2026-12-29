package matchaclient.client.mixin;

import matchaclient.client.MatchaClient;
import matchaclient.client.render.font.Fonts;
import matchaclient.client.ui.screen.MatchaSplashScreen;
import matchaclient.client.server.ServerDetector;
import org.lwjgl.opengl.Display;
import org.spongepowered.asm.mixin.Mixin;

import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureManager;

/** Client lifecycle: window title, loading screen, key registration, ticking and shutdown. */
@Mixin(Minecraft.class)
public abstract class MixinMinecraft {
	@Redirect(
			method = "createDisplay",
			at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/Display;setTitle(Ljava/lang/String;)V"))
	private void matcha$setTitle(String vanillaTitle) {
		Display.setTitle(MatchaClient.NAME + " " + MatchaClient.VERSION);
	}

	/**
	 * Replaces the Mojang splash with the client's own.
	 *
	 * <p>Cancelling at the head rather than {@code @Overwrite}ing: the annotation processor
	 * has no obfuscation mapping for this private method, so an overwrite cannot be remapped
	 * for a production environment. Cancelling leaves the vanilla body intact but unreached,
	 * which has the same visible effect and keeps the mixin remappable. The same reasoning
	 * rules out {@code @Shadow}ing any of vanilla's private fields here: this project's custom
	 * remap pipeline does resolve {@code @Shadow} renames against its mapping tables, but
	 * OptiFine's own bytecode transforms run ahead of Mixin's in the launch chain and can leave
	 * Mixin looking at a class shape that no longer matches what the mapping tables describe --
	 * seen firsthand as a "Shadow field ... was not located" crash from a field that genuinely
	 * exists in the untouched jar. Sticking to {@code Minecraft}'s public fields and to
	 * {@code @Inject}'s bytecode-position matching (no field-name lookups at all) sidesteps that
	 * whole class of failure.
	 *
	 * <p>An earlier attempt moved this to {@code createDisplay}'s tail, to shrink the black
	 * window before the splash appears. That is provably too early: showing any
	 * {@code GuiScreen} goes through {@code displayGuiScreen -> setWorldAndResolution -> new
	 * ScaledResolution(this) -> isUnicode() -> mcLanguageManager.isCurrentLocaleUnicode()}, and
	 * {@code mcLanguageManager} is not constructed until later in {@code startGame} -- calling it
	 * here throws an uncaught NPE before the window ever paints anything. This hook point is
	 * the earliest one that actually works: {@code mcLanguageManager} exists by the time
	 * {@code drawSplashScreen} runs.
	 *
	 * <p>The client's own initialization runs here, synchronously: it only touches plain Java
	 * state (mod registration, parsing the bundled server mappings, opening the realtime
	 * socket), so there is no need to run it off-thread the way this used to. What actually
	 * takes time is everything vanilla still has left to do after this method returns --
	 * texture stitching, renderer construction -- which is why the splash is held open rather
	 * than closed here.
	 */
	@Inject(method = "drawSplashScreen", at = @At("HEAD"), cancellable = true)
	private void matcha$drawSplashScreen(TextureManager textureManager, CallbackInfo callback) {
		Minecraft minecraft = (Minecraft) (Object) this;

		try {
			Fonts.load();
		} catch (Exception e) {
			System.err.println("matcha: could not load fonts");
			e.printStackTrace();
		}

		try {
			MatchaClient.initialize();
		} catch (RuntimeException e) {
			System.err.println("matcha: initialization failed: " + e);
			e.printStackTrace();
		}

		MatchaSplashScreen splash = new MatchaSplashScreen();

		minecraft.displayGuiScreen(splash);

		// Left open rather than closed here: the game's own loading -- texture stitching,
		// renderers -- still lies ahead, and the splash is repainted from those steps so it can
		// name them instead of freezing on the last message.
		MatchaSplashScreen.hold(splash);

		// Paints and presents the very first frame immediately: nothing else pumps the display
		// between now and the next reported loading step, so without this the window would sit
		// blank until MixinMinecraftLoading's first hook fires.
		MatchaSplashScreen.repaint();

		callback.cancel();
	}

	/**
	 * Releases the splash once the game is ready to show its first real screen.
	 *
	 * <p>{@code displayGuiScreen} is the first point where everything the splash was covering
	 * has finished. Releasing here rather than fading out: the gap between this point and the
	 * real game loop's first frame (the rest of {@code startGame}'s body, then
	 * {@code runGameLoop}'s own setup) is not covered by any repaint this screen controls, so a
	 * fade animated here cannot smooth over it -- it would finish fading before that gap even
	 * starts. The fade that actually covers the hand-off lives on {@code GuiMainMenu} instead
	 * (see {@code MixinGuiMainMenu}), which fades itself in once the real game loop is reliably
	 * calling its {@code drawScreen} every frame.
	 */
	@Inject(method = "startGame", at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;displayGuiScreen(Lnet/minecraft/client/gui/GuiScreen;)V"))
	private void matcha$closeSplash(CallbackInfo callback) {
		MatchaSplashScreen.release();
	}

	/**
	 * Registers key bindings once the game settings exist. The client itself was built on the
	 * splash thread, which cannot touch OpenGL or the settings object.
	 */
	@Inject(method = "startGame", at = @At("TAIL"))
	private void matcha$afterStartGame(CallbackInfo callback) {
		MatchaClient client = MatchaClient.getInstance();

		if (client != null) {
			client.registerKeyBindings();
		}

		// Fonts are needed by every screen; loading them here covers a failed splash load.
		if (!Fonts.isLoaded()) {
			try {
				Fonts.load();
			} catch (Exception e) {
				System.err.println("matcha: could not load fonts");
				e.printStackTrace();
			}
		}
	}

	/**
	 * Vanilla's {@code getLimitFramerate} hardcodes a 30fps cap whenever there is no world and a
	 * screen is showing -- covering the main menu and every screen reachable from it, including
	 * this client's multiplayer screen -- regardless of the framerate the user picked in video
	 * settings. In-game that branch is not taken since {@code theWorld} is non-null, which is why
	 * the same window never feels capped once a world is loaded. Cancelling here and returning the
	 * user's actual setting removes the menu-only cap without touching the in-game behaviour at
	 * all: {@link Minecraft#isFramerateLimitBelowMax()} and {@code Display.sync} both just call
	 * this method and are unaffected otherwise.
	 */
	@Inject(method = "getLimitFramerate", at = @At("HEAD"), cancellable = true)
	private void matcha$uncapMenuFramerate(CallbackInfoReturnable<Integer> callback) {
		Minecraft minecraft = (Minecraft) (Object) this;

		if (minecraft.theWorld == null && minecraft.currentScreen != null) {
			callback.setReturnValue(minecraft.gameSettings.limitFramerate);
		}
	}

	@Inject(method = "runTick", at = @At("TAIL"))
	private void matcha$tick(CallbackInfo callback) {
		MatchaClient client = MatchaClient.getInstance();

		if (client != null) {
			client.tick();
		}
	}

	@Inject(method = "shutdownMinecraftApplet", at = @At("HEAD"))
	private void matcha$shutdown(CallbackInfo callback) {
		MatchaClient client = MatchaClient.getInstance();

		if (client != null) {
			client.shutdown();
		}
	}
}
