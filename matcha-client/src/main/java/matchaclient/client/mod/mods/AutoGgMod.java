package matchaclient.client.mod.mods;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import matchaclient.client.mod.AbstractMod;
import matchaclient.client.mod.ModCategory;
import matchaclient.client.mod.config.Setting;
import matchaclient.client.mod.mods.autogg.GgTriggers;
import matchaclient.client.server.ServerDetector;
import matchaclient.client.server.ServerEntry;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;

/**
 * Sends a message when a game ends.
 *
 * <p>Recognising the server is left to {@link ServerDetector} and knowing which lines mean
 * "game over" there to {@link GgTriggers}; this mod only decides what to say and when.
 */
public final class AutoGgMod extends AbstractMod {
	/**
	 * A game ending prints several matching lines at once -- a scoreboard header, the winner,
	 * the stats block -- so only the first counts.
	 */
	private static final long COOLDOWN_MILLIS = 10_000L;

	@Setting(id = "message", name = "Message", order = 1)
	public String message = "gg";

	@Setting(id = "delay", name = "Delay", min = 0d, max = 5d, unit = "s", order = 2)
	public float delay = 0.5f;

	@Setting(id = "second_message_enabled", name = "Send A Second Message", order = 3)
	public boolean secondMessageEnabled = false;

	@Setting(id = "second_message", name = "Second Message",
			visibleIf = "second_message_enabled", order = 4)
	public String secondMessage = "glhf";

	@Setting(id = "second_delay", name = "Second Message Delay", min = 0d, max = 5d, unit = "s",
			visibleIf = "second_message_enabled", order = 5)
	public float secondDelay = 1.5f;

	@Setting(id = "custom_triggers", name = "Extra Triggers",
			description = "Additional phrases, separated by semicolons", order = 6)
	public String customTriggers = "";

	/** One shared timer: at most two messages are ever in flight. */
	private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
		Thread thread = new Thread(runnable, "matcha-autogg");
		thread.setDaemon(true);

		return thread;
	});

	private long lastFireMillis;

	public AutoGgMod() {
		super("autogg", "AutoGG", "Says GG when a game ends", ModCategory.CHAT);
	}

	/**
	 * Tests an incoming chat line and sends the configured message when it matches.
	 * Called from the chat mixin.
	 */
	public void onChatMessage(IChatComponent component) {
		if (!isEnabled()) return;

		if (Minecraft.getMinecraft().thePlayer == null) return;

		ServerEntry server = ServerDetector.getCurrentServer();

		if (server == null) return;

		GgTriggers triggers = GgTriggers.forServer(server.getId());

		// Custom triggers still work on servers with no built-in ones.
		if (triggers == null && !hasCustomTriggers()) return;

		long now = System.currentTimeMillis();

		if (now - this.lastFireMillis < COOLDOWN_MILLIS) return;

		// The triggers are anchored regexes written against plain text, so the colour codes
		// Hypixel wraps its scoreboards in have to come off first.
		String line = EnumChatFormatting.getTextWithoutFormattingCodes(component.getUnformattedText());

		if (line == null) return;

		boolean matched = (triggers != null && triggers.matches(line)) || matchesCustomTrigger(line);

		if (!matched) return;

		this.lastFireMillis = now;

		String prefix = triggers == null ? "" : triggers.getMessagePrefix();

		schedule(prefix, this.message, this.delay);

		if (this.secondMessageEnabled && !this.secondMessage.isEmpty()) {
			// Relative to the first message, matching how the delay reads in the menu.
			schedule(prefix, this.secondMessage, this.delay + this.secondDelay);
		}
	}

	/**
	 * User-supplied triggers are plain substrings rather than regexes -- nobody types a regex
	 * into a text box -- and are matched case-insensitively.
	 */
	private boolean matchesCustomTrigger(String line) {
		if (!hasCustomTriggers()) return false;

		String lowered = line.toLowerCase(Locale.ROOT);

		for (String phrase : splitCustomTriggers()) {
			if (lowered.contains(phrase)) return true;
		}

		return false;
	}

	private boolean hasCustomTriggers() {
		return this.customTriggers != null && !this.customTriggers.trim().isEmpty();
	}

	private List<String> splitCustomTriggers() {
		List<String> phrases = new ArrayList<>();

		for (String part : this.customTriggers.split(";")) {
			String trimmed = part.trim().toLowerCase(Locale.ROOT);

			if (!trimmed.isEmpty()) {
				phrases.add(trimmed);
			}
		}

		return phrases;
	}

	private void schedule(String prefix, String text, float delaySeconds) {
		String outgoing = prefix.isEmpty() ? text : prefix + " " + text;

		this.scheduler.schedule(() -> {
			EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;

			// The player may have left during the delay.
			if (player != null) {
				player.sendChatMessage(outgoing);
			}
		}, (long) (delaySeconds * 1000f), TimeUnit.MILLISECONDS);
	}

	@Override
	public void onShutdown() {
		super.onShutdown();

		this.scheduler.shutdownNow();
	}
}
