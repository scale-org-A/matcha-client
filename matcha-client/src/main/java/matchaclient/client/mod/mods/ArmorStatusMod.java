package matchaclient.client.mod.mods;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

import matchaclient.client.mod.config.Setting;
import matchaclient.client.render.font.Fonts;
import matchaclient.client.render.font.MatchaFontRenderer;
import matchaclient.client.mod.hud.HudMod;
import matchaclient.client.render.MatchaColor;
import org.lwjgl.opengl.GL11;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

/**
 * Shows equipped armour and its remaining durability.
 *
 * <p>Vanilla stores armour boots-first; it is listed helmet-first here so it reads the way it
 * is worn.
 */
public final class ArmorStatusMod extends HudMod {
	private static final int ICON_SIZE = 16;

	@Setting(id = "show_held_item", name = "Show Held Item", order = 1)
	public boolean showHeldItem = true;

	@Setting(id = "show_durability", name = "Show Durability", order = 2)
	public boolean showDurability = true;

	@Setting(id = "show_max_durability", name = "Show Maximum Durability",
			visibleIf = "show_durability", order = 3)
	public boolean showMaxDurability = false;

	@Setting(id = "show_percentage", name = "Show As Percentage",
			visibleIf = "show_durability", order = 4)
	public boolean showPercentage = false;

	@Setting(id = "hide_unbreakable", name = "Hide Text For Unbreakable", order = 5)
	public boolean hideUnbreakable = true;

	@Setting(id = "row_gap", name = "Row Gap", min = 0d, max = 12d, order = 6)
	public float rowGap = 2f;

	@Setting(id = "text_gap", name = "Icon Text Gap", min = 0d, max = 12d, order = 7)
	public float textGap = 4f;

	@Setting(id = "color_by_durability", name = "Color By Durability", order = 8)
	public boolean colorByDurability = true;

	@Setting(id = "text_color", name = "Text Color", visibleIf = "color_by_durability", order = 9)
	public Color textColor = Color.WHITE;

	public ArmorStatusMod() {
		super("armor_status", "Armor Status", "Shows your armour and its durability", 0.9d, 0.4d);
	}

	@Override
	public void render() {
		EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;

		if (player == null) return;

		draw(collectStacks(player));
	}

	/** Draws placeholder gear so the element can be positioned with an empty inventory. */
	public void renderEditorPreview() {
		draw(samplePreviewStacks());
	}

	/** The placeholder gear shown in the editor, shared with the preview's measurement. */
	private List<ItemStack> samplePreviewStacks() {
		List<ItemStack> sample = new ArrayList<>();

		sample.add(new ItemStack(Items.diamond_helmet));
		sample.add(new ItemStack(Items.diamond_chestplate));
		sample.add(new ItemStack(Items.diamond_leggings));
		sample.add(new ItemStack(Items.diamond_boots));
		sample.add(new ItemStack(Items.diamond_sword));

		return sample;
	}

	private List<ItemStack> collectStacks(EntityPlayerSP player) {
		List<ItemStack> stacks = new ArrayList<>(5);
		ItemStack[] armor = player.inventory.armorInventory;

		// armorInventory runs boots to helmet, so walk it backwards.
		for (int slot = armor.length - 1; slot >= 0; slot--) {
			if (armor[slot] != null) {
				stacks.add(armor[slot]);
			}
		}

		if (this.showHeldItem) {
			ItemStack held = player.inventory.getCurrentItem();

			if (held != null) {
				stacks.add(held);
			}
		}

		return stacks;
	}

	/**
	 * Sizes the list from the gear the player is actually wearing, so equipping a piece or a
	 * durability figure gaining a digit does not shift an anchored element for a frame.
	 */
	@Override
	protected void measure() {
		EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;

		sizeFor(player == null ? java.util.Collections.<ItemStack>emptyList() : collectStacks(player));
	}

	/** The editor previews sample gear, so it must be measured against that instead. */
	@Override
	public void measureEditorPreviewNow() {
		sizeFor(samplePreviewStacks());
		syncExtent();
	}

	/**
	 * Computes the extent for a set of rows without drawing them. Shared with {@link #draw} so
	 * the predicted and drawn sizes cannot drift apart.
	 */
	private void sizeFor(List<ItemStack> stacks) {
		if (stacks.isEmpty()) {
			this.width = 0f;
			this.height = 0f;

			return;
		}

		MatchaFontRenderer font = Fonts.medium;
		float widest = 0f;

		for (ItemStack stack : stacks) {
			String label = labelFor(stack);
			float labelWidth = font == null || label.isEmpty() ? 0f : font.getStringWidth(label);

			widest = Math.max(widest, ICON_SIZE + this.textGap + labelWidth);
		}

		this.width = widest;
		this.height = Math.max(0f, stacks.size() * (rowHeight() + this.rowGap) - this.rowGap);
	}

	/** Height of one row: the icon, or the label if the font is taller. */
	private float rowHeight() {
		MatchaFontRenderer font = Fonts.medium;

		return Math.max(ICON_SIZE, font == null ? ICON_SIZE : font.getFontHeight());
	}

	private void draw(List<ItemStack> stacks) {
		sizeFor(stacks);

		if (stacks.isEmpty()) return;

		MatchaFontRenderer font = Fonts.medium;
		float rowHeight = rowHeight();
		float y = 0f;

		for (ItemStack stack : stacks) {
			String label = labelFor(stack);

			drawItem(stack, y, rowHeight);

			if (font != null && !label.isEmpty()) {
				font.drawString(label, ICON_SIZE + this.textGap,
						y + (rowHeight - font.getFontHeight()) / 2f, colorFor(stack));
			}

			y += rowHeight + this.rowGap;
		}
	}

	/**
	 * Draws the item icon. Item rendering leaves lighting and depth state changed, so it is
	 * bracketed to keep the rest of the HUD unaffected.
	 */
	private void drawItem(ItemStack stack, float y, float rowHeight) {
		GlStateManager.pushMatrix();

		// Item rendering assumes stock GUI state. Surrounding shape and text drawing leaves
		// texturing, blending and the shade model altered, so reset them first.
		GlStateManager.enableTexture2D();
		GlStateManager.shadeModel(GL11.GL_FLAT);
		GlStateManager.color(1f, 1f, 1f, 1f);

		GlStateManager.enableDepth();
		RenderHelper.enableGUIStandardItemLighting();

		Minecraft.getMinecraft().getRenderItem()
				.renderItemAndEffectIntoGUI(stack, 0, (int) (y + (rowHeight - ICON_SIZE) / 2f));

		RenderHelper.disableStandardItemLighting();
		GlStateManager.disableDepth();
		GlStateManager.popMatrix();
		GlStateManager.color(1f, 1f, 1f, 1f);
	}

	private String labelFor(ItemStack stack) {
		if (!this.showDurability) return "";

		if (!stack.isItemStackDamageable()) {
			return this.hideUnbreakable ? "" : "∞";
		}

		int remaining = stack.getMaxDamage() - stack.getItemDamage();

		if (this.showPercentage) {
			int percent = Math.round(remaining * 100f / stack.getMaxDamage());

			return percent + "%";
		}

		return this.showMaxDurability ? remaining + "/" + stack.getMaxDamage() : String.valueOf(remaining);
	}

	/** Green through red as durability falls, when enabled. */
	private MatchaColor colorFor(ItemStack stack) {
		if (!this.colorByDurability || !stack.isItemStackDamageable()) {
			return MatchaColor.of(this.textColor);
		}

		float fraction = (stack.getMaxDamage() - stack.getItemDamage()) / (float) stack.getMaxDamage();

		if (fraction > 0.5f) return MatchaColor.rgb(126, 217, 87);
		if (fraction > 0.25f) return MatchaColor.rgb(240, 196, 76);

		return MatchaColor.rgb(224, 87, 74);
	}
}
