package matchaclient.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiLabel;
import net.minecraft.client.gui.GuiScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(GuiScreen.class)
public interface AccessorGuiScreen {
	@Accessor("width")
	int getWidth();

	@Accessor("height")
	int getHeight();

	@Accessor("buttonList")
	List<GuiButton> getButtonList();

	@Accessor("labelList")
	List<GuiLabel> getLabelList();

	@Accessor("mc")
	Minecraft getMinecraft();
}
