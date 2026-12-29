package matchaclient.client.server;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import matchaclient.client.render.splash.LoadingProgress;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

/**
 * Works out which known server the player is connected to, using Lunar's public server
 * mappings.
 *
 * <p>Nothing is cached between calls: the connected address is a plain field read, so asking is
 * cheap and always current, and there is no join or disconnect transition to track.
 */
public final class ServerDetector {
	private static final String MAPPINGS_RESOURCE = "/matcha/servers.json";

	public static final String HYPIXEL_ID = "hypixel";

	/** Parsed on first use; empty if the resource is missing or malformed. */
	private static List<ServerEntry> servers;

	private ServerDetector() {
	}

	/**
	 * Parses the mappings ahead of time.
	 *
	 * <p>Called from client startup so the cost lands on the loading screen rather than on the
	 * first chat message of a game. Only an optimisation: leaving it out simply moves the work
	 * to whichever call needs the data first.
	 */
	public static void preload() {
		entries();
	}

	/**
	 * The server the player is currently on, or {@code null} when offline, in singleplayer, or
	 * connected somewhere the mappings do not list.
	 */
	public static ServerEntry getCurrentServer() {
		String host = currentHost();

		if (host == null) return null;

		return matchAddress(host);
	}

	/**
	 * The mappings entry whose addresses include {@code address}, or {@code null} if none match.
	 * Used to enrich a saved or public server row with everything the mappings know about it,
	 * independent of whether the player is actually connected there right now.
	 */
	public static ServerEntry matchAddress(String address) {
		if (address == null || address.isEmpty()) return null;

		String host = address.toLowerCase(Locale.ROOT).trim();
		int port = host.indexOf(':');

		if (port >= 0) {
			host = host.substring(0, port);
		}

		if (host.isEmpty()) return null;

		for (ServerEntry entry : entries()) {
			if (entry.matchesAddress(host)) return entry;
		}

		return null;
	}

	/** All servers known from the bundled mappings, for the public server browser. */
	public static List<ServerEntry> allServers() {
		return entries();
	}

	/**
	 * Servers whose name or description contains {@code query}, case-insensitively. Every
	 * server matches an empty or blank query.
	 */
	public static List<ServerEntry> search(String query) {
		String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);

		if (needle.isEmpty()) return entries();

		List<ServerEntry> matches = new ArrayList<>();

		for (ServerEntry entry : entries()) {
			if (entry.getName().toLowerCase(Locale.ROOT).contains(needle)
					|| (entry.getDescription() != null
							&& entry.getDescription().toLowerCase(Locale.ROOT).contains(needle))) {
				matches.add(entry);
			}
		}

		return matches;
	}

	public static boolean isOnHypixel() {
		return isOn(HYPIXEL_ID);
	}

	/** Whether the player is on a specific server, by its mappings id. */
	public static boolean isOn(String serverId) {
		ServerEntry current = getCurrentServer();

		return current != null && current.getId().equals(serverId);
	}

	/**
	 * The address the player connected to, without any port, lowercased. Null in singleplayer
	 * and on the way in or out of a server.
	 */
	private static String currentHost() {
		if (Minecraft.getMinecraft().thePlayer == null) return null;

		ServerData data = Minecraft.getMinecraft().getCurrentServerData();

		if (data == null || data.serverIP == null) return null;

		String host = data.serverIP.toLowerCase(Locale.ROOT).trim();

		int port = host.indexOf(':');

		if (port >= 0) {
			host = host.substring(0, port);
		}

		return host.isEmpty() ? null : host;
	}

	private static synchronized List<ServerEntry> entries() {
		if (servers == null) {
			servers = load();
		}

		return servers;
	}

	private static List<ServerEntry> load() {
		try (InputStream stream = ServerDetector.class.getResourceAsStream(MAPPINGS_RESOURCE)) {
			if (stream == null) {
				System.err.println("matcha: server mappings missing from resources");

				return Collections.emptyList();
			}

			LoadingProgress.set("Reading server mappings", 0.55f);

			JsonArray root = new JsonParser()
					.parse(new InputStreamReader(stream, StandardCharsets.UTF_8))
					.getAsJsonArray();

			LoadingProgress.set("Indexing " + root.size() + " servers", 0.7f);

			List<ServerEntry> parsed = new ArrayList<>(root.size());

			for (JsonElement element : root) {
				ServerEntry entry = parseServer(element.getAsJsonObject());

				if (entry != null) {
					parsed.add(entry);
				}
			}

			return Collections.unmodifiableList(parsed);
		} catch (Exception e) {
			System.err.println("matcha: could not load server mappings: " + e.getMessage());

			return Collections.emptyList();
		}
	}

	/** Returns null for entries with no usable address, which cannot be detected anyway. */
	private static ServerEntry parseServer(JsonObject entry) {
		List<String> addresses = new ArrayList<>();

		addAddress(addresses, entry.get("primaryAddress"));

		JsonElement listed = entry.get("addresses");

		if (listed != null && listed.isJsonArray()) {
			for (JsonElement address : listed.getAsJsonArray()) {
				addAddress(addresses, address);
			}
		}

		if (addresses.isEmpty()) return null;

		String primaryAddress = asString(entry.get("primaryAddress"));

		if (primaryAddress == null) {
			primaryAddress = addresses.get(0);
		}

		return new ServerEntry(entry.get("id").getAsString(), entry.get("name").getAsString(),
				Collections.unmodifiableList(addresses), primaryAddress, asString(entry.get("description")),
				asString(entry.get("website")), discordUrl(entry.get("socials")),
				stringList(entry.get("gameTypes")), stringList(entry.get("minecraftVersions")),
				asString(entry.get("primaryRegion")));
	}

	private static String discordUrl(JsonElement socials) {
		if (socials == null || !socials.isJsonObject()) return null;

		return asString(socials.getAsJsonObject().get("discord"));
	}

	private static List<String> stringList(JsonElement element) {
		if (element == null || !element.isJsonArray()) return Collections.emptyList();

		List<String> values = new ArrayList<>();

		for (JsonElement item : element.getAsJsonArray()) {
			String value = asString(item);

			if (value != null) {
				values.add(value);
			}
		}

		return Collections.unmodifiableList(values);
	}

	private static String asString(JsonElement element) {
		if (element == null || element.isJsonNull()) return null;

		String value = element.getAsString().trim();

		return value.isEmpty() ? null : value;
	}

	private static void addAddress(List<String> addresses, JsonElement element) {
		if (element == null || element.isJsonNull()) return;

		String address = element.getAsString().toLowerCase(Locale.ROOT).trim();

		if (!address.isEmpty() && !addresses.contains(address)) {
			addresses.add(address);
		}
	}
}
