package matchaclient.client.mixin;

import matchaclient.client.ui.screen.MatchaMultiplayerScreen;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;

/**
 * Redirects the pause menu's "Disconnect" button (id 1, off a live server) to the client's own
 * multiplayer screen instead of vanilla's.
 *
 * <p>{@code GuiIngameMenu#actionPerformed} hardcodes {@code new GuiMultiplayer(new GuiMainMenu())}
 * for that branch, which is also why disconnecting always landed back on the vanilla screen no
 * matter which multiplayer screen the player actually came from -- nothing else in the client
 * opens vanilla's {@code GuiMultiplayer} to begin with. Injected before vanilla's own
 * {@code displayGuiScreen} call for that id and cancelled, rather than overwritten outright: the
 * button also covers leaving an integrated server or a Realms world, and duplicating that whole
 * branch here would drift from vanilla's own handling of those two cases over time.
 */
@Mixin(GuiIngameMenu.class)
public abstract class MixinGuiIngameMenu extends GuiScreen {
	private static final int ID_LEAVE = 1;

	@Inject(method = "actionPerformed", at = @At("HEAD"), cancellable = true)
	private void matcha$redirectDisconnect(GuiButton button, CallbackInfo callback) {
		if (button.id != ID_LEAVE) return;
		if (this.mc.isIntegratedServerRunning() || this.mc.isConnectedToRealms()) return;

		button.enabled = false;
		this.mc.theWorld.sendQuittingDisconnectingPacket();
		this.mc.loadWorld(null);
		this.mc.displayGuiScreen(new MatchaMultiplayerScreen(new GuiMainMenu()));

		callback.cancel();
	}
}
