package matchaclient.client.mixin;

import matchaclient.client.render.PresenceBadge;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;

/**
 * Draws a small Matcha badge next to a player's nametag when they are also online with Matcha
 * Client -- covers standing/walking players, whose label draws through this method. See
 * {@code MixinRendererLivingEntity} for the sneaking-player case, and
 * {@link PresenceBadge} for the shared drawing logic and why it lives outside either mixin.
 */
@Mixin(Render.class)
public abstract class MixinRender {
	@Inject(method = "renderLivingLabel",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;popMatrix()V"))
	private void matcha$drawPresenceBadge(Entity entity, String text, double x, double y, double z,
			int maxDistance, CallbackInfo callback) {
		PresenceBadge.drawIfOnline(entity, text);
	}
}
