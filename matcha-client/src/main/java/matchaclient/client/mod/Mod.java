package matchaclient.client.mod;

import java.util.Collection;
import java.util.Collections;

import matchaclient.client.mod.config.ModConfig;

import net.minecraft.client.settings.KeyBinding;

/** A client feature that can be enabled, configured and persisted. */
public interface Mod {
	/** Stable identifier, used as the config filename. Never shown to the user. */
	String getId();

	String getName();

	String getDescription();

	/** Grouping shown in the mod list. */
	ModCategory getCategory();

	boolean isEnabled();

	void setEnabled(boolean enabled);

	ModConfig getConfig();

	/** Key bindings this mod wants registered in the vanilla controls screen. */
	default Collection<KeyBinding> getKeyBindings() {
		return Collections.emptyList();
	}

	/** Called once after the mod is registered and its config restored. */
	default void onRegister() {
	}

	/** Called every client tick while enabled. */
	default void onTick() {
	}

	/** Called when the game is shutting down. */
	default void onShutdown() {
	}
}
