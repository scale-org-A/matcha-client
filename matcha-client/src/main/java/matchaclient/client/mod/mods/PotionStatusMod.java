package matchaclient.client.mod.mods;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import matchaclient.client.mod.config.Setting;
import matchaclient.client.render.font.Fonts;
import matchaclient.client.render.font.MatchaFontRenderer;
import matchaclient.client.mod.hud.HudMod;
import matchaclient.client.render.MatchaColor;
import org.lwjgl.opengl.GL11;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.ResourceLocation;

/** Lists active potion effects with their icons and remaining time. */
public final class PotionStatusMod extends HudMod {
	private static final ResourceLocation INVENTORY_TEXTURE =
			new ResourceLocation("textures/gui/container/inventory.png");

	private static final int ICON_SIZE = 18;

	/** Reused rather than constructed per frame; only its blit helper is needed. */
	private static final Gui BLITTER = new Gui();

	@Setting(id = "show_icons", name = "Show Icons", order = 1)
	public boolean showIcons = true;

	@Setting(id = "show_duration", name = "Show Duration", order = 2)
	public boolean showDuration = true;

	@Setting(id = "row_gap", name = "Row Gap", min = 0d, max = 12d, order = 3)
	public float rowGap = 2f;

	@Setting(id = "text_gap", name = "Icon Text Gap", min = 0d, max = 12d, order = 4)
	public float textGap = 3f;

	@Setting(id = "warn_when_short", name = "Warn When Expiring",
			description = "Colour the timer red in the final seconds", order = 5)
	public boolean warnWhenShort = true;

	@Setting(id = "warn_seconds", name = "Warn Below (seconds)", min = 3d, max = 60d,
			visibleIf = "warn_when_short", order = 6)
	public int warnSeconds = 10;

	@Setting(id = "text_color", name = "Text Color", order = 7)
	public Color textColor = Color.WHITE;

	@Setting(id = "duration_color", name = "Duration Color", order = 8)
	public Color durationColor = new Color(190, 190, 190);

	public PotionStatusMod() {
		super("potion_status", "Potion Status", "Lists your active potion effects", 0.9d, 0.1d);
	}

	@Override
	public void render() {
		EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;

		if (player == null) return;

		draw(new ArrayList<>(player.getActivePotionEffects()));
	}

	/** Shows a sample effect so the element can be positioned without drinking a potion. */
	public void renderEditorPreview() {
		draw(samplePreviewEffects());
	}

	/** The sample effects shown in the editor, shared with the preview's measurement. */
	private List<PotionEffect> samplePreviewEffects() {
		List<PotionEffect> sample = new ArrayList<>();

		sample.add(new PotionEffect(Potion.moveSpeed.getId(), 600, 1));
		sample.add(new PotionEffect(Potion.digSpeed.getId(), 120, 0));

		return sample;
	}

	/**
	 * Sizes the list from the effects currently active, so an effect expiring or a countdown
	 * losing a digit does not shift an anchored element for a frame.
	 */
	@Override
	protected void measure() {
		EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;

		sizeFor(player == null
				? java.util.Collections.<PotionEffect>emptyList()
				: new ArrayList<>(player.getActivePotionEffects()));
	}

	/** The editor previews sample effects, so it must be measured against those instead. */
	@Override
	public void measureEditorPreviewNow() {
		sizeFor(samplePreviewEffects());
		syncExtent();
	}

	/**
	 * Computes the extent for a set of effects without drawing them. Shared with {@link #draw},
	 * so the predicted and drawn sizes cannot drift apart -- including skipping the same unknown
	 * potions, which would otherwise leave the two disagreeing on the row count.
	 */
	private void sizeFor(Collection<PotionEffect> effects) {
		MatchaFontRenderer font = Fonts.medium;

		if (effects.isEmpty() || font == null) {
			this.width = 0f;
			this.height = 0f;

			return;
		}

		float iconOffset = this.showIcons ? ICON_SIZE + this.textGap : 0f;
		float widest = 0f;
		int rows = 0;

		for (PotionEffect effect : effects) {
			Potion potion = Potion.potionTypes[effect.getPotionID()];

			if (potion == null) continue;

			float rowWidth = iconOffset + font.getStringWidth(nameOf(potion, effect));

			if (this.showDuration) {
				String duration = formatDuration(effect);

				if (!duration.isEmpty()) {
					rowWidth += this.textGap + font.getStringWidth(duration);
				}
			}

			widest = Math.max(widest, rowWidth);
			rows++;
		}

		this.width = widest;
		this.height = Math.max(0f, rows * (rowHeight() + this.rowGap) - this.rowGap);
	}

	/** Height of one row: the icon if shown, or the text if it is taller. */
	private float rowHeight() {
		MatchaFontRenderer font = Fonts.medium;

		return Math.max(this.showIcons ? ICON_SIZE : 0f, font == null ? 0f : font.getFontHeight());
	}

	private void draw(Collection<PotionEffect> effects) {
		sizeFor(effects);

		MatchaFontRenderer font = Fonts.medium;

		if (effects.isEmpty() || font == null) return;

		float rowHeight = rowHeight();
		float iconOffset = this.showIcons ? ICON_SIZE + this.textGap : 0f;
		float y = 0f;

		for (PotionEffect effect : effects) {
			Potion potion = Potion.potionTypes[effect.getPotionID()];

			if (potion == null) continue;

			if (this.showIcons) {
				drawIcon(potion, y, rowHeight);
			}

			String name = nameOf(potion, effect);
			String duration = this.showDuration ? formatDuration(effect) : "";

			float textY = y + (rowHeight - font.getFontHeight()) / 2f;

			font.drawString(name, iconOffset, textY, MatchaColor.of(this.textColor));

			if (!duration.isEmpty()) {
				font.drawString(duration, iconOffset + font.getStringWidth(name) + this.textGap,
						textY, durationColorFor(effect));
			}

			y += rowHeight + this.rowGap;
		}
	}

	private void drawIcon(Potion potion, float y, float rowHeight) {
		if (!potion.hasStatusIcon()) return;

		// The blit inherits whatever state the surrounding UI drawing left behind. Text and
		// shape rendering turn texturing and blending on and off and switch the shade model,
		// so all three are restored here or the icon comes out untextured, tinted, or with
		// the previous vertex colours smeared across it.
		GlStateManager.enableTexture2D();
		GlStateManager.enableBlend();
		GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
		GlStateManager.shadeModel(GL11.GL_FLAT);

		// Vanilla's blit uses POSITION_TEX, which carries no per-vertex colour, so the icon is
		// multiplied by whatever colour GL currently holds. Left over from an earlier shape it
		// tints the whole icon -- white here means the texture comes through unmodified.
		GlStateManager.color(1f, 1f, 1f, 1f);

		Minecraft.getMinecraft().getTextureManager().bindTexture(INVENTORY_TEXTURE);

		int index = potion.getStatusIconIndex();

		// The icon sheet starts at y=198 in the inventory texture, eight icons per row.
		BLITTER.drawTexturedModalRect(0f, y + (rowHeight - ICON_SIZE) / 2f,
				index % 8 * ICON_SIZE, 198 + index / 8 * ICON_SIZE, ICON_SIZE, ICON_SIZE);

		GlStateManager.disableBlend();
	}

	private String nameOf(Potion potion, PotionEffect effect) {
		String name = I18n.format(potion.getName());
		int amplifier = effect.getAmplifier();

		if (amplifier <= 0) return name;

		if (amplifier < 4) {
			return name + " " + I18n.format("enchantment.level." + (amplifier + 1));
		}

		return name + " " + (amplifier + 1);
	}

	private String formatDuration(PotionEffect effect) {
		if (effect.getIsPotionDurationMax()) return "**:**";

		int totalSeconds = effect.getDuration() / 20;
		int minutes = totalSeconds / 60;
		int seconds = totalSeconds % 60;

		return String.format("%d:%02d", minutes, seconds);
	}

	private MatchaColor durationColorFor(PotionEffect effect) {
		if (this.warnWhenShort && !effect.getIsPotionDurationMax()
				&& effect.getDuration() / 20 <= this.warnSeconds) {
			return MatchaColor.rgb(224, 87, 74);
		}

		return MatchaColor.of(this.durationColor);
	}
}
