package matchaclient.client.mod;

import java.io.File;

import matchaclient.client.mod.config.ConfigSaver;
import matchaclient.client.mod.config.ModConfig;
import lombok.Getter;

/**
 * Base implementation handling identity, the enabled flag and config wiring.
 *
 * <p>Subclasses declare their settings as ordinary annotated fields and read them directly.
 */
public abstract class AbstractMod implements Mod {
	@Getter private final String id;
	@Getter private final String name;
	@Getter private final String description;
	@Getter private final ModCategory category;

	@Getter private ModConfig config;
	private boolean enabled;

	protected AbstractMod(String id, String name, String description, ModCategory category) {
		this.id = id;
		this.name = name;
		this.description = description;
		this.category = category;
	}

	/**
	 * Builds the config and restores saved state. Called by the manager at registration time,
	 * once the mod is fully constructed and its field initializers have run.
	 */
	void initializeConfig(File directory, boolean enabledByDefault) {
		this.config = new ModConfig(this.id, directory, this);

		ConfigSaver.register(this.config, this::isEnabled);

		this.enabled = this.config.load(enabledByDefault);
	}

	@Override
	public boolean isEnabled() {
		return this.enabled;
	}

	@Override
	public void setEnabled(boolean value) {
		if (this.enabled == value) return;

		this.enabled = value;

		if (value) {
			onEnable();
		} else {
			onDisable();
		}

		if (this.config != null) {
			ConfigSaver.queue(this.config);
		}
	}

	/**
	 * Runs the enable hook for a mod restored in the on state. The flag is already set from
	 * the saved config, so this must not re-queue a write.
	 */
	void setEnabledSilentlyForStartup() {
		onEnable();
	}

	/** Called when the mod becomes active. */
	protected void onEnable() {
	}

	/** Called when the mod is switched off, and before shutdown if it was on. */
	protected void onDisable() {
	}

	@Override
	public void onShutdown() {
		if (this.enabled) {
			onDisable();
		}
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof Mod && this.id.equals(((Mod) o).getId());
	}

	@Override
	public int hashCode() {
		return this.id.hashCode();
	}
}
