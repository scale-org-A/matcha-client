package matchaclient.client.mixin;

import matchaclient.client.render.PresenceBadge;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;

/**
 * Covers the one nametag path {@code MixinRender} cannot reach: a sneaking player's label is
 * drawn entirely inline inside {@code RendererLivingEntity.renderName}'s own sneaking branch,
 * which never calls {@code Render.renderLivingLabel} at all. That inline branch builds an
 * identical billboarded transform and background-quad box to the non-sneaking path, so the same
 * drawing logic ({@link PresenceBadge}) applies unchanged here -- only the injection point
 * differs.
 */
@Mixin(RendererLivingEntity.class)
public abstract class MixinRendererLivingEntity {
	@Inject(method = "renderName",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;popMatrix()V"))
	private void matcha$drawPresenceBadgeSneaking(EntityLivingBase entity, double x, double y, double z,
			CallbackInfo callback) {
		if (!((Entity) entity).isSneaking()) return;

		PresenceBadge.drawIfOnline(entity, ((Entity) entity).getDisplayName().getFormattedText());
	}
}
