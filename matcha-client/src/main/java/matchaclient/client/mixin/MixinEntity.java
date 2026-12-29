package matchaclient.client.mixin;

import matchaclient.client.MatchaClient;
import matchaclient.client.mod.mods.FreelookMod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;

/**
 * Diverts mouse turning into the freelook camera.
 *
 * <p>{@code setAngles} is how mouse movement reaches the player each tick. While freelook is
 * active the call is cancelled for the local player and the same delta is applied to the free
 * camera instead, so the body stays put.
 */
@Mixin(Entity.class)
public abstract class MixinEntity {
	@Inject(method = "setAngles", at = @At("HEAD"), cancellable = true)
	private void matcha$divertToFreelook(float deltaYaw, float deltaPitch, CallbackInfo callback) {
		FreelookMod mod = matcha$mod();

		if (mod == null || !mod.isEnabled() || !mod.isActive()) return;

		// Only the player being controlled should be affected.
		if ((Object) this != Minecraft.getMinecraft().thePlayer) return;

		// Vanilla scales the raw deltas this way before applying them.
		if (mod.applyMouseInput(deltaYaw * 0.15f, deltaPitch * 0.15f)) {
			callback.cancel();
		}
	}

	private static FreelookMod matcha$mod() {
		MatchaClient client = MatchaClient.getInstance();

		return client == null ? null : client.getFreelook();
	}
}
