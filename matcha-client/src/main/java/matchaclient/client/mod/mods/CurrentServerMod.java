package matchaclient.client.mod.mods;

import java.util.Locale;

import matchaclient.client.mod.config.Setting;
import matchaclient.client.mod.hud.TextHudMod;
import matchaclient.client.server.ServerDetector;
import matchaclient.client.server.ServerEntry;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

/**
 * Shows which server the player is connected to.
 *
 * <p>Recognised servers are named from the bundled mappings; anything else falls back to the
 * address that was connected to, so the element is never blank while online.
 */
public final class CurrentServerMod extends TextHudMod {
	/** What to show when the server is one of the recognised ones. */
	public enum NameStyle {
		NAME,
		ADDRESS,
		NAME_AND_ADDRESS
	}

	/** What to show when it is not recognised, or when the player is not on a server at all. */
	public enum UnknownStyle {
		ADDRESS,
		LABEL,
		HIDE
	}

	@Setting(id = "prefix", name = "Prefix", order = 1)
	public String prefix = "";

	@Setting(id = "suffix", name = "Suffix", order = 2)
	public String suffix = "";

	@Setting(id = "known_style", name = "Recognized Servers",
			description = "What to show when the server is in the mappings", order = 3)
	public NameStyle knownStyle = NameStyle.NAME;

	@Setting(id = "unknown_style", name = "Unrecognized Servers",
			description = "What to show for a server that is not in the mappings", order = 4)
	public UnknownStyle unknownStyle = UnknownStyle.ADDRESS;

	@Setting(id = "unknown_label", name = "Unrecognized Text",
			visibleIf = "unknown_style=LABEL", order = 5)
	public String unknownLabel = "Unknown Server";

	@Setting(id = "show_in_singleplayer", name = "Show In Singleplayer", order = 6)
	public boolean showInSingleplayer = true;

	@Setting(id = "singleplayer_label", name = "Singleplayer Text",
			visibleIf = "show_in_singleplayer", order = 7)
	public String singleplayerLabel = "Singleplayer";

	// Left unconditional: an address can appear either because a recognised server is shown
	// as one, or because an unrecognised server fell back to it, and a condition can only
	// depend on a single setting.
	@Setting(id = "hide_port", name = "Hide Port",
			description = "Drop the ':25565' from addresses", order = 8)
	public boolean hidePort = true;

	@Setting(id = "strip_subdomain", name = "Strip Subdomain",
			description = "Show 'hypixel.net' rather than 'mc.hypixel.net'", order = 9)
	public boolean stripSubdomain = false;

	@Setting(id = "lowercase", name = "Lowercase Address", order = 20)
	public boolean lowercase = true;

	public CurrentServerMod() {
		super("current_server", "Current Server", "Shows the server you are connected to", 0.01d, 0.26d);
	}

	@Override
	protected String getText() {
		String body = buildBody();

		if (body == null || body.isEmpty()) return null;

		return this.prefix + body + this.suffix;
	}

	/** The server description itself, before the prefix and suffix are applied. */
	private String buildBody() {
		ServerData data = Minecraft.getMinecraft().getCurrentServerData();

		if (data == null || data.serverIP == null || data.serverIP.trim().isEmpty()) {
			return this.showInSingleplayer ? this.singleplayerLabel : null;
		}

		String address = formatAddress(data.serverIP);
		ServerEntry server = ServerDetector.getCurrentServer();

		if (server == null) {
			switch (this.unknownStyle) {
				case LABEL:
					return this.unknownLabel;
				case HIDE:
					return null;
				default:
					return address;
			}
		}

		switch (this.knownStyle) {
			case ADDRESS:
				return address;
			case NAME_AND_ADDRESS:
				return server.getName() + " (" + address + ")";
			default:
				return server.getName();
		}
	}

	private String formatAddress(String rawAddress) {
		String address = rawAddress.trim();

		if (this.lowercase) {
			address = address.toLowerCase(Locale.ROOT);
		}

		if (this.hidePort) {
			int port = address.indexOf(':');

			if (port > 0) {
				address = address.substring(0, port);
			}
		}

		if (this.stripSubdomain) {
			address = stripSubdomain(address);
		}

		return address;
	}

	/**
	 * Reduces a host to its last two labels, so {@code mc.hypixel.net} reads as
	 * {@code hypixel.net}. Left alone when there is nothing to strip, and when the host is an
	 * IP address, where the last two parts mean nothing on their own.
	 */
	private static String stripSubdomain(String address) {
		if (address.isEmpty() || Character.isDigit(address.charAt(address.length() - 1))) {
			return address;
		}

		int lastDot = address.lastIndexOf('.');

		if (lastDot <= 0) return address;

		int previousDot = address.lastIndexOf('.', lastDot - 1);

		return previousDot < 0 ? address : address.substring(previousDot + 1);
	}

	@Override
	protected String getEditorText() {
		String text = getText();

		// Give the element something to drag while in a menu or singleplayer.
		return text == null || text.isEmpty() ? this.prefix + "Hypixel" + this.suffix : text;
	}

	@Override
	public boolean shouldRender() {
		// Multiplayer needs no world, and singleplayer is handled by its own setting, so the
		// default player-and-world requirement would be wrong here.
		return Minecraft.getMinecraft().thePlayer != null;
	}
}
