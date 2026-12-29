package matchaclient.client.ui.screen;

import matchaclient.client.render.Draw;
import matchaclient.client.render.font.Fonts;
import matchaclient.client.ui.Theme;
import matchaclient.client.ui.anim.Transition;
import matchaclient.client.ui.core.Element;
import matchaclient.client.ui.core.Insets;
import matchaclient.client.ui.core.Size;
import matchaclient.client.ui.layout.FlexLayout;
import matchaclient.client.ui.widget.Button;
import matchaclient.client.ui.widget.Panel;
import matchaclient.client.ui.widget.Text;

import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.resources.I18n;

/**
 * The confirmation dialog shown before a saved server is removed, matching
 * {@link GuiScreenAddServerMatcha}'s card-on-panorama styling rather than vanilla's plain
 * {@code GuiYesNo}, so deleting a server looks like the rest of the multiplayer screen instead
 * of a jarring vanilla popup.
 */
public final class MatchaDeleteServerScreen extends MatchaScreen {
	private final MatchaMultiplayerScreen owner;
	private final ServerData server;
	private final MatchaPanorama panorama;

	public MatchaDeleteServerScreen(MatchaMultiplayerScreen owner, ServerData server) {
		this.owner = owner;
		this.server = server;
		this.panorama = owner.getPanorama();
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

		// Fades in on open rather than appearing instantly, matching GuiScreenAddServerMatcha.
		card.getStyle().transitionOpacity(Transition.NONE).opacity(0f);
		card.getStyle().transitionOpacity(Theme.FADE).opacity(1f);
		card.enterFrom(-6f, Theme.PANEL);

		Text title = Text.of(I18n.format("selectServer.deleteQuestion", new Object[0]), Fonts.heading);
		title.align(Text.Alignment.CENTER);
		title.getStyle().textColor(Theme.TEXT).width(Size.FULL)
				.margin(Insets.of(0f, 0f, Theme.GAP_LOOSE, 0f));

		card.add(title);

		String message = "'" + this.server.serverName + "' "
				+ I18n.format("selectServer.deleteWarning", new Object[0]);

		Text detail = Text.of(message, Fonts.small);
		detail.setWrap(true);
		detail.align(Text.Alignment.CENTER);
		detail.getStyle().textColor(Theme.TEXT_MUTED).width(Size.FULL)
				.margin(Insets.of(0f, 0f, Theme.GAP_LOOSE, 0f));

		card.add(detail);
		card.add(buildButtonRow());

		root.add(card);

		return root;
	}

	private Element buildButtonRow() {
		Panel row = Panel.row(Theme.GAP);
		row.getStyle().width(Size.FULL).margin(Insets.of(Theme.GAP_LOOSE, 0f, 0f, 0f));

		Button confirm = Button.surface(I18n.format("selectServer.deleteButton", new Object[0]),
				b -> confirm());
		confirm.setVariant(Button.Variant.DANGER);
		confirm.getStyle().width(Size.GROW);

		Button cancel = Button.surface(I18n.format("gui.cancel", new Object[0]), b -> cancel());
		cancel.getStyle().width(Size.GROW);

		row.addAll(confirm, cancel);

		return row;
	}

	private void confirm() {
		this.owner.onServerDeleteConfirmed(this.server);
	}

	private void cancel() {
		this.owner.onServerDeleteCancelled();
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
