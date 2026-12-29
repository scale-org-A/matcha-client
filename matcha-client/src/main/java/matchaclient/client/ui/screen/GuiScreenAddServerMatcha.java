package matchaclient.client.ui.screen;

import matchaclient.client.render.Draw;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.render.font.Fonts;
import matchaclient.client.ui.Theme;
import matchaclient.client.ui.anim.Transition;
import matchaclient.client.ui.core.Element;
import matchaclient.client.ui.core.Insets;
import matchaclient.client.ui.core.Size;
import matchaclient.client.ui.core.Style;
import matchaclient.client.ui.layout.FlexLayout;
import matchaclient.client.ui.widget.Button;
import matchaclient.client.ui.widget.Panel;
import matchaclient.client.ui.widget.Text;
import matchaclient.client.ui.widget.TextField;

import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.resources.I18n;

/**
 * The dialog used to add a server, edit one, or direct-connect, all sharing the same name/IP
 * fields -- only the title and which callback fires on confirm differ.
 *
 * <p>A single class covers all three of vanilla's separate screens ({@code GuiScreenAddServer}
 * and {@code GuiScreenServerList}) because the fields and layout are otherwise identical; direct
 * connect just skips the name field and never writes to the saved list.
 */
public final class GuiScreenAddServerMatcha extends MatchaScreen {
	private final MatchaMultiplayerScreen owner;
	private final ServerData server;
	private final boolean editing;
	private final MatchaPanorama panorama;

	/** The saved server this dialog is editing a copy of, so confirming can write back to it. */
	private ServerData editingOriginal;

	private boolean directConnect;

	private TextField nameField;
	private TextField ipField;
	private Button confirmButton;

	public GuiScreenAddServerMatcha(MatchaMultiplayerScreen owner, ServerData server, boolean editing) {
		this.owner = owner;
		this.server = server;
		this.editing = editing;
		this.panorama = owner.getPanorama();
	}

	/** Supplies the saved server being edited, so {@link #confirm()} can write the changes back. */
	public GuiScreenAddServerMatcha editing(ServerData original) {
		this.editingOriginal = original;

		return this;
	}

	/** Switches this dialog into direct-connect mode: no name field, no saved-list write. */
	public GuiScreenAddServerMatcha asDirectConnect() {
		this.directConnect = true;

		return this;
	}

	@Override
	protected Element buildContent() {
		Panel root = new Panel(FlexLayout.column().gap(Theme.GAP_LOOSE).align(FlexLayout.Align.CENTER));
		root.getStyle().width(Size.FULL).height(Size.FULL).padding(40f);

		Panel card = Panel.column(Theme.GAP_TIGHT);
		card.getStyle()
				.width(340f)
				.cornerRadius(Theme.RADIUS_LARGE)
				.background(Theme.SURFACE)
				.border(1f, Theme.BORDER)
				.padding(Theme.PADDING * 2.5f, Theme.PADDING * 2.5f);

		// Fades in on open rather than appearing instantly, matching every other pane swap in
		// the multiplayer screen this dialog is opened from.
		card.getStyle().transitionOpacity(Transition.NONE).opacity(0f);
		card.getStyle().transitionOpacity(Theme.FADE).opacity(1f);
		card.enterFrom(-6f, Theme.PANEL);

		Text title = Text.of(titleText(), Fonts.heading);
		title.align(Text.Alignment.CENTER);
		title.getStyle().textColor(Theme.TEXT).width(Size.FULL)
				.margin(Insets.of(0f, 0f, Theme.GAP_LOOSE, 0f));

		card.add(title);

		if (!this.directConnect) {
			card.add(fieldGroup(I18n.format("addServer.enterName", new Object[0]),
					this.nameField = new TextField(this.server.serverName, value -> {
						this.server.serverName = value;

						updateConfirmEnabled();
					})));
		}

		this.ipField = new TextField(this.server.serverIP, value -> {
			this.server.serverIP = value;

			updateConfirmEnabled();
		});

		card.add(fieldGroup(I18n.format("addServer.enterIp", new Object[0]), this.ipField));

		card.add(buildButtonRow());

		root.add(card);

		return root;
	}

	/** A label and its field, kept as one visual unit with looser spacing to the next group. */
	private Element fieldGroup(String label, TextField field) {
		Panel group = Panel.column(Theme.GAP_TIGHT);
		group.getStyle().width(Size.FULL).margin(Insets.of(0f, 0f, Theme.GAP, 0f));

		Text labelText = Text.of(label, Fonts.small);
		labelText.getStyle().textColor(Theme.TEXT_MUTED).width(Size.FULL);

		field.getStyle().width(Size.FULL);

		group.addAll(labelText, field);

		return group;
	}

	private String titleText() {
		if (this.directConnect) return I18n.format("selectServer.direct", new Object[0]);
		if (this.editing) return I18n.format("selectServer.edit", new Object[0]);

		return I18n.format("addServer.title", new Object[0]);
	}

	private Element buildButtonRow() {
		Panel row = Panel.row(Theme.GAP);
		row.getStyle().width(Size.FULL).margin(Insets.of(Theme.GAP_LOOSE, 0f, 0f, 0f));

		this.confirmButton = Button.primary(confirmLabel(), b -> confirm());
		this.confirmButton.getStyle().width(Size.GROW);

		Button cancel = Button.surface(I18n.format("gui.cancel", new Object[0]), b -> cancel());
		cancel.getStyle().width(Size.GROW);

		row.addAll(this.confirmButton, cancel);

		updateConfirmEnabled();

		return row;
	}

	private String confirmLabel() {
		if (this.directConnect) return I18n.format("selectServer.select", new Object[0]);

		return I18n.format("addServer.add", new Object[0]);
	}

	private boolean isValid() {
		boolean hasIp = this.server.serverIP != null && !this.server.serverIP.isEmpty();
		boolean hasName = this.directConnect
				|| (this.server.serverName != null && !this.server.serverName.isEmpty());

		return hasIp && hasName;
	}

	private void updateConfirmEnabled() {
		if (this.confirmButton != null) {
			this.confirmButton.setEnabled(isValid());
		}
	}

	private void confirm() {
		if (!isValid()) return;

		if (this.directConnect) {
			this.owner.onDirectConnect(this.server);
		} else if (this.editing) {
			this.owner.onServerEdited(this.editingOriginal, this.server);
		} else {
			this.owner.onServerAdded(this.server);
		}
	}

	private void cancel() {
		this.owner.onAddServerCancelled();
	}

	@Override
	public void updateScreen() {
		super.updateScreen();

		if (this.panorama != null) {
			this.panorama.tick();
		}
	}

	@Override
	protected void renderBackdrop(int mouseX, int mouseY, float partialTicks) {
		ScaledResolution resolution = new ScaledResolution(this.mc);

		if (this.panorama != null && MatchaPanorama.texturesPresent()) {
			this.panorama.render(partialTicks);
		} else {
			Draw.rect(0f, 0f, resolution.getScaledWidth(), resolution.getScaledHeight(),
					MatchaPanorama.fallbackColor());
		}

		Draw.rect(0f, 0f, resolution.getScaledWidth(), resolution.getScaledHeight(), Theme.BACKDROP);
	}
}
