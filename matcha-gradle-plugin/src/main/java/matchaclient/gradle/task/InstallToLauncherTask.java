package matchaclient.gradle.task;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import matchaclient.gradle.dsl.MinecraftExtension;
import org.gradle.api.DefaultTask;
import org.gradle.api.InvalidUserDataException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Installs the generated version manifest into a local Minecraft launcher: writes it to
 * versions/&lt;id&gt;/&lt;id&gt;.json, copies this project's jar into libraries/ under each name-only
 * coordinate declared via client { extraLibrary(...) }, and adds/updates a launcher_profiles.json profile
 * pointing at the version. Modelled on Fabric's ProfileInstaller, with the extra jar-installing step that
 * the name-only library entries require -- the launcher classpaths those coordinates but never downloads
 * them, so the jar has to be put in place here.
 */
@DisableCachingByDefault(because = "Writes into the user's launcher installation, outside the build directory")
public abstract class InstallToLauncherTask extends DefaultTask {
	/**
	 * Launcher profile files, in the order they should be tried. Mirrors Fabric's LauncherType: the vanilla
	 * launcher and the Microsoft Store build keep separate profile files in the same .minecraft directory.
	 */
	private static final String[] PROFILE_FILE_NAMES = {
			"launcher_profiles.json",
			"launcher_profiles_microsoft_store.json"
	};

	private static final DateTimeFormatter ISO_8601 = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
			.withZone(java.time.ZoneOffset.UTC);

	private MinecraftExtension extension;

	public void setExtension(MinecraftExtension extension) {
		this.extension = extension;
	}

	@InputFile
	public abstract RegularFileProperty getVersionManifest();

	/**
	 * The jar installed under each extraLibrary coordinate. Optional: when absent, only the version JSON
	 * and profile are written.
	 */
	@InputFile
	@Optional
	public abstract RegularFileProperty getClientJar();

	/**
	 * Not an @OutputDirectory: this is the user's launcher installation, which the launcher itself writes
	 * to constantly. Treating it as a tracked output would let Gradle stale-check or clean it.
	 */
	@Internal
	public abstract DirectoryProperty getMinecraftDirectory();

	@Input
	public abstract Property<String> getProfileName();

	/**
	 * A launcher icon name, an image file path, or a data: URI -- see ClientConfiguration#getProfileIcon.
	 */
	@Input
	public abstract Property<String> getProfileIcon();

	/**
	 * Coordinates that {@link #getClientJar()} is installed under. Only coordinates listed here get the
	 * jar copied into place; other extraLibrary() entries name jars the launcher is expected to already
	 * have (e.g. an OptiFine install), and are left alone.
	 */
	@Input
	public abstract ListProperty<String> getLibraryCoordinates();

	@TaskAction
	public void run() throws IOException {
		Path minecraftDir = getMinecraftDirectory().get().getAsFile().toPath();

		if (!Files.isDirectory(minecraftDir)) {
			throw new InvalidUserDataException("No Minecraft installation at " + minecraftDir
					+ ". Set it explicitly: minecraft { client { launcherDirectory(\"/path/to/.minecraft\") } }");
		}

		Path manifest = getVersionManifest().get().getAsFile().toPath();
		String versionId = versionIdOf(manifest);

		installVersionJson(minecraftDir, versionId, manifest);
		installLibraries(minecraftDir);
		installProfile(minecraftDir, versionId);
	}

	/**
	 * The launcher requires versions/&lt;id&gt;/&lt;id&gt;.json, so the directory and file are named from the
	 * manifest's own id rather than from whatever the generated file happens to be called.
	 */
	private void installVersionJson(Path minecraftDir, String versionId, Path manifest) throws IOException {
		Path destination = minecraftDir.resolve("versions").resolve(versionId).resolve(versionId + ".json");
		Files.createDirectories(destination.getParent());
		Files.copy(manifest, destination, StandardCopyOption.REPLACE_EXISTING);
		getLogger().lifecycle("Installed version '" + versionId + "' -> " + destination);
	}

	private void installLibraries(Path minecraftDir) throws IOException {
		List<String> coordinates = getLibraryCoordinates().get();

		if (coordinates.isEmpty()) {
			return;
		}

		if (!getClientJar().isPresent()) {
			getLogger().warn("Matcha: " + coordinates.size() + " extraLibrary coordinate(s) declared but no jar to "
					+ "install for them; the launcher will fail to find them on the classpath.");
			return;
		}

		Path jar = getClientJar().get().getAsFile().toPath();

		for (String coordinate : coordinates) {
			if (coordinate == null || coordinate.trim().isEmpty()) {
				getLogger().warn("Matcha: skipping a blank extraLibrary() coordinate.");
				continue;
			}

			Path destination = minecraftDir.resolve("libraries").resolve(libraryPathOf(coordinate.trim()));
			Files.createDirectories(destination.getParent());
			Files.copy(jar, destination, StandardCopyOption.REPLACE_EXISTING);
			getLogger().lifecycle("Installed library " + coordinate + " -> " + destination);
		}
	}

	/**
	 * Adds or updates the profile keyed by its name, leaving every other profile and all launcher settings
	 * untouched. The launcher rewrites this file itself, so it is edited by targeted string surgery on the
	 * parsed structure rather than being regenerated.
	 */
	private void installProfile(Path minecraftDir, String versionId) throws IOException {
		Path profilesFile = null;

		for (String candidate : PROFILE_FILE_NAMES) {
			Path path = minecraftDir.resolve(candidate);

			if (Files.exists(path)) {
				profilesFile = path;
				break;
			}
		}

		if (profilesFile == null) {
			getLogger().warn("Matcha: no launcher profile file found in " + minecraftDir + " (looked for "
					+ String.join(", ", PROFILE_FILE_NAMES) + "). The version was installed, but you will need to "
					+ "select it manually. Launching the official launcher once will create the file.");
			return;
		}

		// The launcher's own file is being rewritten, so keep one recoverable copy of what was there.
		Path backup = profilesFile.resolveSibling(profilesFile.getFileName() + ".matcha-backup");

		if (!Files.exists(backup)) {
			Files.copy(profilesFile, backup);
			getLogger().lifecycle("Backed up " + profilesFile.getFileName() + " -> " + backup.getFileName());
		}

		String json = new String(Files.readAllBytes(profilesFile), StandardCharsets.UTF_8);
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();

		JsonObject profiles;

		if (root.has("profiles") && root.get("profiles").isJsonObject()) {
			profiles = root.getAsJsonObject("profiles");
		} else {
			profiles = new JsonObject();
			root.add("profiles", profiles);
		}

		String profileName = getProfileName().get();
		String now = ISO_8601.format(Instant.now());

		JsonObject profile;

		if (profiles.has(profileName) && profiles.get(profileName).isJsonObject()) {
			profile = profiles.getAsJsonObject(profileName);
		} else {
			profile = new JsonObject();
			profile.addProperty("created", now);
			profile.addProperty("name", profileName);
			profile.addProperty("type", "custom");
			profiles.add(profileName, profile);
		}

		profile.addProperty("icon", resolveIcon(getProfileIcon().get()));
		profile.addProperty("lastVersionId", versionId);
		profile.addProperty("lastUsed", now);

		List<String> jvmArgs = extension.getJvmArgs().get();

		if (!jvmArgs.isEmpty()) {
			profile.addProperty("javaArgs", String.join(" ", jvmArgs));
		}

		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		Files.write(profilesFile, gson.toJson(root).getBytes(StandardCharsets.UTF_8));
		getLogger().lifecycle("Installed launcher profile '" + profileName + "' -> " + profilesFile);
	}

	/**
	 * Turns the configured icon into what launcher_profiles.json expects. A path to an image file is
	 * base64-encoded into a data URI (as Fabric's installer does with its bundled icon); a built-in
	 * launcher icon name ("Furnace", "Grass", ...) or an already-encoded data: URI is passed through.
	 */
	private String resolveIcon(String icon) throws IOException {
		if (icon.startsWith("data:")) {
			return icon;
		}

		Path imageFile = getProject().file(icon).toPath();

		if (!Files.isRegularFile(imageFile)) {
			// Not a file, so treat it as one of the launcher's own icon names.
			return icon;
		}

		String fileName = imageFile.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
		String mimeType = fileName.endsWith(".jpg") || fileName.endsWith(".jpeg") ? "image/jpeg"
				: fileName.endsWith(".gif") ? "image/gif"
				: "image/png";

		String encoded = java.util.Base64.getEncoder().encodeToString(Files.readAllBytes(imageFile));
		getLogger().lifecycle("Encoded profile icon from " + imageFile);

		return "data:" + mimeType + ";base64," + encoded;
	}

	private static String versionIdOf(Path manifest) throws IOException {
		String json = new String(Files.readAllBytes(manifest), StandardCharsets.UTF_8);
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();

		if (!root.has("id") || root.get("id").getAsString().isEmpty()) {
			throw new InvalidUserDataException("Version manifest " + manifest + " has no \"id\"");
		}

		return root.get("id").getAsString();
	}

	/**
	 * Maps "group:name:version[:classifier]" to the launcher's libraries layout,
	 * e.g. matchaclient:client:1.0.0 -> matchaclient/client/1.0.0/client-1.0.0.jar
	 */
	static String libraryPathOf(String coordinate) {
		String[] parts = coordinate.split(":");

		if (parts.length < 3) {
			throw new InvalidUserDataException("Library coordinate '" + coordinate
					+ "' is not of the form group:name:version[:classifier]");
		}

		String group = parts[0];
		String name = parts[1];
		String version = parts[2];
		String classifier = parts.length > 3 ? parts[3] : null;

		return group.replace('.', '/') + "/" + name + "/" + version + "/"
				+ name + "-" + version + (classifier != null ? "-" + classifier : "") + ".jar";
	}
}
