package matchaclient.client.ui.screen;

import matchaclient.client.MatchaClient;
import matchaclient.client.render.font.Fonts;
import matchaclient.client.mod.Mod;
import matchaclient.client.mod.ModCategory;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.ui.Theme;
import matchaclient.client.ui.anim.Easing;
import matchaclient.client.ui.anim.Transition;
import matchaclient.client.ui.core.Element;
import matchaclient.client.ui.core.Insets;
import matchaclient.client.ui.core.Size;
import matchaclient.client.ui.core.Style;
import matchaclient.client.ui.layout.FlexLayout;
import matchaclient.client.ui.widget.Panel;
import matchaclient.client.ui.widget.ScrollBox;
import matchaclient.client.ui.widget.Text;
import matchaclient.client.ui.widget.TextField;
import matchaclient.client.ui.widget.Toggle;

/**
 * The main client interface: a list of mods on the left, the selected mod's settings on the
 * right.
 */
public final class ModMenuScreen extends MatchaScreen {
	/**
	 * The window is sized from the screen rather than fixed, so it neither becomes a postage
	 * stamp on a large display nor overflows a small one. The bounds keep it usable at both ends.
	 */
	private static final float WIDTH_FRACTION = 0.62f;
	private static final float HEIGHT_FRACTION = 0.66f;

	private static final float MIN_WIDTH = 260f;
	private static final float MAX_WIDTH = 420f;
	private static final float MIN_HEIGHT = 150f;
	private static final float MAX_HEIGHT = 260f;

	/** How far the whole window rises as the screen opens. */
	private static final float OPEN_RISE = 18f;

	/**
	 * The window's own entry motion: a touch longer than a panel move, to read as an arrival.
	 *
	 * <p>{@code SINE_OUT} for the same reason the rows use it -- one curve drives both the rise and
	 * the fade, and a cubic ease-out finishes the travel long before the fade, leaving the window
	 * to brighten in place.
	 */
	private static final Transition OPEN_TRANSITION = Transition.of(320L, Easing.STANDARD);

	/**
	 * A row's entry: a plain fade, with no movement.
	 *
	 * <p>The rows did slide in from below, but a translation running alongside the fade always read
	 * as two separate stages rather than one entry, whatever the distance, curve or timing. A fade
	 * on its own has nothing to fall out of step with.
	 */
	private static final Transition OPEN_ROW_TRANSITION = Transition.of(260L, Easing.QUAD_OUT);

	/**
	 * Delay added per sidebar row, so they arrive in sequence rather than together.
	 *
	 * <p>Small on purpose: at more than a few rows even 30ms of stagger leaves the last one
	 * arriving long after the window has settled, which reads as the list lagging rather than
	 * cascading.
	 */
	private static final long OPEN_ROW_STAGGER = 22L;

	/**
	 * Rows past which no further delay accumulates, so a long list still finishes promptly. The
	 * remaining rows all arrive with the last staggered one.
	 */
	private static final int OPEN_STAGGER_LIMIT = 8;

	/** Held off until the window itself is on its way, so the two do not compete. */
	private static final long OPEN_ROW_DELAY = 90L;

	/** Share of the window given to the mod list, bounded so neither pane gets squeezed. */
	private static final float LIST_FRACTION = 0.36f;
	private static final float MIN_LIST_WIDTH = 104f;
	private static final float MAX_LIST_WIDTH = 150f;

	private Mod selected;

	/** Rebuilt in place so selecting a mod does not discard the list's scroll position. */
	private Panel detailHost;

	/** Also repopulated in place, so filtering keeps the scroll position and focus. */
	private ScrollBox list;

	private String searchQuery = "";
	private boolean enabledOnly;

	/** Held so repopulating the list does not discard it mid-animation. */
	private Toggle enabledOnlyToggle;

	/** The enable switch on each mod's card, so the settings pane can keep them in step. */
	private final java.util.Map<String, Toggle> cardToggles = new java.util.HashMap<>();

	/** The open settings pane, so its master switch can follow the one in the list. */
	private ModSettingsPane settingsPane;

	private final java.util.Set<ModCategory> collapsedCategories =
			java.util.EnumSet.noneOf(ModCategory.class);

	/** The category just opened, whose rows should fade in on the next repopulate. */
	private ModCategory justExpandedCategory;

	/**
	 * True while the tree is being built for a freshly opened screen, so the sidebar rows get
	 * their staggered entry.
	 *
	 * <p>Cleared once the build finishes: every later repopulate is a search keystroke or a
	 * filter change, where re-running the cascade would make the list churn.
	 */
	private boolean opening;

	private MatchaPanorama panorama;

	/**
	 * The screen to return to on Escape, or null to close to the game.
	 *
	 * <p>Without this, Escape from the mod menu dropped straight to the world or the main menu,
	 * losing wherever the user opened it from -- most visibly the HUD editor, which is a step in
	 * its own right rather than somewhere to be ejected from.
	 */
	private final net.minecraft.client.gui.GuiScreen parentScreen;

	public ModMenuScreen() {
		this(null, null);
	}

	/** Opens with a mod already selected, as the HUD editor's gear button does. */
	public ModMenuScreen(Mod preselected) {
		this(preselected, null);
	}

	/** Opens with a screen to return to when the user backs out. */
	public ModMenuScreen(net.minecraft.client.gui.GuiScreen parentScreen) {
		this(null, parentScreen);
	}

	public ModMenuScreen(Mod preselected, net.minecraft.client.gui.GuiScreen parentScreen) {
		this.selected = preselected;
		this.parentScreen = parentScreen;
	}

	@Override
	public void initGui() {
		if (this.panorama == null) {
			this.panorama = new MatchaPanorama();
		}

		super.initGui();
	}

	@Override
	public void updateScreen() {
		super.updateScreen();

		if (this.panorama != null) {
			this.panorama.tick();
		}
	}

	@Override
	protected Element buildContent() {
		// Every build from initGui is an open -- including a window resize, which rebuilds the
		// tree and may as well replay the entry rather than snapping mid-animation.
		this.opening = true;

		try {
			return buildWindow();
		} finally {
			// Cleared however the build ends, so a throw cannot leave the list cascading on every
			// later keystroke.
			this.opening = false;
		}
	}

	private Element buildWindow() {
		net.minecraft.client.gui.ScaledResolution resolution =
				new net.minecraft.client.gui.ScaledResolution(this.mc);

		float windowWidth = clamp(resolution.getScaledWidth() * WIDTH_FRACTION, MIN_WIDTH, MAX_WIDTH);
		float windowHeight = clamp(resolution.getScaledHeight() * HEIGHT_FRACTION, MIN_HEIGHT, MAX_HEIGHT);

		// Never overflow a small screen, whatever the minimums say.
		windowWidth = Math.min(windowWidth, resolution.getScaledWidth() - Theme.GAP * 2f);
		windowHeight = Math.min(windowHeight, resolution.getScaledHeight() - Theme.GAP * 2f);

		float listWidth = clamp(windowWidth * LIST_FRACTION, MIN_LIST_WIDTH, MAX_LIST_WIDTH);

		Element screen = new Panel();

		Panel window = Panel.row(0f);
		window.getStyle()
				.size(windowWidth, windowHeight)
				.position(Style.Position.ABSOLUTE)
				.at(Math.max(0f, (resolution.getScaledWidth() - windowWidth) / 2f),
						Math.max(0f, (resolution.getScaledHeight() - windowHeight) / 2f))
				.cornerRadius(Theme.RADIUS_LARGE)
				.background(Theme.SURFACE)
				.border(1f, Theme.BORDER)
				.overflow(Style.Overflow.HIDDEN);

		// The window rises into place and fades in as one block, so the screen arrives as a single
		// object rather than a set of panes assembling themselves.
		//
		// Opacity is snapped to zero with the transition off first: setting 0 then 1 while easing
		// would leave the value already at 1 with nothing left to animate.
		// Positive offset: enterFrom adds it to the target, so the window starts below where it
		// belongs and travels up into place.
		window.enterFrom(OPEN_RISE, OPEN_TRANSITION);
		window.getStyle().transitionOpacity(Transition.NONE).opacity(0f);
		window.getStyle().transitionOpacity(OPEN_TRANSITION).opacity(1f);

		window.add(buildSidebar(listWidth));
		window.add(buildDetail());

		screen.add(window);

		return screen;
	}

	private static float clamp(float value, float min, float max) {
		return Math.max(min, Math.min(max, value));
	}

	private Element buildSidebar(float listWidth) {
		Panel sidebar = Panel.column(0f);
		sidebar.getStyle()
				.width(listWidth)
				.height(Size.FULL)
				// Rounds only the two corners shared with the window. Scissor clipping is
				// rectangular, so without this the sidebar's own opaque background paints
				// straight over the window's rounded left corners.
				.cornerRadii(Theme.RADIUS_LARGE, 0f, 0f, Theme.RADIUS_LARGE)
				.background(MatchaColor.rgba(0, 0, 0, 60));

		Panel header = Panel.column(Theme.GAP);

		// The list pads itself by GAP and its rows pad themselves by GAP_TIGHT again, so the
		// header needs the sum for its text to line up with the mod names rather than sitting
		// a couple of pixels to their left.
		float headerInset = Theme.GAP + Theme.GAP_TIGHT;

		header.getStyle()
				.width(Size.FULL)
				.padding(Insets.of(Theme.PADDING, headerInset, Theme.GAP, headerInset));

		header.add(buildSearchField());

		sidebar.add(header);

		this.list = new ScrollBox(Theme.GAP_TIGHT);
		this.list.getStyle()
				.width(Size.FULL)
				.height(Size.GROW)
				.padding(Insets.of(0f, Theme.GAP, Theme.GAP, Theme.GAP));

		populateList();

		sidebar.add(this.list);

		return sidebar;
	}

	/** The search box. Filtering repopulates the list in place, so focus and typing survive. */
	private Element buildSearchField() {
		TextField search = new TextField("", value -> {
			this.searchQuery = value;

			populateList();
			invalidateLayout();
		});

		search.setPlaceholder("Search mods...");
		search.getStyle().width(Size.FULL);

		return search;
	}

	/**
	 * Fills the mod list, honouring the search query and the enabled-only filter.
	 *
	 * <p>Repopulated in place rather than rebuilt so the scroll position survives, matching how
	 * the settings pane handles its own refreshes.
	 */
	private void populateList() {
		this.list.clearChildren();

		// Rebuilt below; holding on to the discarded widgets would sync switches that are no
		// longer on screen.
		this.cardToggles.clear();

		this.list.add(buildFilterRow());

		boolean anyMatch = false;

		// Counts every staggered row across all categories, so the cascade runs continuously down
		// the list rather than restarting at each heading.
		int openIndex = 0;

		for (ModCategory category : ModCategory.values()) {
			java.util.List<Mod> mods = matchingMods(category);

			if (mods.isEmpty()) continue;

			anyMatch = true;

			Element label = categoryLabel(category, mods.size());

			// On the initial open the headings cascade too, so the list arrives as one sweep
			// instead of the categories appearing fully formed around fading rows.
			if (this.opening) {
				stagger(label, openIndex++);
			}

			this.list.add(label);

			if (this.collapsedCategories.contains(category)) continue;

			// Only the category the user just opened animates; animating every row on every
			// repopulate would make the list churn with each keystroke in the search box.
			boolean animate = category == this.justExpandedCategory;

			for (Mod mod : mods) {
				Element card = modCard(mod);

				if (this.opening) {
					stagger(card, openIndex++);
				} else if (animate) {
					// A plain fade, matching the opening cascade. This used to slide in from where
					// the collapsed heading was, but a translation alongside the fade read as two
					// stages rather than one entry.
					card.getStyle().transitionOpacity(Transition.NONE).opacity(0f);
					card.getStyle().transitionOpacity(OPEN_ROW_TRANSITION).opacity(1f);
				}

				this.list.add(card);
			}
		}

		if (!anyMatch) {
			Text empty = Text.of("No mods match.", Fonts.small);
			empty.getStyle().textColor(Theme.TEXT_MUTED).margin(Insets.of(Theme.GAP, 0f, 0f, Theme.GAP_TIGHT));

			this.list.add(empty);
		}

		// Consumed: the animation plays once, not on every later refresh.
		this.justExpandedCategory = null;
	}

	/**
	 * Gives a sidebar row its opening entry: fading up in place, delayed by its position in the
	 * list so the rows arrive in sequence.
	 *
	 * <p>The delay rides on the transition itself, which {@link matchaclient.client.ui.anim.AnimatedValue}
	 * already honours -- no separate scheduling is involved, so a row that is scrolled or
	 * repopulated mid-cascade behaves like any other retargeted animation.
	 */
	private void stagger(Element row, int index) {
		long delay = OPEN_ROW_DELAY
				+ OPEN_ROW_STAGGER * Math.min(index, OPEN_STAGGER_LIMIT);

		// Snapped to zero with the transition off first, then eased to one; see buildContent.
		row.getStyle().transitionOpacity(Transition.NONE).opacity(0f);
		row.getStyle().transitionOpacity(OPEN_ROW_TRANSITION.withDelay(delay)).opacity(1f);
	}

	/** Mods in a category passing the current search and filter. */
	private java.util.List<Mod> matchingMods(ModCategory category) {
		java.util.List<Mod> matches = new java.util.ArrayList<>();
		String query = this.searchQuery.trim().toLowerCase(java.util.Locale.ROOT);

		for (Mod mod : MatchaClient.getInstance().getModManager().getByCategory(category)) {
			if (this.enabledOnly && !mod.isEnabled()) continue;

			if (!query.isEmpty()
					&& !mod.getName().toLowerCase(java.util.Locale.ROOT).contains(query)
					&& !mod.getDescription().toLowerCase(java.util.Locale.ROOT).contains(query)) {
				continue;
			}

			matches.add(mod);
		}

		return matches;
	}

	/** The "enabled only" filter, shown above the categories. */
	private Element buildFilterRow() {
		Panel row = Panel.row(Theme.GAP);
		row.getStyle()
				.width(Size.FULL)
				.padding(Theme.GAP_TIGHT, Theme.GAP_TIGHT)
				.margin(Insets.of(0f, 0f, Theme.GAP_TIGHT, 0f));

		row.setLayout(FlexLayout.row().gap(Theme.GAP).align(FlexLayout.Align.CENTER));

		Text label = Text.of("Enabled only", Fonts.small);
		label.getStyle().textColor(Theme.TEXT_MUTED).width(Size.GROW);

		// Reused across repopulations rather than rebuilt, so its knob animation is not cut
		// short by the very list refresh it triggers.
		if (this.enabledOnlyToggle == null) {
			this.enabledOnlyToggle = new Toggle(this.enabledOnly, value -> {
				this.enabledOnly = value;

				populateList();
				invalidateLayout();
			});
		}

		row.addAll(label, this.enabledOnlyToggle);

		return row;
	}

	/** A collapsible category heading showing how many mods it holds. */
	private Element categoryLabel(ModCategory category, int count) {
		boolean collapsed = this.collapsedCategories.contains(category);

		Panel row = Panel.row(Theme.GAP_TIGHT);
		row.getStyle()
				.width(Size.FULL)
				.padding(2f, Theme.GAP_TIGHT)
				.cornerRadius(Theme.RADIUS_SMALL)
				.hoverBackground(MatchaColor.rgba(255, 255, 255, 16))
				.transitionBackground(Theme.HOVER)
				.margin(Insets.of(Theme.GAP, 0f, 2f, 0f));

		row.setLayout(FlexLayout.row().gap(Theme.GAP_TIGHT).align(FlexLayout.Align.CENTER));

		Text label = Text.of((collapsed ? "+ " : "- ")
				+ category.getDisplayName().toUpperCase(java.util.Locale.ROOT), Fonts.small);
		label.getStyle().textColor(Theme.TEXT_MUTED).width(Size.GROW);

		Text countLabel = Text.of(String.valueOf(count), Fonts.small);
		countLabel.getStyle().textColor(Theme.TEXT_FAINT);

		row.addAll(label, countLabel);

		row.setFocusable(true);
		row.onClick(element -> {
			if (collapsed) {
				this.collapsedCategories.remove(category);

				// Its rows are about to appear, so let them fade in.
				this.justExpandedCategory = category;
			} else {
				this.collapsedCategories.add(category);
			}

			populateList();
			invalidateLayout();
		});

		return row;
	}

	private Element modCard(Mod mod) {
		Panel card = Panel.row(Theme.GAP_TIGHT);
		card.setLayout(FlexLayout.row().gap(Theme.GAP_TIGHT).align(FlexLayout.Align.CENTER));
		card.getStyle()
				.width(Size.FULL)
				.padding(Theme.GAP + 1f, Theme.GAP)
				.cornerRadius(Theme.RADIUS_SMALL)
				.hoverBackground(Theme.SURFACE_HOVER)
				.pressedBackground(Theme.SURFACE_ACTIVE)
				.transitionBackground(Theme.HOVER);

		Text name = Text.of(mod.getName(), Fonts.medium);
		name.getStyle().width(Size.GROW).textColor(Theme.TEXT);

		Toggle toggle = new Toggle(mod.isEnabled(), value -> {
			mod.setEnabled(value);

			// The same mod has a switch in the settings pane; without this the two drift apart.
			syncDetailToggle(mod);

			// The enabled-only filter changes what belongs in the list.
			if (this.enabledOnly) {
				populateList();
				invalidateLayout();
			}
		});

		this.cardToggles.put(mod.getId(), toggle);

		card.addAll(name, toggle);

		card.setFocusable(true);
		card.onClick(element -> select(mod));

		// The card's own background reflects selection and hover.
		card.setUserData(mod);
		updateCardBackground(card, mod);

		return card;
	}

	private void updateCardBackground(Panel card, Mod mod) {
		boolean isSelected = mod.equals(this.selected);

		card.getStyle().background(isSelected ? Theme.SURFACE_ACTIVE : MatchaColor.TRANSPARENT);
	}

	private Element buildDetail() {
		this.detailHost = Panel.column(Theme.GAP);
		this.detailHost.getStyle()
				.width(Size.GROW)
				.height(Size.FULL)
				.padding(Insets.of(Theme.PADDING, Theme.PADDING, 0f, Theme.PADDING));

		populateDetail();

		return this.detailHost;
	}

	private void populateDetail() {
		this.detailHost.clearChildren();

		// Fade the new contents in rather than swapping instantly, so switching mods reads as a
		// transition instead of a flicker. Only opacity animates: easing the bounds of anything
		// inside a scroll box makes it lag and stretch while scrolling.
		//
		// Snapped to zero with the transition off first: setting 0 and then 1 while easing would
		// leave the value already at 1, and nothing would visibly fade.
		this.detailHost.getStyle().transitionOpacity(Transition.NONE).opacity(0f);
		this.detailHost.getStyle().transitionOpacity(Theme.FADE).opacity(1f);

		if (this.selected == null) {
			Text hint = Text.of("Select a mod to configure it.", Fonts.regular);
			hint.getStyle().textColor(Theme.TEXT_FAINT);

			this.detailHost.add(hint);

			return;
		}

		this.settingsPane = new ModSettingsPane(this.selected, this::invalidateLayout,
				() -> syncCardToggle(this.selected));

		this.detailHost.add(this.settingsPane.build());
	}

	/**
	 * Updates the settings pane's master switch after the list's copy was flipped.
	 *
	 * <p>The same mod is represented by two independent switches, so whichever one the user
	 * touches has to push the new state to the other; otherwise they disagree.
	 */
	private void syncDetailToggle(Mod mod) {
		if (this.settingsPane != null && mod.equals(this.selected)) {
			this.settingsPane.syncEnabledToggle();
		}
	}

	/** The reverse: updates the list's switch after the settings pane's copy was flipped. */
	private void syncCardToggle(Mod mod) {
		Toggle toggle = this.cardToggles.get(mod.getId());

		if (toggle != null) {
			toggle.setValueSilently(mod.isEnabled());
		}

		// The enabled-only filter may no longer include this mod.
		if (this.enabledOnly) {
			populateList();
			invalidateLayout();
		}
	}

	private void select(Mod mod) {
		if (mod.equals(this.selected)) return;

		this.selected = mod;

		// Repaint selection highlights without rebuilding the list.
		refreshCardHighlights();
		populateDetail();
		invalidateLayout();
	}

	private void refreshCardHighlights() {
		if (getRoot() == null) return;

		applyHighlights(getRoot());
	}

	private void applyHighlights(Element element) {
		if (element instanceof Panel && element.getUserData() instanceof Mod) {
			updateCardBackground((Panel) element, (Mod) element.getUserData());
		}

		for (Element child : element.getChildren()) {
			applyHighlights(child);
		}
	}

	@Override
	protected void keyTyped(char typedChar, int keyCode) {
		// Only once nothing is focused: with a text field active, Escape belongs to it -- the
		// base class clears focus and swallows the key, so reaching here means the screen itself
		// is being dismissed.
		if (keyCode == org.lwjgl.input.Keyboard.KEY_ESCAPE
				&& this.parentScreen != null
				&& getFocusManager().getFocused() == null) {
			this.mc.displayGuiScreen(this.parentScreen);

			return;
		}

		super.keyTyped(typedChar, keyCode);
	}

	@Override
	protected void renderBackdrop(int mouseX, int mouseY, float partialTicks) {
		net.minecraft.client.gui.ScaledResolution resolution =
				new net.minecraft.client.gui.ScaledResolution(this.mc);
		float width = resolution.getScaledWidth();
		float height = resolution.getScaledHeight();

		// The panorama belongs to the main menu's context, not the game world -- opened from
		// the mod menu key binding mid-game, it would otherwise cover the world behind it with
		// the same background the main menu uses, which reads as if the world had been replaced
		// rather than merely paused behind a menu.
		if (this.mc.theWorld == null) {
			if (this.panorama != null && MatchaPanorama.texturesPresent()) {
				this.panorama.render(partialTicks);
			} else {
				matchaclient.client.render.Draw.rect(0f, 0f, width, height, MatchaPanorama.fallbackColor());
			}

			// A flat wash rather than vanilla's gradient, which clashes with the panel colours.
			matchaclient.client.render.Draw.rect(0f, 0f, width, height, Theme.BACKDROP);
		} else {
			// In-game the world stays visible behind the menu, dimmed just enough to push it
			// back behind the panels. Matches the HUD editor's scrim, so moving between the two
			// -- the editor's centre button opens this screen -- does not change how the world
			// behind them reads.
			matchaclient.client.render.Draw.rect(0f, 0f, width, height, Theme.SCRIM_WORLD);
		}
	}
}
