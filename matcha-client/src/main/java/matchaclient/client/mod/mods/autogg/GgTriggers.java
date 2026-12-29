package matchaclient.client.mod.mods.autogg;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import lombok.Getter;

/**
 * The chat lines that mean a game just ended, per server.
 *
 * <p>Keyed by the server ids in {@code matcha/servers.json}, so identifying the server and
 * knowing what to watch for there stay separate concerns. Every pattern is compiled once on
 * first use, leaving each chat line to run only prebuilt matchers.
 */
public final class GgTriggers {
	private static final String RESOURCE = "/matcha/autogg.json";

	private static Map<String, GgTriggers> byServerId;

	/**
	 * Command prefix the message must be sent with, or empty. Hypixel uses {@code /ac} so the
	 * GG lands in all-chat rather than the player's own team chat.
	 */
	@Getter private final String messagePrefix;

	private final List<Pattern> patterns;

	private GgTriggers(String messagePrefix, List<Pattern> patterns) {
		this.messagePrefix = messagePrefix;
		this.patterns = patterns;
	}

	/** Triggers for a server, or {@code null} when none are known for it. */
	public static GgTriggers forServer(String serverId) {
		return all().get(serverId);
	}

	/** Whether a formatting-stripped chat line means a game just ended. */
	public boolean matches(String strippedLine) {
		for (Pattern pattern : this.patterns) {
			if (pattern.matcher(strippedLine).matches()) return true;
		}

		return false;
	}

	private static synchronized Map<String, GgTriggers> all() {
		if (byServerId == null) {
			byServerId = load();
		}

		return byServerId;
	}

	private static Map<String, GgTriggers> load() {
		try (InputStream stream = GgTriggers.class.getResourceAsStream(RESOURCE)) {
			if (stream == null) {
				System.err.println("matcha: autogg triggers missing from resources");

				return Collections.emptyMap();
			}

			JsonObject root = new JsonParser()
					.parse(new InputStreamReader(stream, StandardCharsets.UTF_8))
					.getAsJsonObject();

			Map<String, GgTriggers> parsed = new HashMap<>();

			for (JsonElement element : root.getAsJsonArray("servers")) {
				JsonObject entry = element.getAsJsonObject();

				List<Pattern> patterns = compile(entry);

				if (patterns.isEmpty()) continue;

				parsed.put(entry.get("id").getAsString(),
						new GgTriggers(entry.get("messagePrefix").getAsString(),
								Collections.unmodifiableList(patterns)));
			}

			return Collections.unmodifiableMap(parsed);
		} catch (Exception e) {
			System.err.println("matcha: could not load autogg triggers: " + e.getMessage());

			return Collections.emptyMap();
		}
	}

	/** Skips individual bad patterns so one of them cannot sink a whole server's triggers. */
	private static List<Pattern> compile(JsonObject entry) {
		List<Pattern> patterns = new ArrayList<>();

		for (JsonElement trigger : entry.getAsJsonArray("triggers")) {
			try {
				patterns.add(Pattern.compile(trigger.getAsString()));
			} catch (PatternSyntaxException e) {
				System.err.println("matcha: skipping bad autogg trigger: " + e.getMessage());
			}
		}

		return patterns;
	}
}
