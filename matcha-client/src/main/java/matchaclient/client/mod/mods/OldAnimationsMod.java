package matchaclient.client.mod.mods;

import matchaclient.client.mod.config.Setting;
import matchaclient.client.mod.AbstractMod;
import matchaclient.client.mod.ModCategory;

/**
 * Restores 1.7-style first-person item animations.
 *
 * <p>The behaviour lives in the {@code ItemRenderer} mixin; this mod holds the toggles it
 * reads.
 */
public final class OldAnimationsMod extends AbstractMod {
	@Setting(id = "swing_while_using", name = "1.7 Swing While Using",
			description = "Keep swinging while an item is in use", order = 1)
	public boolean swingWhileUsing = true;

	@Setting(id = "old_eating", name = "1.7 Eating", order = 2)
	public boolean oldEating = true;

	@Setting(id = "old_drinking", name = "1.7 Drinking", order = 3)
	public boolean oldDrinking = true;

	@Setting(id = "old_blocking", name = "1.7 Blocking", order = 4)
	public boolean oldBlocking = true;

	@Setting(id = "old_bow", name = "1.7 Bow", order = 5)
	public boolean oldBow = true;

	public OldAnimationsMod() {
		super("old_animations", "Old Animations", "Restores 1.7 item animations", ModCategory.VISUAL);
	}
}
