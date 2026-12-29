package matchaclient.client.ui.screen;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import com.google.common.util.concurrent.ThreadFactoryBuilder;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.input.Keyboard;

import matchaclient.client.render.Draw;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.render.font.Fonts;
import matchaclient.client.server.ServerDetector;
import matchaclient.client.server.ServerEntry;
import matchaclient.client.server.ServerIconLoader;
import matchaclient.client.ui.Theme;
import matchaclient.client.ui.anim.Transition;
import matchaclient.client.ui.core.Element;
import matchaclient.client.ui.core.Insets;
import matchaclient.client.ui.core.Size;
import matchaclient.client.ui.core.Style;
import matchaclient.client.ui.layout.FlexLayout;
import matchaclient.client.ui.widget.Button;
import matchaclient.client.ui.widget.Icon;
import matchaclient.client.ui.widget.Panel;
import matchaclient.client.ui.widget.ScrollBox;
import matchaclient.client.ui.widget.Text;
import matchaclient.client.ui.widget.TextField;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.network.LanServerDetector;
import net.minecraft.client.network.OldServerPinger;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.EnumChatFormatting;

/**
 * The client's own multiplayer screen: the panorama from the main menu behind two tabs, "Your
 * Servers" -- the player's saved list plus anything found on the LAN -- and "Public Servers", a
 * searchable browse of the bundled server mappings.
 *
 * <p>Built on the {@link MatchaScreen} element tree rather than as a mixin overwrite of vanilla's
 * {@code GuiMultiplayer}, because this screen needs far more independent, frequently-changing
 * state (search text, tab selection, per-row ping results, paged results, which row is expanded)
 * than a button grid -- the tree's incremental repopulation is a better fit than hand-rolled hit
 * testing.
 */
public final class MatchaMultiplayerScreen extends MatchaScreen {
	private static final Logger LOGGER = LogManager.getLogger();

	private enum Tab {
		SAVED,
		PUBLIC
	}

	/** Public servers shown per page; the mappings hold over two thousand entries. */
	private static final int PUBLIC_PAGE_SIZE = 25;

	/**
	 * Shared width for every horizontal section -- tab bar, search field, list and footer -- so
	 * the screen reads as one column rather than several independently sized bars stacked with
	 * mismatched edges.
	 *
	 * <p>Sized as a fraction of the actual screen rather than a fixed pixel width, the same way
	 * {@link ModMenuScreen} sizes its window: a flat 620px content column simply overflowed a
	 * narrow window (a small GUI or a high GUI scale) with nothing to shrink it, which is what
	 * made the screen feel unresponsive there. The fraction is clamped between a floor -- so the
	 * column never gets so cramped that rows and buttons collide -- and the old fixed width as a
	 * ceiling, so a large window does not stretch the list absurdly wide either.
	 */
	private static final float CONTENT_WIDTH_FRACTION = 0.86f;
	private static final float CONTENT_MIN_WIDTH = 340f;
	private static final float CONTENT_MAX_WIDTH = 620f;

	/** How far a freshly populated row slides up into place. */
	private static final float ROW_ENTRY_SLIDE = 8f;

	/** Inset kept between the scroll box's clip edge and its rows, so a row's own hover border
	 * or selection outline never gets sheared off by the box's overflow clipping -- the clip
	 * rect is the box's outer bounds, not its padded content box, so this has to be real padding
	 * on the box itself rather than a margin on the rows. */
	private static final float LIST_INSET = Theme.GAP;

	private final GuiScreen parentScreen;
	private final OldServerPinger pinger = new OldServerPinger();

	private ServerList savedServers;
	private LanServerDetector.LanServerList lanServerList;
	private LanServerDetector.ThreadLanServerFind lanServerDetector;

	private MatchaPanorama panorama;
	private long openedAtMillis;

	private Tab activeTab = Tab.SAVED;

	private ScrollBox savedList;
	private ScrollBox publicList;
	private TextField publicSearchField;
	private Panel publicPagerBar;

	private String publicQuery = "";
	private int publicPage;

	/** The saved-server row currently expanded, or null. Only one row expands at a time. */
	private ServerData expandedSaved;

	/** The public-server row currently expanded, or null; tracked separately from the saved tab. */
	private String expandedPublicId;

	/**
	 * The server whose expansion state changed on the most recent toggle, consumed by the next
	 * {@link #populateSavedList}/{@link #populatePublicList} so only that one row's detail panel
	 * actually animates open or closed; every other row snaps, since it was never mid-transition.
	 */
	private ServerData justToggledSaved;
	private String justToggledPublicId;

	/** Set while a confirmation dialog is open, so {@link #onServerDeleteConfirmed} knows what to do. */
	private ServerData pendingDelete;
	private int pendingDeleteIndex = -1;

	public MatchaMultiplayerScreen(GuiScreen parentScreen) {
		this.parentScreen = parentScreen;
	}

	// --- Lifecycle ----------------------------------------------------------------------

	@Override
	public void initGui() {
		Keyboard.enableRepeatEvents(true);

		if (this.panorama == null) {
			this.panorama = new MatchaPanorama();
		}

		if (this.openedAtMillis == 0L) {
			this.openedAtMillis = System.currentTimeMillis();
		}

		if (this.savedServers == null) {
			this.savedServers = new ServerList(this.mc);
			this.savedServers.loadServerList();

			this.lanServerList = new LanServerDetector.LanServerList();

			try {
				this.lanServerDetector = new LanServerDetector.ThreadLanServerFind(this.lanServerList);
				this.lanServerDetector.start();
			} catch (Exception e) {
				LOGGER.warn("Unable to start LAN server detection: " + e.getMessage());
			}
		}

		super.initGui();
	}

	@Override
	protected Element buildContent() {
		Panel root = new Panel(FlexLayout.column().gap(Theme.GAP_LOOSE).align(FlexLayout.Align.CENTER));
		root.getStyle()
				.width(Size.FULL)
				.height(Size.FULL)
				.padding(Insets.of(26f, 24f, 18f, 24f));

		root.add(buildTitle());
		root.add(buildTabBar());
		root.add(buildListHost());
		root.add(buildFooter());

		return root;
	}

	private Element buildTitle() {
		Text title = Text.of(I18n.format("multiplayer.title", new Object[0]), Fonts.title);
		title.getStyle().textColor(Theme.TEXT);

		return title;
	}

	// --- Tabs -----------------------------------------------------------------------------

	private Panel tabBar;
	private Panel tabIndicator;
	private Button savedTabButton;
	private Button publicTabButton;

	private Element buildTabBar() {
		Panel wrapper = Panel.column(0f);
		wrapper.getStyle().width(contentWidth()).maxWidth(CONTENT_MAX_WIDTH);

		this.tabBar = new Panel();
		this.tabBar.setLayout(FlexLayout.row().gap(Theme.GAP));
		this.tabBar.getStyle().width(Size.FULL).overflow(Style.Overflow.VISIBLE);

		this.savedTabButton = tabButton("Your Servers", Tab.SAVED);
		this.publicTabButton = tabButton("Public Servers", Tab.PUBLIC);

		this.savedTabButton.getStyle().width(Size.GROW);
		this.publicTabButton.getStyle().width(Size.GROW);

		this.tabBar.addAll(this.savedTabButton, this.publicTabButton);

		// A thin animated bar beneath the active tab, so switching tabs reads as the indicator
		// sliding across rather than the buttons just repainting in place.
		this.tabIndicator = new Panel();
		this.tabIndicator.getStyle()
				.height(2f)
				.cornerRadius(1f)
				.background(Theme.MATCHA_BRIGHT)
				.absolute(0f, null, null, -Theme.GAP_TIGHT);
		// Bounds (not just opacity/colour) ease here, which is what makes the indicator glide
		// from one tab to the other instead of jumping -- setLeft/width below feed straight into
		// the next layout pass, and the animated bounds interpolate towards wherever that lands.
		this.tabIndicator.animateBounds(Theme.PANEL);

		this.tabBar.add(this.tabIndicator);

		wrapper.add(this.tabBar);

		updateTabIndicator();

		return wrapper;
	}

	private Button tabButton(String label, Tab tab) {
		Button button = Button.ghost(label, b -> selectTab(tab));
		button.setVariant(this.activeTab == tab ? Button.Variant.SURFACE : Button.Variant.GHOST);
		button.getStyle().textColor(this.activeTab == tab ? Theme.TEXT : Theme.TEXT_MUTED);

		return button;
	}

	/** Retargets the indicator at whichever tab button is active, letting it glide into place. */
	private void updateTabIndicator() {
		if (this.tabIndicator == null) return;

		Button active = this.activeTab == Tab.SAVED ? this.savedTabButton : this.publicTabButton;

		this.savedTabButton.setVariant(this.activeTab == Tab.SAVED ? Button.Variant.SURFACE : Button.Variant.GHOST);
		this.savedTabButton.getStyle().textColor(this.activeTab == Tab.SAVED ? Theme.TEXT : Theme.TEXT_MUTED);

		this.publicTabButton.setVariant(this.activeTab == Tab.PUBLIC ? Button.Variant.SURFACE : Button.Variant.GHOST);
		this.publicTabButton.getStyle().textColor(this.activeTab == Tab.PUBLIC ? Theme.TEXT : Theme.TEXT_MUTED);

		float halfWidth = (contentWidth() - Theme.GAP) / 2f;
		float left = active == this.savedTabButton ? 0f : halfWidth + Theme.GAP;

		this.tabIndicator.getStyle().setLeft(left);
		this.tabIndicator.getStyle().width(Size.pixels(halfWidth));
	}

	private void selectTab(Tab tab) {
		if (this.activeTab == tab) return;

		this.activeTab = tab;

		updateTabIndicator();
		populateListHost();
		invalidateLayout();
	}

	/**
	 * Recomputed against the current screen every time it is asked for -- called only while
	 * {@link #buildContent()} is rebuilding the tree, which itself runs again on every resize --
	 * so a narrow window shrinks the whole column instead of the fixed-pixel overflow this used
	 * to be.
	 *
	 * <p>{@link #CONTENT_MIN_WIDTH} wins even on a screen narrower than that: rows would rather
	 * be tight than have the list itself clipped by the window edge, and a screen that small is
	 * already scrolling horizontally in every other Minecraft menu too.
	 */
	private float contentWidth() {
		ScaledResolution resolution = new ScaledResolution(this.mc);
		float available = Math.max(CONTENT_MIN_WIDTH, resolution.getScaledWidth() - Theme.GAP * 4f);

		return Math.max(CONTENT_MIN_WIDTH, Math.min(available * CONTENT_WIDTH_FRACTION, CONTENT_MAX_WIDTH));
	}

	// --- List host: swaps between the saved list and the public browser -------------------

	private Panel listHost;

	private Element buildListHost() {
		this.listHost = Panel.column(Theme.GAP);
		this.listHost.getStyle()
				.width(Size.pixels(contentWidth()))
				.height(Size.GROW)
				.maxWidth(CONTENT_MAX_WIDTH);

		populateListHost();

		return this.listHost;
	}

	private void populateListHost() {
		this.listHost.clearChildren();

		this.listHost.getStyle().transitionOpacity(Transition.NONE).opacity(0f);
		this.listHost.getStyle().transitionOpacity(Theme.FADE).opacity(1f);

		if (this.activeTab == Tab.SAVED) {
			this.listHost.add(buildSavedPane());
		} else {
			this.listHost.add(buildPublicPane());
		}
	}

	// --- "Your Servers" ---------------------------------------------------------------------

	private Element buildSavedPane() {
		Panel pane = Panel.column(Theme.GAP);
		pane.getStyle().width(Size.FULL).height(Size.GROW);

		this.savedList = new ScrollBox(Theme.GAP_TIGHT);
		this.savedList.getStyle()
				.width(Size.FULL)
				.height(Size.GROW)
				.padding(LIST_INSET)
				.cornerRadius(Theme.RADIUS)
				.background(MatchaColor.rgba(0, 0, 0, 45));

		pane.add(this.savedList);
		pane.add(buildSavedListActions());

		populateSavedList();

		return pane;
	}

	/** List-level actions that do not act on a single row: adding new entries and refreshing. */
	private Element buildSavedListActions() {
		Panel bar = Panel.row(Theme.GAP);
		bar.getStyle().width(Size.FULL);

		Button direct = Button.surface("Direct Connect", b -> openDirectConnect());
		direct.getStyle().width(Size.GROW);

		Button add = Button.surface("Add Server", b -> openAddServer());
		add.getStyle().width(Size.GROW);

		Button refresh = Button.surface("Refresh", b -> refreshSaved());
		refresh.getStyle().width(Size.GROW);

		bar.addAll(direct, add, refresh);

		return bar;
	}

	/** Refreshing the whole list: every row plays its entrance animation. */
	private void populateSavedList() {
		populateSavedList(true);
	}

	/**
	 * @param fadeInRows false when this repopulate is only reflecting one row's expand/collapse
	 * toggle -- replaying every row's entrance animation on a plain toggle would make the entire
	 * list flicker each time a single card opens or closes, since every row is rebuilt from
	 * scratch on any repopulate (see {@link #applyExpansion}).
	 */
	private void populateSavedList(boolean fadeInRows) {
		this.savedList.clearChildren();

		int savedCount = this.savedServers.countServers();
		List<LanServerDetector.LanServer> lanServers = this.lanServerList.getLanServers();

		if (savedCount == 0 && lanServers.isEmpty()) {
			this.savedList.add(emptyStateMessage(
					"You haven't added any servers yet.",
					"Use Add Server or Direct Connect below to get started."));

			this.justToggledSaved = null;

			return;
		}

		for (int i = 0; i < savedCount; i++) {
			ServerData server = this.savedServers.getServerData(i);

			// Mirrors vanilla's ServerListEntryNormal: the first time a row is shown, kick off a
			// ping so the MOTD, player count and icon fill in without the user having to click
			// anything. field_78841_f is set here so a later repopulate (search, tab switch)
			// does not re-ping a row that already got a response.
			if (!server.field_78841_f) {
				server.field_78841_f = true;

				requestPing(server);
			}

			Element entry = savedServerEntry(server, i);

			this.savedList.add(fadeInRows ? fadeInEntry(entry, i) : entry);
		}

		if (!lanServers.isEmpty()) {
			Text heading = Text.of("LAN WORLDS", Fonts.small);
			heading.getStyle().textColor(Theme.TEXT_MUTED).margin(Insets.of(Theme.GAP, 0f, 2f, Theme.GAP_TIGHT));

			this.savedList.add(heading);

			int index = 0;

			for (LanServerDetector.LanServer lanServer : lanServers) {
				Element row = lanServerRow(lanServer);

				this.savedList.add(fadeInRows ? fadeInEntry(row, savedCount + index) : row);
				index++;
			}
		}

		// Consumed: the next repopulate is either another isolated toggle for a different row,
		// which sets this again, or a real refresh, where nothing should be mid-transition.
		this.justToggledSaved = null;
	}

	/**
	 * Wraps a freshly built row with a staggered slide-and-fade entrance, so a populated list
	 * reads as settling into place rather than appearing instantly as a flat block of text.
	 */
	private Element fadeInEntry(Element row, int index) {
		row.enterFrom(ROW_ENTRY_SLIDE, Theme.PANEL);
		row.getStyle().transitionOpacity(Transition.NONE).opacity(0f);

		// A small per-row delay would need per-element transition delays the animator does not
		// expose; the shared fade already reads as a settle across the visible rows because
		// each one's bounds transition starts from the same offset and eases independently.
		row.getStyle().transitionOpacity(Theme.FADE).opacity(1f);

		return row;
	}

	private Element emptyStateMessage(String headline, String detail) {
		Panel wrapper = Panel.column(Theme.GAP_TIGHT);
		wrapper.getStyle()
				.width(Size.FULL)
				.height(Size.GROW)
				.padding(Theme.GAP_LOOSE * 2f);

		wrapper.setLayout(FlexLayout.column().gap(Theme.GAP_TIGHT)
				.justify(FlexLayout.Justify.CENTER).align(FlexLayout.Align.CENTER));

		Text head = Text.of(headline, Fonts.medium);
		head.align(Text.Alignment.CENTER);
		head.getStyle().textColor(Theme.TEXT_MUTED).width(Size.FULL);

		Text sub = Text.of(detail, Fonts.small);
		sub.align(Text.Alignment.CENTER);
		sub.getStyle().textColor(Theme.TEXT_FAINT).width(Size.FULL);

		wrapper.addAll(head, sub);

		return wrapper;
	}

	/**
	 * A saved server's row plus its collapsible details section, wrapped together so the whole
	 * card slides and fades as one unit in the list.
	 */
	private Element savedServerEntry(ServerData server, int index) {
		Panel card = Panel.column(0f);
		card.getStyle().width(Size.FULL).cornerRadius(Theme.RADIUS).overflow(Style.Overflow.HIDDEN);
		card.setUserData(server);

		boolean expanded = server == this.expandedSaved;

		Panel header = savedServerHeader(server, index, expanded);
		Element details = savedServerDetails(server);

		card.addAll(header, details);

		applyExpansion(details, expanded, server == this.justToggledSaved);

		header.onClick(element -> toggleSavedExpansion(server));

		return card;
	}

	private Panel savedServerHeader(ServerData server, int index, boolean expanded) {
		Panel row = Panel.row(Theme.GAP);
		row.setLayout(FlexLayout.row().gap(Theme.GAP).align(FlexLayout.Align.CENTER));
		row.getStyle()
				.width(Size.FULL)
				.height(42f)
				.padding(Theme.GAP, Theme.GAP)
				.background(rowBackground(index, expanded))
				.hoverBackground(expanded ? Theme.SURFACE_ACTIVE : Theme.SURFACE_HOVER)
				.transitionBackground(Theme.HOVER);

		applyCardCorners(row, true, expanded);

		row.add(iconWithFrame(() -> ServerIconLoader.forBase64(server.getBase64EncodedIconData())));

		Panel info = Panel.column(1f);
		info.getStyle().width(Size.GROW).overflow(Style.Overflow.HIDDEN);

		Text name = Text.of(server.serverName, Fonts.medium);
		name.getStyle().textColor(Theme.TEXT).width(Size.FULL);

		Text motd = Text.live(() -> motdOf(server), Fonts.small);
		motd.setWrap(true);
		motd.setMaxLines(2);
		motd.setLineSpacing(1f);
		motd.getStyle().width(Size.FULL);

		info.addAll(name, motd);

		row.add(info);
		row.add(statusColumn(server));
		row.add(expandChevron(expanded));

		row.setFocusable(true);

		return row;
	}

	private MatchaColor rowBackground(int index, boolean expanded) {
		if (expanded) return Theme.SURFACE_ACTIVE;

		return index % 2 == 0 ? MatchaColor.TRANSPARENT : MatchaColor.rgba(255, 255, 255, 6);
	}

	/**
	 * Rounds only the corners a header or details panel actually shares with the card's own
	 * rounded outline, leaving the ones it does not touch square.
	 *
	 * <p>The outer card clips to {@link Theme#RADIUS} with {@code overflow(HIDDEN)}, but overflow
	 * clipping is a rectangular scissor test -- it crops a child's background to the card's
	 * bounding box, not to the card's rounded silhouette. A header or details panel that fills
	 * the card and paints its own square-cornered background therefore has its corners cropped
	 * to a right angle by the scissor before the card's own rounding ever gets a say, which is
	 * why every row looked squared off despite the card itself being rounded. Matching each
	 * child's corner radii to the piece of the outline it actually forms fixes that: the header
	 * rounds its top corners when collapsed (and all four when there is no details panel showing
	 * beneath it), the details panel rounds only its bottom corners since it is always the last
	 * thing in the card.
	 */
	private void applyCardCorners(Element panel, boolean isHeader, boolean expanded) {
		float radius = Theme.RADIUS;

		if (isHeader) {
			panel.getStyle().cornerRadii(radius, radius, expanded ? 0f : radius, expanded ? 0f : radius);
		} else {
			panel.getStyle().cornerRadii(0f, 0f, radius, radius);
		}
	}

	/** A small up/down caret marking a row as expandable, flipping direction when open. */
	private Element expandChevron(boolean expanded) {
		Text chevron = Text.of(expanded ? "▴" : "▾", Fonts.small);
		chevron.getStyle().textColor(Theme.TEXT_FAINT).width(10f);

		return chevron;
	}

	/**
	 * The details panel for a saved server: full address, live status, everything the mappings
	 * know if the address is recognised, and the row's actions (Join, Edit, Delete) moved in
	 * from what used to be a screen-wide action bar.
	 */
	private Element savedServerDetails(ServerData server) {
		Panel details = Panel.column(Theme.GAP);
		details.getStyle()
				.width(Size.FULL)
				.padding(Insets.of(Theme.GAP, Theme.GAP_LOOSE, Theme.GAP_LOOSE, Theme.GAP_LOOSE))
				.background(MatchaColor.rgba(0, 0, 0, 55));

		applyCardCorners(details, false, true);

		details.add(addressRow(server.serverIP));

		ServerEntry recognized = ServerDetector.matchAddress(server.serverIP);

		if (recognized != null) {
			details.add(recognizedDetails(recognized));
		}

		Panel actions = Panel.row(Theme.GAP);
		actions.getStyle().width(Size.FULL).margin(Insets.of(Theme.GAP, 0f, 0f, 0f));

		Button join = Button.primary("Join Server", b -> connectToServer(server));
		join.getStyle().width(Size.GROW);

		Button edit = Button.surface("Edit", b -> openEditServer(server));
		edit.getStyle().width(90f);

		Button delete = Button.surface("Delete", b -> requestDelete(server));
		delete.setVariant(Button.Variant.DANGER);
		delete.getStyle().width(90f);

		actions.addAll(join, edit, delete);

		details.add(actions);

		return details;
	}

	private Element addressRow(String address) {
		Text text = Text.of("Address: " + address, Fonts.small);
		text.getStyle().textColor(Theme.TEXT_MUTED).width(Size.FULL);

		return text;
	}

	/** Every detail the bundled mappings have for a recognised server. */
	private Element recognizedDetails(ServerEntry entry) {
		Panel column = Panel.column(2f);
		column.getStyle().width(Size.FULL);

		if (entry.getDescription() != null) {
			Text description = Text.of(entry.getDescription(), Fonts.small);
			description.setWrap(true);
			description.setMaxLines(3);
			description.getStyle().textColor(Theme.TEXT).width(Size.FULL);

			column.add(description);
		}

		StringBuilder meta = new StringBuilder();

		if (!entry.getGameTypes().isEmpty()) {
			meta.append(String.join(", ", entry.getGameTypes()));
		}

		if (entry.getPrimaryRegion() != null) {
			if (meta.length() > 0) meta.append("  ·  ");
			meta.append(entry.getPrimaryRegion());
		}

		if (!entry.getMinecraftVersions().isEmpty()) {
			if (meta.length() > 0) meta.append("  ·  ");
			meta.append(String.join(", ", entry.getMinecraftVersions()));
		}

		if (meta.length() > 0) {
			Text metaText = Text.of(meta.toString(), Fonts.small);
			metaText.getStyle().textColor(Theme.TEXT_MUTED).width(Size.FULL);

			column.add(metaText);
		}

		if (entry.getWebsite() != null) {
			Text website = Text.of(entry.getWebsite(), Fonts.small);
			website.getStyle().textColor(Theme.MATCHA_BRIGHT).width(Size.FULL);

			column.add(website);
		}

		if (entry.getDiscordUrl() != null) {
			Text discord = Text.of(entry.getDiscordUrl(), Fonts.small);
			discord.getStyle().textColor(Theme.MATCHA_BRIGHT).width(Size.FULL);

			column.add(discord);
		}

		return column;
	}

	private void toggleSavedExpansion(ServerData server) {
		this.expandedSaved = this.expandedSaved == server ? null : server;
		this.justToggledSaved = server;

		if (this.expandedSaved == server) {
			requestPing(server);
		}

		populateSavedList(false);
		invalidateLayout();
	}

	/**
	 * Collapses to zero height with its content clipped, expands to its natural height. Measured
	 * once at natural width with an unconstrained height so the animation has a real target to
	 * ease towards instead of guessing a fixed number that would clip taller detail blocks.
	 *
	 * <p>Rows are rebuilt from scratch on every toggle -- see {@link #populateSavedList} -- which
	 * means every detail panel here is a brand new {@link Element} with no animation in flight
	 * from a previous frame to continue. {@code animatingRow} is the one row whose state just
	 * changed; it is seeded collapsed and then eased open (or the reverse), which is what actually
	 * produces the slide. Every other row snaps straight to its resting state -- there is nothing
	 * to animate away from for a card that has been sitting collapsed the whole time.
	 */
	private void applyExpansion(Element details, boolean expanded, boolean animatingRow) {
		float naturalHeight = details.measure(contentWidth() - LIST_INSET * 2f, -1f)[1];

		details.getStyle().overflow(Style.Overflow.HIDDEN);

		if (animatingRow) {
			// Seed at the state being left, then ease towards the new one.
			details.getStyle().animateHeight(expanded ? 0f : naturalHeight, Theme.PANEL);
			details.getStyle().getAnimatedHeight().set(expanded ? naturalHeight : 0f);

			details.getStyle().transitionOpacity(Transition.NONE).opacity(expanded ? 0f : 1f);
			details.getStyle().transitionOpacity(Theme.FADE).opacity(expanded ? 1f : 0f);
		} else {
			details.getStyle().animateHeight(expanded ? naturalHeight : 0f, Transition.NONE);
			details.getStyle().transitionOpacity(Transition.NONE).opacity(expanded ? 1f : 0f);
		}
	}

	/** A server icon inside a subtle bordered plate, so it reads as a slot even before it loads. */
	private Element iconWithFrame(java.util.function.Supplier<net.minecraft.util.ResourceLocation> supplier) {
		Panel frame = new Panel();
		frame.getStyle()
				.size(34f, 34f)
				.cornerRadius(Theme.RADIUS_SMALL + 1f)
				.border(1f, Theme.BORDER)
				.hoverBorder(Theme.BORDER_STRONG)
				.transition(Theme.HOVER);

		Icon icon = new Icon(supplier);
		icon.setCornerRadius(Theme.RADIUS_SMALL);
		icon.getStyle().size(32f, 32f).at(1f, 1f);

		frame.add(icon);

		return frame;
	}

	/** The right-hand column: ping given the visual lead, population secondary beneath it. */
	private Panel statusColumn(ServerData server) {
		Panel status = Panel.column(1f);
		status.getStyle().width(96f);

		Text ping = Text.live(() -> pingOf(server), Fonts.medium).align(Text.Alignment.RIGHT);
		ping.setColorSupplier(() -> pingColor(server));
		ping.getStyle().width(Size.FULL);

		Text players = Text.live(() -> populationOf(server), Fonts.small).align(Text.Alignment.RIGHT);
		players.getStyle().textColor(Theme.TEXT_MUTED).width(Size.FULL);

		status.addAll(ping, players);

		return status;
	}

	private Element lanServerRow(LanServerDetector.LanServer lanServer) {
		Panel row = Panel.row(Theme.GAP);
		row.setLayout(FlexLayout.row().gap(Theme.GAP).align(FlexLayout.Align.CENTER));
		row.getStyle()
				.width(Size.FULL)
				.height(28f)
				.padding(Theme.GAP, Theme.GAP)
				.cornerRadius(Theme.RADIUS)
				.hoverBackground(Theme.SURFACE_HOVER)
				.transitionBackground(Theme.HOVER);

		Text name = Text.of(lanServer.getServerMotd(), Fonts.medium);
		name.getStyle().width(Size.GROW).textColor(Theme.TEXT);

		Text address = Text.of("LAN", Fonts.small);
		address.getStyle().textColor(Theme.MATCHA_BRIGHT);

		row.addAll(name, address);

		row.setFocusable(true);
		row.onClick(element -> connectToServer(new ServerData(
				lanServer.getServerMotd(), lanServer.getServerIpPort(), true)));

		return row;
	}

	/**
	 * Background pool the actual ping call runs on. {@link OldServerPinger#ping} resolves the
	 * host with a blocking {@code InetAddress.getByName} and opens a socket before it returns --
	 * calling it directly from {@code initGui} or a list repopulate stalls the render thread for
	 * as long as DNS and the connection attempt take, once per server. Vanilla's own server list
	 * dodges exactly this by submitting through a matching pool
	 * ({@code ServerListEntryNormal.field_148302_b}) rather than calling {@code ping} inline.
	 *
	 * <p>Sized well past what 5 threads could offer: only {@code createNetworkManagerAndConnect}
	 * inside {@code ping()} actually runs on this pool's threads (a blocking DNS lookup + TCP
	 * connect) -- the server-info/pong exchange that follows is handled asynchronously by Netty
	 * and drained every tick via {@link #pingPendingNetworks}, off this pool entirely. A server
	 * ranked behind the first few in the queue previously had its {@code ping()} call sitting
	 * unstarted while {@link #PING_TIMEOUT_MILLIS} ran out on it, since nothing let it so much as
	 * begin connecting. These are lightweight blocking-connect threads, not CPU-bound work, so a
	 * much larger pool costs little and lets far more servers start connecting concurrently.
	 */
	private static final ExecutorService PING_POOL = java.util.concurrent.Executors.newFixedThreadPool(64,
			new ThreadFactoryBuilder().setNameFormat("Matcha Server Pinger #%d").setDaemon(true).build());

	/**
	 * Dedicated single-thread scheduler for the ping watchdog (see {@link #requestPing}), kept
	 * separate from {@link #PING_POOL}. A watchdog sharing the same pool as the blocking pings it
	 * is meant to time out queues behind them once every pool thread is stuck in a slow connect
	 * -- exactly the scenario {@link #PING_TIMEOUT_MILLIS} exists to bound -- so it fires late or
	 * not at all instead of at its scheduled delay. This thread never runs ping work itself, so
	 * it always has room to fire watchdogs on time.
	 */
	private static final ScheduledExecutorService PING_WATCHDOG = new ScheduledThreadPoolExecutor(1,
			new ThreadFactoryBuilder().setNameFormat("Matcha Server Pinger Watchdog").setDaemon(true).build());

	/**
	 * How long a single ping is allowed before it is treated as failed. {@code NetworkManager}'s
	 * connect call has no timeout of its own -- see {@code createNetworkManagerAndConnect}, whose
	 * bootstrap never sets {@code ChannelOption.CONNECT_TIMEOUT_MILLIS} -- so an unreachable or
	 * firewalled host can block one of the pool's threads for as long as the OS-level TCP connect
	 * timeout takes, which is often well over a minute. Enough bad servers (routine on the public
	 * browser, where dead entries are common) would otherwise exhaust the pool and leave every
	 * later ping queued behind them indefinitely.
	 */
	private static final long PING_TIMEOUT_MILLIS = 2000L;

	private void requestPing(ServerData server) {
		server.pingToServer = -2L;
		server.serverMOTD = "Pinging...";

		Future<?> future = PING_POOL.submit(() -> {
			try {
				this.pinger.ping(server);
			} catch (Exception e) {
				server.pingToServer = -1L;
				server.serverMOTD = EnumChatFormatting.DARK_RED + "Can't connect to server.";
			}
		});

		// The watchdog cannot interrupt a thread stuck inside a blocking Netty connect, but it
		// can stop the UI waiting on it and free the *logical* slot: cancelling a Future that has
		// already started running does not stop the underlying task, yet marking the row failed
		// here means the player is not left staring at "Pinging..." forever, and a future ping
		// pool grown to size later will not queue new work behind this one from the UI's
		// perspective.
		PING_WATCHDOG.schedule(() -> {
			if (!future.isDone() && server.pingToServer == -2L) {
				server.pingToServer = -1L;
				server.serverMOTD = EnumChatFormatting.DARK_RED + "Timed out.";
			}
		}, PING_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
	}

	private void refreshSaved() {
		this.pinger.clearPendingNetworks();
		this.savedServers.loadServerList();
		this.expandedSaved = null;

		for (int i = 0; i < this.savedServers.countServers(); i++) {
			requestPing(this.savedServers.getServerData(i));
		}

		populateSavedList();
		invalidateLayout();
	}

	// --- Add / edit / direct connect --------------------------------------------------------

	private void openAddServer() {
		this.mc.displayGuiScreen(new GuiScreenAddServerMatcha(this, new ServerData(
				I18n.format("selectServer.defaultName", new Object[0]), "", false), false));
	}

	private void openEditServer(ServerData original) {
		ServerData copy = new ServerData(original.serverName, original.serverIP, false);
		copy.copyFrom(original);

		this.mc.displayGuiScreen(new GuiScreenAddServerMatcha(this, copy, true).editing(original));
	}

	private void openDirectConnect() {
		this.mc.displayGuiScreen(new GuiScreenAddServerMatcha(this,
				new ServerData(I18n.format("selectServer.defaultName", new Object[0]), "", false), false)
				.asDirectConnect());
	}

	/** Called by {@link GuiScreenAddServerMatcha} once the user confirms adding a new server. */
	void onServerAdded(ServerData server) {
		this.savedServers.addServerData(server);
		this.savedServers.saveServerList();

		populateSavedList();
		invalidateLayout();

		this.mc.displayGuiScreen(this);
	}

	/** Called once the user confirms editing the server passed to {@link #openEditServer}. */
	void onServerEdited(ServerData original, ServerData edited) {
		original.serverName = edited.serverName;
		original.serverIP = edited.serverIP;
		original.copyFrom(edited);
		this.savedServers.saveServerList();

		populateSavedList();
		invalidateLayout();

		this.mc.displayGuiScreen(this);
	}

	/** Called once the user confirms a direct connection, bypassing the saved list entirely. */
	void onDirectConnect(ServerData server) {
		this.mc.displayGuiScreen(this);
		connectToServer(server);
	}

	void onAddServerCancelled() {
		this.mc.displayGuiScreen(this);
	}

	/** Shared with {@link GuiScreenAddServerMatcha} so it need not rebuild the cubemap buffer. */
	MatchaPanorama getPanorama() {
		return this.panorama;
	}

	private void requestDelete(ServerData server) {
		int index = indexOfSaved(server);

		if (index < 0) return;

		this.pendingDelete = server;
		this.pendingDeleteIndex = index;

		this.mc.displayGuiScreen(new MatchaDeleteServerScreen(this, server));
	}

	private int indexOfSaved(ServerData server) {
		for (int i = 0; i < this.savedServers.countServers(); i++) {
			if (this.savedServers.getServerData(i) == server) return i;
		}

		return -1;
	}

	/** Called by {@link MatchaDeleteServerScreen} once the user confirms the deletion. */
	void onServerDeleteConfirmed(ServerData server) {
		if (this.pendingDelete == server && this.pendingDeleteIndex >= 0) {
			this.savedServers.removeServerData(this.pendingDeleteIndex);
			this.savedServers.saveServerList();

			if (this.expandedSaved == this.pendingDelete) {
				this.expandedSaved = null;
			}

			populateSavedList();
			invalidateLayout();
		}

		this.pendingDelete = null;
		this.pendingDeleteIndex = -1;

		this.mc.displayGuiScreen(this);
	}

	/** Called by {@link MatchaDeleteServerScreen} if the user backs out instead. */
	void onServerDeleteCancelled() {
		this.pendingDelete = null;
		this.pendingDeleteIndex = -1;

		this.mc.displayGuiScreen(this);
	}

	// --- "Public Servers" -------------------------------------------------------------------

	private Element buildPublicPane() {
		Panel pane = Panel.column(Theme.GAP);
		pane.getStyle().width(Size.FULL).height(Size.GROW);

		this.publicSearchField = new TextField(this.publicQuery, value -> {
			this.publicQuery = value;
			this.publicPage = 0;

			populatePublicList();
			invalidateLayout();
		});
		this.publicSearchField.setPlaceholder("Search public servers...");
		// Matches the server list right below it -- same corner radius, same dark fill -- so the
		// search box reads as part of the same panel rather than a plain text field dropped on
		// top of it.
		this.publicSearchField.getStyle()
				.width(Size.FULL)
				.cornerRadius(Theme.RADIUS)
				.background(MatchaColor.rgba(0, 0, 0, 45))
				.hoverBackground(MatchaColor.rgba(0, 0, 0, 65));

		this.publicList = new ScrollBox(Theme.GAP_TIGHT);
		this.publicList.getStyle()
				.width(Size.FULL)
				.height(Size.GROW)
				.padding(LIST_INSET)
				.cornerRadius(Theme.RADIUS)
				.background(MatchaColor.rgba(0, 0, 0, 45));

		this.publicPagerBar = Panel.row(Theme.GAP_LOOSE);
		this.publicPagerBar.setLayout(FlexLayout.row().gap(Theme.GAP_LOOSE).align(FlexLayout.Align.CENTER));
		this.publicPagerBar.getStyle().width(Size.FULL).padding(Theme.GAP_TIGHT, 0f);

		pane.add(this.publicSearchField);
		pane.add(this.publicList);
		pane.add(this.publicPagerBar);

		populatePublicList();

		return pane;
	}

	private List<ServerEntry> matchingPublicServers;

	/**
	 * Live ping state for public servers, keyed by mappings id so paging back to a server
	 * already shown does not re-ping it. Populated the same way saved servers are: an ephemeral
	 * {@link ServerData} pointed at the entry's primary address, fed to {@link OldServerPinger}.
	 */
	private final Map<String, ServerData> publicServerPings = new HashMap<>();

	private ServerData publicServerData(ServerEntry entry) {
		ServerData data = this.publicServerPings.get(entry.getId());

		if (data == null) {
			data = new ServerData(entry.getName(), entry.getPrimaryAddress(), false);
			this.publicServerPings.put(entry.getId(), data);
		}

		if (!data.field_78841_f) {
			data.field_78841_f = true;

			requestPing(data);
		}

		return data;
	}

	private List<ServerEntry> matchingPublicServers() {
		if (this.matchingPublicServers == null) {
			this.matchingPublicServers = ServerDetector.search(this.publicQuery);
		}

		return this.matchingPublicServers;
	}

	private int publicPageCount() {
		int total = matchingPublicServers().size();

		return Math.max(1, (total + PUBLIC_PAGE_SIZE - 1) / PUBLIC_PAGE_SIZE);
	}

	/** Refreshing the whole list: rows fade in, scroll resets, the list itself cross-fades. */
	private void populatePublicList() {
		populatePublicList(true);
	}

	/**
	 * @param fadeInRows false when this repopulate is only reflecting one row's expand/collapse
	 * toggle. In that case the scroll position and the list's own fade are left alone too --
	 * none of that makes sense for a change confined to a single row, and resetting the scroll
	 * in particular would yank the list back to the top every time a card is opened.
	 */
	private void populatePublicList(boolean fadeInRows) {
		this.matchingPublicServers = null;

		this.publicList.clearChildren();

		if (fadeInRows) {
			this.publicList.resetScroll();

			// The page change itself gets the same fade the tab switch and search do, so paging
			// never reads as an abrupt jump-cut even though the rows underneath swap instantly.
			this.publicList.getStyle().transitionOpacity(Transition.NONE).opacity(0f);
			this.publicList.getStyle().transitionOpacity(Theme.FADE).opacity(1f);
		}

		List<ServerEntry> matches = matchingPublicServers();

		this.publicPage = Math.max(0, Math.min(this.publicPage, publicPageCount() - 1));

		populatePublicPager(matches.size());

		if (matches.isEmpty()) {
			this.publicList.add(emptyStateMessage(
					"No servers match your search.",
					"Try a different name or keyword."));

			this.justToggledPublicId = null;

			return;
		}

		int start = this.publicPage * PUBLIC_PAGE_SIZE;
		int end = Math.min(matches.size(), start + PUBLIC_PAGE_SIZE);

		for (int i = start; i < end; i++) {
			Element entry = publicServerEntry(matches.get(i), i - start);

			this.publicList.add(fadeInRows ? fadeInEntry(entry, i - start) : entry);
		}

		this.justToggledPublicId = null;
	}

	private Element publicServerEntry(ServerEntry entry, int rowIndex) {
		Panel card = Panel.column(0f);
		card.getStyle().width(Size.FULL).cornerRadius(Theme.RADIUS).overflow(Style.Overflow.HIDDEN);

		boolean expanded = entry.getId().equals(this.expandedPublicId);

		Panel header = publicServerHeader(entry, rowIndex, expanded);
		Element details = publicServerDetails(entry);

		card.addAll(header, details);

		applyExpansion(details, expanded, entry.getId().equals(this.justToggledPublicId));

		header.onClick(element -> togglePublicExpansion(entry));

		return card;
	}

	private Panel publicServerHeader(ServerEntry entry, int rowIndex, boolean expanded) {
		ServerData server = publicServerData(entry);

		Panel row = Panel.row(Theme.GAP);
		row.setLayout(FlexLayout.row().gap(Theme.GAP).align(FlexLayout.Align.CENTER));
		row.getStyle()
				.width(Size.FULL)
				.height(42f)
				.padding(Theme.GAP, Theme.GAP)
				.background(rowBackground(rowIndex, expanded))
				.hoverBackground(expanded ? Theme.SURFACE_ACTIVE : Theme.SURFACE_HOVER)
				.transitionBackground(Theme.HOVER);

		applyCardCorners(row, true, expanded);

		// The icon comes back on the ping response itself, the same way vanilla's server list
		// gets it -- not from the bundled mappings, which only carry a marketing logo hosted
		// elsewhere.
		row.add(iconWithFrame(() -> ServerIconLoader.forBase64(server.getBase64EncodedIconData())));

		Panel info = Panel.column(1f);
		info.getStyle().width(Size.GROW).overflow(Style.Overflow.HIDDEN);

		Text name = Text.of(entry.getName(), Fonts.medium);
		name.getStyle().textColor(Theme.TEXT).width(Size.FULL);

		Text motd = Text.live(() -> motdOf(server), Fonts.small);
		motd.setWrap(true);
		motd.setMaxLines(2);
		motd.setLineSpacing(1f);
		motd.getStyle().width(Size.FULL);

		info.addAll(name, motd);

		row.add(info);
		row.add(statusColumn(server));
		row.add(expandChevron(expanded));

		row.setFocusable(true);

		return row;
	}

	private Element publicServerDetails(ServerEntry entry) {
		ServerData server = publicServerData(entry);

		Panel details = Panel.column(Theme.GAP);
		details.getStyle()
				.width(Size.FULL)
				.padding(Insets.of(Theme.GAP, Theme.GAP_LOOSE, Theme.GAP_LOOSE, Theme.GAP_LOOSE))
				.background(MatchaColor.rgba(0, 0, 0, 55));

		applyCardCorners(details, false, true);

		details.add(addressRow(entry.getPrimaryAddress()));

		// Public entries always come straight from the mappings, so this is unconditional here --
		// unlike the saved tab, where a server may or may not be one the mappings recognise.
		details.add(recognizedDetails(entry));

		Panel actions = Panel.row(Theme.GAP);
		actions.getStyle().width(Size.FULL).margin(Insets.of(Theme.GAP, 0f, 0f, 0f));

		Button join = Button.primary("Join Server", b -> connectToServer(server));
		join.getStyle().width(Size.GROW);

		details.add(actions);
		actions.add(join);

		return details;
	}

	private void togglePublicExpansion(ServerEntry entry) {
		this.expandedPublicId = entry.getId().equals(this.expandedPublicId) ? null : entry.getId();
		this.justToggledPublicId = entry.getId();

		populatePublicList(false);
		invalidateLayout();
	}

	/**
	 * Rebuilds the pager's buttons and label in place. This has to run every time the page
	 * changes, not just once when the pane is first built: {@code Next}'s enabled state and the
	 * "Page X of Y" label are only ever correct for the page they were built against, and with a
	 * fixed pager built once up front, clicking Next kept advancing {@code publicPage} and
	 * refreshing the row list underneath while the pager itself -- including whether Next still
	 * had anything to enable -- stayed frozen at page 1, which is why paging looked like it
	 * silently stopped working.
	 */
	private void populatePublicPager(int total) {
		this.publicPagerBar.clearChildren();

		int pages = publicPageCount();

		Button previous = Button.surface("< Prev", b -> {
			if (this.publicPage > 0) {
				this.publicPage--;

				populatePublicList();
				invalidateLayout();
			}
		});
		previous.getStyle().width(90f);
		previous.setEnabled(this.publicPage > 0);

		Text pageLabel = Text.of(String.format(Locale.ROOT, "Page %d of %d  ·  %d servers",
				this.publicPage + 1, pages, total), Fonts.small);
		pageLabel.align(Text.Alignment.CENTER);
		pageLabel.getStyle().textColor(Theme.TEXT_MUTED).width(Size.GROW);

		Button next = Button.surface("Next >", b -> {
			if (this.publicPage < publicPageCount() - 1) {
				this.publicPage++;

				populatePublicList();
				invalidateLayout();
			}
		});
		next.getStyle().width(90f);
		next.setEnabled(this.publicPage < pages - 1);

		this.publicPagerBar.addAll(previous, pageLabel, next);
	}

	// --- Footer -----------------------------------------------------------------------------

	private Element buildFooter() {
		Panel bar = Panel.row(Theme.GAP);
		bar.getStyle().width(Size.pixels(contentWidth())).maxWidth(CONTENT_MAX_WIDTH);

		Button back = Button.ghost(I18n.format("gui.cancel", new Object[0]),
				b -> this.mc.displayGuiScreen(this.parentScreen));
		back.getStyle().width(Size.GROW);

		bar.add(back);

		return bar;
	}

	// --- Server data helpers ----------------------------------------------------------------

	private String motdOf(ServerData server) {
		if (server.serverMOTD == null || server.serverMOTD.isEmpty()) return "";

		return server.serverMOTD;
	}

	private String populationOf(ServerData server) {
		return server.populationInfo == null ? "" : server.populationInfo;
	}

	private String pingOf(ServerData server) {
		if (!server.field_78841_f) return "";
		if (server.pingToServer == -2L) return "Pinging...";
		if (server.pingToServer < 0L) return "(no connection)";

		return server.pingToServer + "ms";
	}

	private MatchaColor pingColor(ServerData server) {
		if (!server.field_78841_f || server.pingToServer == -2L) return Theme.TEXT_FAINT;
		if (server.pingToServer < 0L) return Theme.DANGER;
		if (server.pingToServer < 150L) return Theme.MATCHA_BRIGHT;
		if (server.pingToServer < 600L) return MatchaColor.hex("#E0C34A");

		return Theme.DANGER;
	}

	// --- Connecting -------------------------------------------------------------------------

	private void connectToServer(ServerData server) {
		this.mc.displayGuiScreen(new GuiConnecting(this, this.mc, server));
	}

	// --- Per-frame updates --------------------------------------------------------------------

	@Override
	public void updateScreen() {
		super.updateScreen();

		if (this.lanServerList != null && this.lanServerList.getWasUpdated()) {
			this.lanServerList.setWasNotUpdated();

			if (this.activeTab == Tab.SAVED && this.savedList != null) {
				populateSavedList();
				invalidateLayout();
			}
		}

		this.pinger.pingPendingNetworks();

		if (this.panorama != null) {
			this.panorama.tick();
		}
	}

	@Override
	public void onGuiClosed() {
		super.onGuiClosed();

		Keyboard.enableRepeatEvents(false);

		if (this.lanServerDetector != null) {
			this.lanServerDetector.interrupt();
			this.lanServerDetector = null;
		}

		this.pinger.clearPendingNetworks();
	}

	@Override
	protected void renderBackdrop(int mouseX, int mouseY, float partialTicks) {
		if (this.panorama != null && MatchaPanorama.texturesPresent()) {
			this.panorama.render(partialTicks);
		} else {
			ScaledResolution resolution = new ScaledResolution(this.mc);

			Draw.rect(0f, 0f, resolution.getScaledWidth(), resolution.getScaledHeight(),
					MatchaPanorama.fallbackColor());
		}

		ScaledResolution resolution = new ScaledResolution(this.mc);

		Draw.rect(0f, 0f, resolution.getScaledWidth(), resolution.getScaledHeight(),
				MatchaColor.rgba(8, 10, 8, 150));
	}

	@Override
	protected void keyTyped(char typedChar, int keyCode) {
		if (keyCode == Keyboard.KEY_ESCAPE && getFocusManager().getFocused() == null) {
			this.mc.displayGuiScreen(this.parentScreen);

			return;
		}

		super.keyTyped(typedChar, keyCode);
	}
}
