package matchaclient.client.mixin;

import matchaclient.client.MatchaClient;
import matchaclient.client.mod.mods.FreelookMod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.entity.Entity;

/**
 * Points the camera at the freelook angles while it is active.
 *
 * <p>{@code orientCamera} reads the view entity's rotation directly, so the angles are
 * swapped in before it runs and restored immediately after. The player's real rotation is
 * therefore untouched, which is the whole point of freelook.
 */
@Mixin(EntityRenderer.class)
public abstract class MixinEntityRenderer {
	private float matcha$savedYaw;
	private float matcha$savedPitch;
	private float matcha$savedPrevYaw;
	private float matcha$savedPrevPitch;

	private boolean matcha$swapped;

	@Inject(method = "orientCamera", at = @At("HEAD"))
	private void matcha$applyFreelook(float partialTicks, CallbackInfo callback) {
		FreelookMod mod = matcha$mod();

		if (mod == null || !mod.isEnabled() || !mod.isActive()) return;

		Entity view = Minecraft.getMinecraft().getRenderViewEntity();

		if (view == null) return;

		this.matcha$savedYaw = view.rotationYaw;
		this.matcha$savedPitch = view.rotationPitch;
		this.matcha$savedPrevYaw = view.prevRotationYaw;
		this.matcha$savedPrevPitch = view.prevRotationPitch;

		// Setting both current and previous suppresses interpolation, so the camera does not
		// smear between the player's heading and the free one.
		view.rotationYaw = mod.getCameraYaw();
		view.rotationPitch = mod.getCameraPitch();
		view.prevRotationYaw = mod.getCameraYaw();
		view.prevRotationPitch = mod.getCameraPitch();

		this.matcha$swapped = true;
	}

	@Inject(method = "orientCamera", at = @At("RETURN"))
	private void matcha$restoreRotation(float partialTicks, CallbackInfo callback) {
		if (!this.matcha$swapped) return;

		Entity view = Minecraft.getMinecraft().getRenderViewEntity();

		if (view != null) {
			view.rotationYaw = this.matcha$savedYaw;
			view.rotationPitch = this.matcha$savedPitch;
			view.prevRotationYaw = this.matcha$savedPrevYaw;
			view.prevRotationPitch = this.matcha$savedPrevPitch;
		}

		this.matcha$swapped = false;
	}

	private static FreelookMod matcha$mod() {
		MatchaClient client = MatchaClient.getInstance();

		return client == null ? null : client.getFreelook();
	}
}
