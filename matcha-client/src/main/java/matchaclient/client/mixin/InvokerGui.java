package matchaclient.client.mixin;

import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Gui.class)
public interface InvokerGui {
	@Invoker
	void invokeDrawGradientRect(int x, int y, int w, int h, int startColor, int endColor);
}
