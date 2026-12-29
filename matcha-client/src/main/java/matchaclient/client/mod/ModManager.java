package matchaclient.client.mod;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import matchaclient.client.mod.config.ConfigSaver;
import matchaclient.client.mod.hud.HudMod;
import lombok.Getter;

import net.minecraft.client.settings.KeyBinding;

/**
 * Owns every mod: registration, config directory, key bindings and the per-tick dispatch.
 */
public final class ModManager {
	/** Key binding category shown in the vanilla controls screen. */
	public static final String KEY_CATEGORY = "Matcha Client";

	@Getter private final File configDirectory;

	private final Map<String, Mod> mods = new LinkedHashMap<>();
	private final List<HudMod> hudMods = new ArrayList<>();
	private final List<KeyBinding> keyBindings = new ArrayList<>();

	public ModManager(File gameDirectory) {
		this.configDirectory = new File(new File(gameDirectory, "matcha"), "mods");

		if (!this.configDirectory.isDirectory() && !this.configDirectory.mkdirs()) {
			System.err.println("matcha: could not create config directory " + this.configDirectory);
		}
	}

	/**
	 * Registers a mod, restoring its saved configuration.
	 *
	 * @param enabledByDefault used only when the mod has never been saved before
	 */
	public <T extends AbstractMod> T register(T mod, boolean enabledByDefault) {
		if (this.mods.containsKey(mod.getId())) {
			throw new IllegalStateException("duplicate mod id: " + mod.getId());
		}

		mod.initializeConfig(this.configDirectory, enabledByDefault);

		this.mods.put(mod.getId(), mod);

		if (mod instanceof HudMod) {
			this.hudMods.add((HudMod) mod);
		}

		this.keyBindings.addAll(mod.getKeyBindings());

		mod.onRegister();

		// Fire the enable hook for anything restored in the on state, so mods that install
		// timers or listeners start up correctly.
		if (mod.isEnabled()) {
			mod.setEnabledSilentlyForStartup();
		}

		return mod;
	}

	public Collection<Mod> getMods() {
		return this.mods.values();
	}

	public List<HudMod> getHudMods() {
		return this.hudMods;
	}

	public List<KeyBinding> getKeyBindings() {
		return this.keyBindings;
	}

	public Mod getMod(String id) {
		return this.mods.get(id);
	}

	/** Mods in a category, in registration order. */
	public List<Mod> getByCategory(ModCategory category) {
		List<Mod> result = new ArrayList<>();

		for (Mod mod : this.mods.values()) {
			if (mod.getCategory() == category) {
				result.add(mod);
			}
		}

		return result;
	}

	public void tick() {
		for (Mod mod : this.mods.values()) {
			if (mod.isEnabled()) {
				mod.onTick();
			}
		}
	}

	/** Flushes configs and lets every mod tear down. */
	public void shutdown() {
		for (Mod mod : this.mods.values()) {
			try {
				mod.onShutdown();
			} catch (RuntimeException e) {
				System.err.println("matcha: " + mod.getId() + " failed to shut down: " + e.getMessage());
			}
		}

		ConfigSaver.shutdown();
	}
}
