package matchaclient.client.mixin;

import matchaclient.client.MatchaClient;
import matchaclient.client.render.Draw;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.render.font.Fonts;
import matchaclient.client.render.font.MatchaFontRenderer;
import matchaclient.client.ui.Theme;
import matchaclient.client.ui.screen.MatchaMark;
import matchaclient.client.ui.screen.MatchaMenuButton;
import matchaclient.client.ui.screen.MatchaMultiplayerScreen;
import matchaclient.client.ui.screen.MatchaPanorama;
import matchaclient.client.ui.screen.ModMenuScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiOptions;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSelectWorld;
import net.minecraft.client.resources.I18n;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces the vanilla main menu with the client's own.
 *
 * <p>The layout is a single centred column: the mark and wordmark above, a stack of rounded
 * buttons below, and a footer row. Realms is dropped entirely -- both the button and the
 * notification screen it polls.
 *
 * <p>Vanilla's {@code renderSkybox} is bypassed in favour of {@link MatchaPanorama}; see that
 * class for why the bundled panorama images cannot simply replace vanilla's.
 */
@Mixin(GuiMainMenu.class)
public abstract class MixinGuiMainMenu extends GuiScreen {
	/** Ids continue vanilla's numbering; 1, 2, 0 and 4 keep their original meanings. */
	private static final int ID_SINGLEPLAYER = 1;
	private static final int ID_MULTIPLAYER = 2;
	private static final int ID_OPTIONS = 0;
	private static final int ID_QUIT = 4;
	private static final int ID_MODS = 90;

	private static final int BUTTON_WIDTH = 200;
	private static final int BUTTON_HEIGHT = 20;
	private static final int BUTTON_GAP = 5;

	/** Side of the square mark, in GUI units. */
	private static final int MARK_SIZE = 46;

	/** Gap between the mark and the wordmark beneath it. */
	private static final float WORDMARK_GAP = 8f;

	/** Gap between the wordmark's baseline area and the first button. */
	private static final float STACK_GAP = 22f;

	/** Rows in the button stack: singleplayer, multiplayer, mods, and the options/quit row. */
	private static final int BUTTON_ROWS = 4;

	/** Smallest gap kept between the top of the screen and the mark. */
	private static final float BRANDING_MARGIN = 12f;

	/**
	 * The flat wash over the panorama. A pale, faintly blue-grey film at moderate alpha, which
	 * mutes the panorama's saturation without reading as fog.
	 */
	private static final MatchaColor SCRIM = MatchaColor.rgba(22, 23, 23, 50);

	/** Inset of the footer text from the screen corners. */
	private static final float FOOTER_MARGIN = 16f;

	@Unique private MatchaPanorama matcha$panorama;

	/** Wall-clock start of this screen, driving the idle animations. */
	@Unique private long matcha$openedAtMillis;

	/**
	 * Builds the menu. Overwritten rather than injected because almost nothing of vanilla's
	 * layout survives, and the Realms notification setup at the tail must not run.
	 */
	@Overwrite
	public void initGui() {
		this.buttonList.clear();

		if (this.matcha$panorama == null) {
			this.matcha$panorama = new MatchaPanorama();
		}

		if (this.matcha$openedAtMillis == 0L) {
			this.matcha$openedAtMillis = System.currentTimeMillis();
		}

		int centerX = this.width / 2;
		int left = centerX - BUTTON_WIDTH / 2;

		int y = matcha$stackTop();

		this.buttonList.add(new MatchaMenuButton(ID_SINGLEPLAYER, left, y,
				BUTTON_WIDTH, BUTTON_HEIGHT, I18n.format("menu.singleplayer"),
				MatchaMenuButton.Style.PRIMARY));

		y += BUTTON_HEIGHT + BUTTON_GAP;

		this.buttonList.add(new MatchaMenuButton(ID_MULTIPLAYER, left, y,
				BUTTON_WIDTH, BUTTON_HEIGHT, I18n.format("menu.multiplayer"),
				MatchaMenuButton.Style.SECONDARY));

		y += BUTTON_HEIGHT + BUTTON_GAP;

		this.buttonList.add(new MatchaMenuButton(ID_MODS, left, y,
				BUTTON_WIDTH, BUTTON_HEIGHT, "Mods",
				MatchaMenuButton.Style.SECONDARY));

		y += BUTTON_HEIGHT + BUTTON_GAP;

		// Options and Quit share a row, which keeps the column from running long.
		int halfWidth = (BUTTON_WIDTH - BUTTON_GAP) / 2;

		this.buttonList.add(new MatchaMenuButton(ID_OPTIONS, left, y,
				halfWidth, BUTTON_HEIGHT, I18n.format("menu.options").replace("...", ""),
				MatchaMenuButton.Style.SECONDARY));

		this.buttonList.add(new MatchaMenuButton(ID_QUIT,
				left + halfWidth + BUTTON_GAP, y,
				halfWidth, BUTTON_HEIGHT, I18n.format("menu.quit"),
				MatchaMenuButton.Style.SECONDARY));
	}

	/** Height of the wordmark, or a reasonable stand-in before the fonts have loaded. */
	@Unique
	private float matcha$wordmarkHeight() {
		MatchaFontRenderer wordmark = Fonts.display != null ? Fonts.display : Fonts.title;

		return wordmark != null ? wordmark.getFontHeight() : 12f;
	}

	/**
	 * Top of the button stack, placed so the stack is centred on the screen.
	 *
	 * <p>The buttons are the menu's centre of gravity, so they own the middle of the screen and
	 * the branding is positioned upward from them -- rather than the branding sitting at a fixed
	 * offset from the top and the buttons hanging off whatever is left.
	 */
	@Unique
	private int matcha$stackTop() {
		float stackHeight = BUTTON_ROWS * BUTTON_HEIGHT + (BUTTON_ROWS - 1) * BUTTON_GAP;
		float centred = (this.height - stackHeight) / 2f;

		// The branding needs this much room above the stack. On a short screen -- a small window
		// at a large GUI scale -- a truly centred stack would push the mark off the top edge, so
		// the stack gives way and sits lower than centre rather than losing the logo.
		float brandingHeight = MARK_SIZE + WORDMARK_GAP + matcha$wordmarkHeight() + STACK_GAP;

		return Math.round(Math.max(centred, BRANDING_MARGIN + brandingHeight));
	}

	/** Top of the mark, sitting above the wordmark, which sits above the button stack. */
	@Unique
	private float matcha$markTop() {
		return matcha$stackTop() - STACK_GAP - matcha$wordmarkHeight() - WORDMARK_GAP - MARK_SIZE;
	}

	/**
	 * Handles the menu's buttons. Overwritten to drop the Realms and demo branches; the
	 * remaining ids behave as they did.
	 */
	@Overwrite
	protected void actionPerformed(GuiButton button) {
		switch (button.id) {
			case ID_SINGLEPLAYER:
				this.mc.displayGuiScreen(new GuiSelectWorld(this));
				break;
			case ID_MULTIPLAYER:
				this.mc.displayGuiScreen(new MatchaMultiplayerScreen(this));
				break;
			case ID_MODS:
				this.mc.displayGuiScreen(new ModMenuScreen(this));
				break;
			case ID_OPTIONS:
				this.mc.displayGuiScreen(new GuiOptions(this, this.mc.gameSettings));
				break;
			case ID_QUIT:
				this.mc.shutdown();
				break;
			default:
				break;
		}
	}

	/**
	 * Drives the panorama drift. Overwritten so the Realms notification screen is never
	 * ticked.
	 */
	@Overwrite
	public void updateScreen() {
		if (this.matcha$panorama != null) {
			this.matcha$panorama.tick();
		}
	}

	/** Overwritten to skip disposing the Realms notification screen, which is never created. */
	@Overwrite
	public void onGuiClosed() {
	}

	@Overwrite
	public void drawScreen(int mouseX, int mouseY, float partialTicks) {
		float seconds = (System.currentTimeMillis() - this.matcha$openedAtMillis) / 1000f;

		drawBackground(partialTicks);
		drawBranding(seconds);
		drawFooter();

		for (int i = 0; i < this.buttonList.size(); i++) {
			this.buttonList.get(i).drawButton(this.mc, mouseX, mouseY);
		}

		for (int i = 0; i < this.labelList.size(); i++) {
			this.labelList.get(i).drawLabel(this.mc, mouseX, mouseY);
		}
	}

	/**
	 * The panorama behind a flat scrim.
	 *
	 * <p>The scrim is one uniform fill across the whole screen rather than a gradient. A
	 * progressive vignette was tried first and read as a dark halo, because it varied over the
	 * same area the UI occupies. What the foreground actually needs is for the panorama's
	 * contrast to be knocked back evenly, so the buttons sit on a consistent value wherever
	 * they happen to fall.
	 *
	 * <p>It is a light, slightly cool wash rather than a dark one: the panorama's midtones are
	 * bright, so lifting them toward white separates them from the dark button plates far
	 * better than darkening would.
	 */
	@Unique
	private void drawBackground(float partialTicks) {
		if (this.matcha$panorama != null && MatchaPanorama.texturesPresent()) {
			this.matcha$panorama.render(partialTicks);
		} else {
			// Without the images a flat wash is better than the untextured smear the panorama
			// would otherwise produce.
			Draw.rect(0f, 0f, this.width, this.height, MatchaPanorama.fallbackColor());
		}

		Draw.rect(0f, 0f, this.width, this.height, SCRIM);
	}

	/** The mark with the wordmark beneath it. */
	@Unique
	private void drawBranding(float seconds) {
		MatchaFontRenderer wordmark = Fonts.display != null ? Fonts.display : Fonts.title;

		if (wordmark == null) return;

		float centerX = this.width / 2f;
		float markTop = matcha$markTop();

		MatchaMark.draw(centerX - MARK_SIZE / 2f, markTop, MARK_SIZE, seconds, 1f);

		float wordmarkY = markTop + MARK_SIZE + WORDMARK_GAP;
		String name = MatchaClient.NAME.toUpperCase();

		// A plain drop shadow. With the scrim gone the wordmark has to hold its own against
		// whatever the panorama happens to be showing behind it.
		wordmark.drawCentered(name, centerX + 1.5f, wordmarkY + 1.5f,
				MatchaColor.BLACK.scaleAlpha(0.55f));

		wordmark.drawCentered(name, centerX, wordmarkY, Theme.TEXT);
	}

	/** Version on the left, a subtle credit on the right. */
	@Unique
	private void drawFooter() {
		// A step up from `regular`, which was too small to read comfortably in the corners.
		MatchaFontRenderer font = Fonts.semibold != null ? Fonts.semibold : Fonts.regular;

		if (font == null) return;

		float y = this.height - font.getFontHeight() - FOOTER_MARGIN;

		String version = MatchaClient.NAME + " " + MatchaClient.VERSION;

		font.drawString(version, FOOTER_MARGIN, y, Theme.TEXT, true);

		String right = "Not affiliated with Mojang AB";

		font.drawString(right, this.width - font.getStringWidth(right) - FOOTER_MARGIN, y,
				Theme.TEXT, true);
	}

	/**
	 * Suppresses vanilla's Realms notification poll. The overwrites above already avoid every
	 * call site, but the method is left returning false so anything reaching it -- OptiFine, or
	 * a future vanilla path -- also sees Realms as disabled.
	 */
	@Inject(method = "func_183501_a", at = @At("HEAD"), cancellable = true)
	private void matcha$disableRealmsNotifications(CallbackInfoReturnable<Boolean> callback) {
		callback.setReturnValue(false);
	}
}
