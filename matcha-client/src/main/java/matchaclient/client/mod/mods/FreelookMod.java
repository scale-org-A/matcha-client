package matchaclient.client.mod.mods;

import matchaclient.client.mod.config.Setting;
import matchaclient.client.mod.AbstractMod;
import matchaclient.client.mod.ModCategory;
import matchaclient.client.mod.ModManager;
import lombok.Getter;
import org.lwjgl.input.Keyboard;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;

import java.util.Collection;
import java.util.Collections;

/**
 * Look around without turning the player.
 *
 * <p>While the key is held the camera switches to third person and mouse movement steers a
 * separate pair of angles; the player's own rotation is restored on release. The
 * {@code EntityRenderer} mixin reads {@link #getCameraYaw()} and {@link #getCameraPitch()}
 * when {@link #isActive()} is set.
 */
public final class FreelookMod extends AbstractMod {
	@Setting(id = "toggle_mode", name = "Toggle Mode",
			description = "Press once to start, again to stop, instead of holding", order = 1)
	public boolean toggleMode = false;

	@Setting(id = "sensitivity", name = "Sensitivity", min = 0.1d, max = 3d, order = 2)
	public float sensitivity = 1f;

	@Setting(id = "invert_y", name = "Invert Vertical", order = 3)
	public boolean invertY = false;

	@Setting(id = "return_to_front", name = "Return Camera On Release",
			description = "Restore the previous camera mode when freelook ends", order = 4)
	public boolean returnToFront = true;

	private final KeyBinding keyBinding =
			new KeyBinding("Freelook", Keyboard.KEY_LMENU, ModManager.KEY_CATEGORY);

	@Getter private boolean active;
	@Getter private float cameraYaw;
	@Getter private float cameraPitch;

	/** Camera mode and player angles captured when freelook started. */
	private int previousPerspective;
	private boolean wasKeyDown;

	public FreelookMod() {
		super("freelook", "Freelook", "Look around without turning", ModCategory.GAMEPLAY);
	}

	@Override
	public Collection<KeyBinding> getKeyBindings() {
		return Collections.singletonList(this.keyBinding);
	}

	@Override
	public void onTick() {
		Minecraft minecraft = Minecraft.getMinecraft();

		if (minecraft.thePlayer == null || minecraft.currentScreen != null) {
			if (this.active) stop();

			return;
		}

		boolean keyDown = Keyboard.isKeyDown(this.keyBinding.getKeyCode());

		if (this.toggleMode) {
			// Act on the press edge only, so holding does not flicker the state.
			if (keyDown && !this.wasKeyDown) {
				if (this.active) {
					stop();
				} else {
					start();
				}
			}
		} else {
			if (keyDown && !this.active) {
				start();
			} else if (!keyDown && this.active) {
				stop();
			}
		}

		this.wasKeyDown = keyDown;
	}

	private void start() {
		Minecraft minecraft = Minecraft.getMinecraft();

		if (minecraft.thePlayer == null) return;

		this.previousPerspective = minecraft.gameSettings.thirdPersonView;

		// Seed the free camera at the player's current view so it does not snap on entry.
		this.cameraYaw = minecraft.thePlayer.rotationYaw;
		this.cameraPitch = minecraft.thePlayer.rotationPitch;

		minecraft.gameSettings.thirdPersonView = 1;
		this.active = true;
	}

	private void stop() {
		if (!this.active) return;

		this.active = false;

		Minecraft minecraft = Minecraft.getMinecraft();

		if (this.returnToFront && minecraft.gameSettings != null) {
			minecraft.gameSettings.thirdPersonView = this.previousPerspective;
		}
	}

	@Override
	protected void onDisable() {
		stop();
	}

	/**
	 * Applies mouse movement to the free camera instead of the player.
	 *
	 * <p>Called from the mouse-input mixin, which suppresses the vanilla turn while active.
	 *
	 * @return true when the movement was consumed
	 */
	public boolean applyMouseInput(float deltaYaw, float deltaPitch) {
		if (!this.active) return false;

		this.cameraYaw += deltaYaw * this.sensitivity;
		this.cameraPitch += (this.invertY ? -deltaPitch : deltaPitch) * this.sensitivity;

		// Match vanilla's pitch clamp so the camera cannot roll over the top.
		if (this.cameraPitch > 90f) this.cameraPitch = 90f;
		if (this.cameraPitch < -90f) this.cameraPitch = -90f;

		return true;
	}
}
