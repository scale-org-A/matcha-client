package matchaclient.client.mixin;

import matchaclient.client.MatchaClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.util.IChatComponent;

/** Feeds incoming chat to AutoGG. */
@Mixin(GuiNewChat.class)
public abstract class MixinGuiNewChat {
	/**
	 * Injected here rather than into {@code printChatMessageWithOptionalDeletion}, which is
	 * also called to replace an existing chat line and would hand the same message over twice.
	 */
	@Inject(method = "printChatMessage", at = @At("HEAD"))
	private void matcha$onChat(IChatComponent message, CallbackInfo callback) {
		try {
			MatchaClient client = MatchaClient.getInstance();

			if (client == null) return;

			client.getAutoGg().onChatMessage(message);
		} catch (Throwable e) {
			// Never let a mod fault break chat rendering.
			System.err.println("matcha: autogg failed on a chat message: " + e);
		}
	}
}
