package matchaclient.client.mod.mods;

import matchaclient.client.mod.config.Setting;
import matchaclient.client.mod.AbstractMod;
import matchaclient.client.mod.ModCategory;

/**
 * Makes dropped items lie flat on the ground and tumble while airborne.
 *
 * <p>The transform is applied by the {@code RenderEntityItem} mixin, which reads these
 * settings.
 */
public final class ItemPhysicsMod extends AbstractMod {
	@Setting(id = "spin_while_falling", name = "Spin While Falling",
			description = "Tumble items through the air based on their motion", order = 1)
	public boolean spinWhileFalling = true;

	@Setting(id = "spin_speed", name = "Spin Speed", min = 0.1d, max = 3d,
			visibleIf = "spin_while_falling", order = 2)
	public float spinSpeed = 0.7f;

	@Setting(id = "random_rotation", name = "Random Resting Rotation",
			description = "Vary the angle items settle at", order = 3)
	public boolean randomRotation = true;

	public ItemPhysicsMod() {
		super("item_physics", "Item Physics", "Dropped items lie flat on the ground",
				ModCategory.VISUAL);
	}
}
