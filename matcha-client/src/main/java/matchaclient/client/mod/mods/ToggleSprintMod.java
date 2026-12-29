package matchaclient.client.mod.mods;

import matchaclient.client.mod.config.Setting;
import matchaclient.client.mod.hud.TextHudMod;
import org.lwjgl.input.Keyboard;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;

/**
 * Keeps the sprint key held so the player does not have to.
 *
 * <p>Tapping the sprint key flips the toggle. While it is on the key binding is forced down,
 * except when the player is too hungry to sprint, where holding it would be pointless.
 */
public final class ToggleSprintMod extends TextHudMod {
	/** Vanilla stops sprinting at or below this food level. */
	private static final int HUNGER_THRESHOLD = 6;

	@Setting(id = "prefix", name = "Prefix", order = 1)
	public String prefix = "Sprint ";

	@Setting(id = "on_text", name = "On Text", order = 2)
	public String onText = "[Toggled]";

	@Setting(id = "off_text", name = "Off Text", order = 3)
	public String offText = "[Off]";

	@Setting(id = "held_text", name = "Key Held Text", order = 4)
	public String heldText = "[Held]";

	@Setting(id = "hungry_text", name = "Too Hungry Text", order = 5)
	public String hungryText = "[Hungry]";

	@Setting(id = "hide_when_off", name = "Hide When Off", order = 6)
	public boolean hideWhenOff = false;

	private boolean toggled;

	public ToggleSprintMod() {
		super("toggle_sprint", "Toggle Sprint", "Sprints without holding the key", 0.01d, 0.9d);
	}

	@Override
	public void onTick() {
		Minecraft minecraft = Minecraft.getMinecraft();

		if (minecraft.thePlayer == null) return;

		KeyBinding sprintKey = minecraft.gameSettings.keyBindSprint;

		// isPressed() consumes one queued press, so this fires once per tap.
		if (sprintKey.isPressed()) {
			this.toggled = !this.toggled;
		}

		boolean shouldHold = this.toggled && !isTooHungry();

		// Only force the binding while toggled; otherwise leave the real key state alone so
		// normal sprinting still works.
		if (shouldHold) {
			KeyBinding.setKeyBindState(sprintKey.getKeyCode(), true);
		} else if (this.toggled) {
			KeyBinding.setKeyBindState(sprintKey.getKeyCode(), false);
		}
	}

	@Override
	protected void onDisable() {
		// Release the key we were holding, or the player keeps sprinting after switching off.
		Minecraft minecraft = Minecraft.getMinecraft();

		if (minecraft.gameSettings != null) {
			KeyBinding.setKeyBindState(minecraft.gameSettings.keyBindSprint.getKeyCode(), false);
		}

		this.toggled = false;
	}

	private boolean isTooHungry() {
		Minecraft minecraft = Minecraft.getMinecraft();

		if (minecraft.thePlayer == null) return false;
		if (!minecraft.playerController.getCurrentGameType().isSurvivalOrAdventure()) return false;

		return minecraft.thePlayer.getFoodStats().getFoodLevel() <= HUNGER_THRESHOLD;
	}

	@Override
	protected String getText() {
		Minecraft minecraft = Minecraft.getMinecraft();

		if (minecraft.gameSettings == null) return null;

		String state;

		if (this.toggled && isTooHungry()) {
			state = this.hungryText;
		} else if (Keyboard.isKeyDown(minecraft.gameSettings.keyBindSprint.getKeyCode())) {
			state = this.heldText;
		} else if (this.toggled) {
			state = this.onText;
		} else {
			if (this.hideWhenOff) return null;

			state = this.offText;
		}

		return this.prefix + state;
	}

	@Override
	protected String getEditorText() {
		return this.prefix + this.onText;
	}
}
