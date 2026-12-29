package matchaclient.client.mixin;

import net.minecraft.client.gui.GuiMainMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GuiMainMenu.class)
public interface InvokerGuiMainMenu {
	@Invoker
	void invokeRenderSkybox(int mouseX, int mouseY, float partialTicks);
}
