package matchaclient.client.mixin;

import matchaclient.client.MatchaClient;
import matchaclient.client.render.font.Fonts;
import matchaclient.client.mod.hud.HudMod;
import matchaclient.client.render.Scissor;
import matchaclient.client.ui.screen.HudEditorScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiIngame;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;

/** Draws the HUD mods over the game overlay and opens the mod menu on the bound key. */
@Mixin(GuiIngame.class)
public abstract class MixinGuiIngame {
	@Shadow @Final private Minecraft mc;

	@Inject(method = "renderGameOverlay", at = @At("TAIL"))
	private void matcha$renderHud(float partialTicks, CallbackInfo callback) {
		MatchaClient client = MatchaClient.getInstance();

		// Rendering starts before the client finishes initializing on the splash thread.
		if (client == null || !Fonts.isLoaded()) return;

		if (client.getOpenMenuKey().isPressed()) {
			this.mc.displayGuiScreen(new HudEditorScreen());
		}

		// The debug overlay owns the screen; drawing on top of it just makes a mess.
		if (this.mc.gameSettings.showDebugInfo) return;

		// The HUD editor draws its own previews of every element. Rendering the live HUD too
		// would double up, so the overlay steps aside while it is open.
		if (this.mc.currentScreen instanceof HudEditorScreen) return;

		GlStateManager.pushMatrix();
		GlStateManager.enableBlend();

		// The hotbar renders items just before this, and item lighting leaves more behind than
		// GL_LIGHTING: lights 0 and 1 keep their colours, and GL_COLOR_MATERIAL keeps making the
		// current colour track material properties. A textured quad drawn afterwards is then
		// shaded by whatever the held item's model set up -- which tinted the potion icons, and
		// tinted them differently depending on what was in hand. Vanilla's own teardown clears
		// all four, so use it rather than disabling lighting alone.
		RenderHelper.disableStandardItemLighting();
		GlStateManager.color(1f, 1f, 1f, 1f);

		for (HudMod mod : client.getModManager().getHudMods()) {
			if (!mod.isEnabled() || !mod.shouldRender()) continue;

			try {
				mod.renderTransformed();
			} catch (RuntimeException e) {
				// One misbehaving element must not take the whole HUD down with it.
				System.err.println("matcha: " + mod.getId() + " failed to render: " + e);
			}
		}

		// Defensive: an element that threw mid-clip would otherwise leave the game scissored.
		Scissor.reset();

		GlStateManager.disableBlend();
		GlStateManager.popMatrix();
		GlStateManager.color(1f, 1f, 1f, 1f);
	}
}
