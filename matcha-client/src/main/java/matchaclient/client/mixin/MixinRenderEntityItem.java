package matchaclient.client.mixin;

import matchaclient.client.MatchaClient;
import matchaclient.client.mod.mods.ItemPhysicsMod;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderEntityItem;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.entity.item.EntityItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lays dropped items flat on the ground and tumbles them through the air.
 */
@Mixin(RenderEntityItem.class)
public abstract class MixinRenderEntityItem {
	/**
	 * Correct vertical position for an item lying on the ground.
	 *
	 * <p>This accounts for the baked model's ground transform instead of
	 * replacing vanilla's Y translation with zero.</p>
	 */
	@Unique
	private double matcha$transformY;

	/** The item currently being rendered. */
	@Unique
	private EntityItem matcha$item;

	@Inject(
		method = "func_177077_a",
		at = @At("HEAD")
	)
	private void matcha$captureItem(
		EntityItem item,
		double x,
		double y,
		double z,
		float partialTicks,
		IBakedModel model,
		CallbackInfoReturnable<Integer> cir
	) {
		this.matcha$item = item;
		this.matcha$transformY =
			0.05F * model.getItemCameraTransforms().ground.scale.y + y;

		ItemPhysicsMod mod = matcha$mod();

		if (mod == null || !mod.isEnabled()) {
			return;
		}

		if (item.onGround) {
			item.rotationPitch = 90.0F;
			return;
		}

		if (!mod.spinWhileFalling) {
			return;
		}

		double speed =
			Math.abs(item.motionX)
				+ Math.abs(item.motionY)
				+ Math.abs(item.motionZ);

		/*
		 * The old implementation used speed * 0.7 each render call.
		 * spinSpeed acts as a configurable multiplier around that behavior.
		 */
		item.rotationPitch += (float) (speed * 0.7D * mod.spinSpeed);
	}

	@Redirect(
		method = "func_177077_a",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/GlStateManager;translate(FFF)V",
			ordinal = 0
		)
	)
	private void matcha$translate(
		float translateX,
		float translateY,
		float translateZ
	) {
		ItemPhysicsMod mod = matcha$mod();

		if (mod != null && mod.isEnabled() && this.matcha$item != null) {
			GlStateManager.translate(
				translateX,
				(float) this.matcha$transformY,
				translateZ
			);
			return;
		}

		GlStateManager.translate(translateX, translateY, translateZ);
	}

	@Redirect(
		method = "func_177077_a",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/GlStateManager;rotate(FFFF)V"
		)
	)
	private void matcha$rotate(
		float vanillaAngle,
		float vanillaX,
		float vanillaY,
		float vanillaZ
	) {
		ItemPhysicsMod mod = matcha$mod();

		if (mod == null || !mod.isEnabled() || this.matcha$item == null) {
			GlStateManager.rotate(
				vanillaAngle,
				vanillaX,
				vanillaY,
				vanillaZ
			);
			return;
		}

		if (this.matcha$item.onGround) {
			GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F);

			if (mod.randomRotation) {
				GlStateManager.rotate(
					this.matcha$item.hoverStart * 30.0F,
					0.0F,
					0.0F,
					0.25F
				);
			}

			return;
		}

		if (!mod.spinWhileFalling) {
			/*
			 * Keep the item flat while airborne without adding tumble.
			 */
			GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F);
			return;
		}

		float motionX = matcha$clamp((float) this.matcha$item.motionX, -1.0F, 1.0F);
		float motionY = matcha$clamp((float) this.matcha$item.motionY, -1.0F, 1.0F);
		float motionZ = matcha$clamp((float) this.matcha$item.motionZ, -1.0F, 1.0F);

		/*
		 * Avoid an invalid zero-length rotation axis when the item has
		 * effectively stopped moving but has not yet been marked onGround.
		 */
		if (motionX == 0.0F && motionY == 0.0F && motionZ == 0.0F) {
			motionZ = 1.0F;
		}

		GlStateManager.rotate(
			this.matcha$item.rotationPitch,
			motionX,
			motionY,
			motionZ
		);
	}

	@Unique
	private static float matcha$clamp(float value, float min, float max) {
		return Math.max(min, Math.min(max, value));
	}

	@Unique
	private static ItemPhysicsMod matcha$mod() {
		MatchaClient client = MatchaClient.getInstance();
		return client != null ? client.getItemPhysics() : null;
	}
}