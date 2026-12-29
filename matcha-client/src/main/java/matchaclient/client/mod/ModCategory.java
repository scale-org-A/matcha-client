package matchaclient.client.mod;

import lombok.Getter;

/** Grouping for the mod list. */
@Getter
public enum ModCategory {
	HUD("HUD"),
	VISUAL("Visual"),
	GAMEPLAY("Gameplay"),
	CHAT("Chat");

	private final String displayName;

	ModCategory(String displayName) {
		this.displayName = displayName;
	}
}
