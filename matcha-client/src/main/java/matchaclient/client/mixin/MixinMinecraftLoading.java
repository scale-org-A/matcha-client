package matchaclient.client.mixin;

import matchaclient.client.render.splash.LoadingProgress;
import matchaclient.client.ui.screen.MatchaSplashScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;

/**
 * Reports what the game is doing during startup, so the splash screen can name each step
 * rather than sitting on one message while the longest part of loading happens.
 *
 * <p>The steps are the expensive ones that follow the splash: sound and skin setup, stitching
 * the block and item texture atlas, and building the renderers. Injecting before each call
 * means the message describes work that is about to happen, not work already done.
 *
 * <p>Vanilla's one startup {@code refreshResources} is deliberately not reported: it runs
 * before the splash exists, so the message would never be seen, and the method's other callers
 * are all in-game resource pack and language changes.
 */
@Mixin(Minecraft.class)
public abstract class MixinMinecraftLoading {
	@Inject(
			method = "startGame",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;initStream()V"))
	private void matcha$beforeStream(CallbackInfo callback) {
		matcha$report("Starting sound and skins", 0.86f);
	}

	@Inject(
			method = "startGame",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/renderer/texture/TextureManager;loadTickableTexture(Lnet/minecraft/util/ResourceLocation;Lnet/minecraft/client/renderer/texture/ITickableTextureObject;)Z"))
	private void matcha$beforeTextures(CallbackInfo callback) {
		matcha$report("Stitching textures", 0.92f);
	}

	@Inject(
			method = "startGame",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/renderer/entity/RenderManager;<init>(Lnet/minecraft/client/renderer/texture/TextureManager;Lnet/minecraft/client/renderer/entity/RenderItem;)V"))
	private void matcha$beforeRenderers(CallbackInfo callback) {
		matcha$report("Building renderers", 0.96f);
	}

	/**
	 * Records the step and repaints the splash, so the new message is actually seen: these
	 * steps all run on the render thread, which would otherwise not paint until they finish.
	 */
	private static void matcha$report(String status, float progress) {
		LoadingProgress.set(status, progress);
		MatchaSplashScreen.repaint();
	}
}
