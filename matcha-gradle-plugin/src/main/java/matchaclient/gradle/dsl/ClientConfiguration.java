package matchaclient.gradle.dsl;

import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;

import java.util.Arrays;
import java.util.Collections;

public abstract class ClientConfiguration {
	public ClientConfiguration() {
		getId().convention("");
		getInheritsFrom().convention("");
		getMainClass().convention("");
		getUsername().convention("Player");
		getUuid().convention("00000000-0000-0000-0000-000000000000");
		getAccessToken().convention("0");
		getUserType().convention("legacy");
		getDemo().convention(false);
		getQuickPlaySingleplayer().convention("");
		getQuickPlayMultiplayer().convention("");
		getQuickPlayRealms().convention("");
		getExtraProgramArgs().convention(Collections.emptyList());
		getExtraLibraries().convention(Collections.emptyList());
		getInstalledLibraries().convention(getExtraLibraries());
		getLauncherDirectory().convention(defaultLauncherDirectory());
		getProfileIcon().convention("Furnace");
	}

	/**
	 * The official launcher's per-OS install location: %APPDATA%\.minecraft on Windows,
	 * ~/Library/Application Support/minecraft on macOS, ~/.minecraft elsewhere.
	 */
	private static String defaultLauncherDirectory() {
		String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
		String home = System.getProperty("user.home");

		if (os.contains("win")) {
			String appData = System.getenv("APPDATA");
			return (appData != null ? appData : home) + java.io.File.separator + ".minecraft";
		}

		if (os.contains("mac")) {
			return home + "/Library/Application Support/minecraft";
		}

		return home + "/.minecraft";
	}

	/**
	 * Overrides the client's version_name/id; defaults to the configured Minecraft version.
	 */
	public abstract Property<String> getId();

	/**
	 * The id of the pre-existing version configuration this one extends via `inheritsFrom`; defaults to
	 * the configured Minecraft version. The launcher merges that version's fields into this one, so it
	 * must already be installed.
	 */
	public abstract Property<String> getInheritsFrom();

	/**
	 * Overrides the client's main class; defaults to the vanilla version's mainClass.
	 */
	public abstract Property<String> getMainClass();

	public abstract Property<String> getUsername();

	public abstract Property<String> getUuid();

	public abstract Property<String> getAccessToken();

	public abstract Property<String> getUserType();

	public abstract Property<Boolean> getDemo();

	public abstract Property<Integer> getResolutionWidth();

	public abstract Property<Integer> getResolutionHeight();

	public abstract Property<String> getQuickPlaySingleplayer();

	public abstract Property<String> getQuickPlayMultiplayer();

	public abstract Property<String> getQuickPlayRealms();

	/**
	 * Extra arguments appended to the end of the launch args, e.g. for passing --tweakClass yourself:
	 * minecraft { client { extraProgramArgs.addAll("--tweakClass", "your.TweakerClass") } }
	 */
	public abstract ListProperty<String> getExtraProgramArgs();

	/**
	 * Maven coordinates added to the generated version manifest's `libraries` as name-only entries, with
	 * no downloads/url. The launcher puts them on the classpath but never tries to fetch them, so the jar
	 * must already be present in the launcher's libraries directory -- which is what you want for a jar
	 * you install there yourself, e.g. this client's own artifact:
	 * minecraft { client { extraLibrary("matchaclient:client:1.0.0") } }
	 */
	public abstract ListProperty<String> getExtraLibraries();

	/**
	 * Which extraLibrary() coordinates installToLauncher copies this project's built jar into. Defaults to
	 * every extraLibrary() entry; set it when some of those name jars the launcher already has (e.g. an
	 * OptiFine install) and so must not be overwritten.
	 */
	public abstract ListProperty<String> getInstalledLibraries();

	/**
	 * The .minecraft directory that installToLauncher writes into; defaults to the OS-standard location.
	 */
	public abstract Property<String> getLauncherDirectory();

	/**
	 * Name of the launcher_profiles.json profile created by installToLauncher; defaults to the client id.
	 */
	public abstract Property<String> getProfileName();

	/**
	 * Icon for that profile. Accepts a built-in launcher icon name (e.g. "Furnace", "Grass"), a path to an
	 * image file -- which is base64-encoded into a data URI at install time -- or an already-encoded
	 * data:image/png;base64 URI. Project-relative paths are resolved against the project directory.
	 */
	public abstract Property<String> getProfileIcon();

	public void id(String id) {
		getId().set(id);
	}

	public void inheritsFrom(String versionId) {
		getInheritsFrom().set(versionId);
	}

	public void mainClass(String mainClass) {
		getMainClass().set(mainClass);
	}

	public void username(String username) {
		getUsername().set(username);
	}

	public void uuid(String uuid) {
		getUuid().set(uuid);
	}

	public void accessToken(String accessToken) {
		getAccessToken().set(accessToken);
	}

	public void userType(String userType) {
		getUserType().set(userType);
	}

	public void demo(boolean demo) {
		getDemo().set(demo);
	}

	public void resolution(int width, int height) {
		getResolutionWidth().set(width);
		getResolutionHeight().set(height);
	}

	public void quickPlaySingleplayer(String worldName) {
		getQuickPlaySingleplayer().set(worldName);
	}

	public void quickPlayMultiplayer(String serverAddress) {
		getQuickPlayMultiplayer().set(serverAddress);
	}

	public void quickPlayRealms(String realmId) {
		getQuickPlayRealms().set(realmId);
	}

	public void extraProgramArgs(String... args) {
		getExtraProgramArgs().set(Arrays.asList(args));
	}

	public void launcherDirectory(Object directory) {
		getLauncherDirectory().set(directory.toString());
	}

	public void profileName(String name) {
		getProfileName().set(name);
	}

	public void profileIcon(String icon) {
		getProfileIcon().set(icon);
	}

	public void extraLibrary(String mavenCoordinate) {
		getExtraLibraries().add(mavenCoordinate);
	}

	public void extraLibraries(String... mavenCoordinates) {
		getExtraLibraries().set(Arrays.asList(mavenCoordinates));
	}

	public void installedLibrary(String mavenCoordinate) {
		getInstalledLibraries().add(mavenCoordinate);
	}

	public void installedLibraries(String... mavenCoordinates) {
		getInstalledLibraries().set(Arrays.asList(mavenCoordinates));
	}
}
