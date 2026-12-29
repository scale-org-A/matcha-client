package matchaclient.client.server;

import java.util.List;

import lombok.Getter;

/** A server from the bundled mappings, identified by the addresses players connect through. */
@Getter
public final class ServerEntry {
	private final String id;
	private final String name;

	/** Domains that reach this server, lowercased. Matched as suffixes, so subdomains count. */
	private final List<String> addresses;

	/** The address a client should actually connect to. Null for entries with no usable host. */
	private final String primaryAddress;

	/** Short blurb searched by the public server browser, or null when the mappings omit one. */
	private final String description;

	/** The server's own site, or null when the mappings omit one. */
	private final String website;

	/** Discord invite link, or null when the mappings have no Discord listed. */
	private final String discordUrl;

	/** Game modes the server advertises, such as "Survival" or "Roleplay". Empty if unlisted. */
	private final List<String> gameTypes;

	/** Minecraft versions the server accepts. Empty if unlisted. */
	private final List<String> minecraftVersions;

	/** Region the server's mappings entry is tagged with, or null if unlisted. */
	private final String primaryRegion;

	ServerEntry(String id, String name, List<String> addresses, String primaryAddress, String description,
			String website, String discordUrl, List<String> gameTypes, List<String> minecraftVersions,
			String primaryRegion) {
		this.id = id;
		this.name = name;
		this.addresses = addresses;
		this.primaryAddress = primaryAddress;
		this.description = description;
		this.website = website;
		this.discordUrl = discordUrl;
		this.gameTypes = gameTypes;
		this.minecraftVersions = minecraftVersions;
		this.primaryRegion = primaryRegion;
	}

	/**
	 * Whether a connected address belongs to this server.
	 *
	 * <p>Suffix rather than equality: the mappings list bare domains like {@code hypixel.net},
	 * while players connect to {@code mc.hypixel.net} and other subdomains. The boundary check
	 * keeps {@code nothypixel.net} from matching {@code hypixel.net}.
	 */
	boolean matchesAddress(String host) {
		for (String address : this.addresses) {
			if (host.equals(address)) return true;

			if (host.endsWith("." + address)) return true;
		}

		return false;
	}
}
