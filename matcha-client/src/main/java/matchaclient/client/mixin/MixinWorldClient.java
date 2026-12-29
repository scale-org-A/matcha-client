package matchaclient.client.mixin;

import matchaclient.client.MatchaClient;
import matchaclient.client.mod.mods.MatchaTagMod;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;

/**
 * Drives {@link MatchaTagMod}'s presence cache off the world's own player list, rather than
 * polling it: a presence check starts the instant a player entity is actually added to the
 * world, and the cached entry is dropped the instant they are removed.
 */
@Mixin(WorldClient.class)
public abstract class MixinWorldClient {
	@Inject(method = "spawnEntityInWorld", at = @At("RETURN"), cancellable = false)
	private void matcha$onEntitySpawned(Entity entity, CallbackInfoReturnable<Boolean> callback) {
		if (!(entity instanceof EntityPlayer)) return;

		MatchaClient client = MatchaClient.getInstance();

		if (client != null) {
			client.getMatchaTag().checkPresence(entity.getUniqueID());
		}
	}

	@Inject(method = "removeEntity", at = @At("HEAD"))
	private void matcha$onEntityRemoved(Entity entity, CallbackInfo callback) {
		if (!(entity instanceof EntityPlayer)) return;

		MatchaClient client = MatchaClient.getInstance();

		if (client != null) {
			client.getMatchaTag().forget(entity.getUniqueID());
		}
	}
}
