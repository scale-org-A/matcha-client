package matchaclient.client.mod.mods;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import matchaclient.client.mod.config.Setting;
import matchaclient.client.mod.hud.TextHudMod;

/** Shows the real-world time. */
public final class ClockMod extends TextHudMod {
	@Setting(id = "twenty_four_hour", name = "24-Hour Time", order = 1)
	public boolean twentyFourHour = false;

	@Setting(id = "show_seconds", name = "Show Seconds", order = 2)
	public boolean showSeconds = true;

	@Setting(id = "custom_format", name = "Custom Format",
			description = "Java date pattern; leave empty to use the options above", order = 3)
	public String customFormat = "";

	/** Cached so a bad custom pattern is not re-parsed every frame. */
	private DateTimeFormatter formatter;
	private String formatterSource;

	public ClockMod() {
		super("clock", "Current Time", "Shows the real-world time", 0.01d, 0.16d);
	}

	@Override
	protected String getText() {
		return LocalDateTime.now().format(resolveFormatter());
	}

	private DateTimeFormatter resolveFormatter() {
		String pattern = this.customFormat == null || this.customFormat.trim().isEmpty()
				? buildPattern()
				: this.customFormat.trim();

		if (this.formatter != null && pattern.equals(this.formatterSource)) {
			return this.formatter;
		}

		try {
			this.formatter = DateTimeFormatter.ofPattern(pattern);
		} catch (IllegalArgumentException e) {
			// An invalid custom pattern falls back to the built-in one rather than throwing
			// every frame from the render loop.
			this.formatter = DateTimeFormatter.ofPattern(buildPattern());
		}

		this.formatterSource = pattern;

		return this.formatter;
	}

	private String buildPattern() {
		String hour = this.twentyFourHour ? "HH" : "hh";
		String seconds = this.showSeconds ? ":ss" : "";
		String marker = this.twentyFourHour ? "" : " a";

		return hour + ":mm" + seconds + marker;
	}

	@Override
	public boolean shouldRender() {
		return true;
	}
}
