package matchaclient.client.mod.mods;

import matchaclient.client.mod.config.Setting;
import matchaclient.client.mod.hud.TextHudMod;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MathHelper;

/** Shows the player's coordinates and, optionally, the direction they face. */
public final class PositionMod extends TextHudMod {
	@Setting(id = "show_facing", name = "Show Facing", order = 1)
	public boolean showFacing = true;

	@Setting(id = "decimals", name = "Decimal Places", min = 0d, max = 3d, order = 2)
	public int decimals = 0;

	public PositionMod() {
		super("position", "Position", "Shows your coordinates", 0.01d, 0.11d);
	}

	@Override
	protected String getText() {
		Entity view = Minecraft.getMinecraft().getRenderViewEntity();

		if (view == null) return null;

		String coordinates = String.format("%s %s %s",
				format(view.posX), format(view.posY), format(view.posZ));

		if (!this.showFacing) return coordinates;

		return coordinates + " " + facingOf(view);
	}

	private String format(double value) {
		if (this.decimals <= 0) {
			return String.valueOf(MathHelper.floor_double(value));
		}

		return String.format("%." + this.decimals + "f", value);
	}

	/** Compass direction plus the axis sign, which is what players actually navigate by. */
	private String facingOf(Entity view) {
		EnumFacing facing = EnumFacing.fromAngle(view.rotationYaw);

		switch (facing) {
			case NORTH:
				return "N (-Z)";
			case SOUTH:
				return "S (+Z)";
			case WEST:
				return "W (-X)";
			case EAST:
				return "E (+X)";
			default:
				return facing.getName();
		}
	}

	@Override
	protected String getEditorText() {
		return "0 64 0 N (-Z)";
	}
}
