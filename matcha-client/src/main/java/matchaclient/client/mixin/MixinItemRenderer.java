package matchaclient.client.mixin;

import matchaclient.client.MatchaClient;
import matchaclient.client.mod.mods.OldAnimationsMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.item.EnumAction;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Restores the 1.7 first-person swing while an item is being used.
 *
 * <p>Minecraft 1.8 passes zero as the swing progress to
 * {@code transformFirstPersonItem} while an item is in use. This redirect
 * replaces that zero with the player's actual swing progress when the
 * relevant old-animation option is enabled.</p>
 */
@Mixin(ItemRenderer.class)
public abstract class MixinItemRenderer {
	@Shadow
	@Final
	private Minecraft mc;

	@Shadow
	private ItemStack itemToRender;

	@Shadow
	protected abstract void transformFirstPersonItem(
		float equipProgress,
		float swingProgress
	);

	@Unique
	private float matcha$partialTicks;

	@Inject(
		method = "renderItemInFirstPerson",
		at = @At("HEAD")
	)
	private void matcha$capturePartialTicks(
		float partialTicks,
		CallbackInfo ci
	) {
		this.matcha$partialTicks = partialTicks;
	}

	@Redirect(
		method = "renderItemInFirstPerson",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/ItemRenderer;"
				+ "transformFirstPersonItem(FF)V"
		)
	)
	private void matcha$restoreSwingWhileUsing(
		ItemRenderer instance,
		float equipProgress,
		float vanillaSwingProgress
	) {
		this.transformFirstPersonItem(
			equipProgress,
			this.matcha$getSwingProgress(vanillaSwingProgress)
		);
	}

	@Unique
	private float matcha$getSwingProgress(float vanillaSwingProgress) {
		OldAnimationsMod mod = matcha$getOldAnimationsMod();

		if (mod == null || !mod.isEnabled()) {
			return vanillaSwingProgress;
		}

		/*
		 * The normal, non-use branch already passes the actual swing progress.
		 * Only replace the zero passed by an active item-use branch.
		 */
		if (vanillaSwingProgress != 0.0F) {
			return vanillaSwingProgress;
		}

		if (this.mc.thePlayer == null || this.itemToRender == null) {
			return vanillaSwingProgress;
		}

		if (this.mc.thePlayer.getItemInUseCount() <= 0) {
			return vanillaSwingProgress;
		}

		EnumAction action = this.itemToRender.getItemUseAction();

		if (!matcha$isEnabledForAction(mod, action)) {
			return vanillaSwingProgress;
		}

		return this.mc.thePlayer.getSwingProgress(this.matcha$partialTicks);
	}

	@Unique
	private static boolean matcha$isEnabledForAction(
		OldAnimationsMod mod,
		EnumAction action
	) {
		switch (action) {
			case EAT:
				return mod.oldEating;

			case DRINK:
				return mod.oldDrinking;

			case BLOCK:
				return mod.oldBlocking;

			case BOW:
				return mod.oldBow;

			default:
				return false;
		}
	}

	@Unique
	private static OldAnimationsMod matcha$getOldAnimationsMod() {
		MatchaClient client = MatchaClient.getInstance();
		return client != null ? client.getOldAnimations() : null;
	}
}