package matchaclient.gradle.task;

import matchaclient.gradle.dsl.MinecraftExtension;
import matchaclient.gradle.resolve.ProjectDependencyResolver;
import matchaclient.gradle.resolve.ResolvedDependencyDownload;
import matchaclient.pistonapi.ManifestWriter;
import matchaclient.pistonapi.PistonMetaClient;
import matchaclient.pistonapi.model.Argument;
import matchaclient.pistonapi.model.Arguments;
import matchaclient.pistonapi.model.DownloadArtifact;
import matchaclient.pistonapi.model.Library;
import matchaclient.pistonapi.model.LibraryDownloads;
import matchaclient.pistonapi.model.VersionInfo;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Generates a single version info JSON describing THIS specific configured Minecraft client/mod build:
 * the vanilla version it's based on, with id/mainClass overridden per the minecraft{} config, and its
 * `libraries` list extended with the project's actual resolved dependencies (resolved from the project's
 * own configured repositories), not just the vanilla libraries list. This is not a version_manifest_v2-style
 * listing of multiple versions -- it is the version info for one custom version.
 */
@DisableCachingByDefault(because = "Embeds the current timestamp, so output is not reproducible")
public abstract class GenerateVersionManifestTask extends DefaultTask {
	private MinecraftExtension extension;

	public void setExtension(MinecraftExtension extension) {
		this.extension = extension;
	}

	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getVersionInfoFile();

	@OutputFile
	public abstract RegularFileProperty getOutputFile();

	@Input
	public abstract org.gradle.api.provider.Property<String> getDependencyConfiguration();

	// Declared so Gradle's up-to-date check notices when the resolved dependency set changes -- the task
	// body resolves this same configuration itself, but reading it inside run() doesn't register it as an
	// input, so without this the task stayed UP-TO-DATE across dependency changes.
	@Classpath
	public abstract ConfigurableFileCollection getDependencyClasspath();

	@Input
	public abstract org.gradle.api.provider.Property<String> getClientId();

	@Input
	@Optional
	public abstract org.gradle.api.provider.Property<String> getClientMainClass();

	@Input
	@Optional
	public abstract org.gradle.api.provider.Property<String> getClientInheritsFrom();

	@Input
	public abstract org.gradle.api.provider.ListProperty<String> getExtraProgramArgs();

	@Input
	public abstract org.gradle.api.provider.ListProperty<String> getExtraLibraries();

	public GenerateVersionManifestTask() {
		getDependencyConfiguration().convention("runtimeClasspath");
	}

	@TaskAction
	public void run() throws Exception {
		VersionInfo baseVersionInfo = readVersionInfo(getVersionInfoFile().get().getAsFile().toPath());

		String clientId = getClientId().get().isEmpty() ? baseVersionInfo.id : getClientId().get();

		String mainClass = getClientMainClass().getOrElse("").isEmpty()
				? baseVersionInfo.mainClass
				: getClientMainClass().get();

		VersionInfo customVersionInfo = new VersionInfo();
		customVersionInfo.id = clientId;
		// Inherit from a pre-existing version configuration rather than copying its fields, so the launcher
		// merges in assetIndex/downloads/arguments/logging/etc. from the already-installed parent version.
		String parentId = getClientInheritsFrom().getOrElse("").isEmpty()
				? baseVersionInfo.id
				: getClientInheritsFrom().get();

		if (parentId.equals(clientId)) {
			throw new org.gradle.api.InvalidUserDataException("Version '" + clientId + "' cannot inherit from itself. "
					+ "Set minecraft { client { id(\"...\") } } to a name distinct from the version it inherits from ('"
					+ parentId + "').");
		}

		customVersionInfo.inheritsFrom = parentId;
		customVersionInfo.type = baseVersionInfo.type;
		// Both timestamps describe THIS build, not the vanilla version it inherits from -- carrying the
		// parent's 2015 releaseTime through would sort this version among the ancient ones in launcher UIs.
		String buildTimestamp = DateTimeFormatter.ISO_INSTANT.format(Instant.now());
		customVersionInfo.time = buildTimestamp;
		customVersionInfo.releaseTime = buildTimestamp;
		customVersionInfo.mainClass = mainClass;
		customVersionInfo.minimumLauncherVersion = baseVersionInfo.minimumLauncherVersion;

		// Only the libraries this build adds on top of the parent -- the launcher concatenates the
		// parent's libraries with these.
		customVersionInfo.libraries = buildAdditionalLibraries(baseVersionInfo);

		applyArguments(customVersionInfo, baseVersionInfo);

		Path outputFile = getOutputFile().get().getAsFile().toPath();
		ManifestWriter.write(customVersionInfo, outputFile);

		getLogger().lifecycle("Generated version info for '" + clientId + "' at " + outputFile);
	}

	private static VersionInfo readVersionInfo(Path versionInfoFile) throws Exception {
		String json = new String(Files.readAllBytes(versionInfoFile), StandardCharsets.UTF_8);
		return new PistonMetaClient().gson().fromJson(json, VersionInfo.class);
	}

	/**
	 * Carries the inherited version's launch arguments through, with this project's extraProgramArgs
	 * appended. The parent's argument list is reproduced rather than left absent because a launcher merging
	 * an inheritsFrom child appends the child's game arguments to the parent's -- so emitting only the
	 * extra args would work, but emitting the full list keeps the manifest self-describing and produces the
	 * same order either way. 1.8.9-era versions use the legacy `minecraftArguments` string; newer ones use
	 * the structured `arguments` object.
	 */
	private void applyArguments(VersionInfo target, VersionInfo baseVersionInfo) {
		List<String> extraArgs = getExtraProgramArgs().get();

		if (baseVersionInfo.usesLegacyArguments()) {
			StringBuilder builder = new StringBuilder(baseVersionInfo.legacyMinecraftArguments);

			for (String arg : extraArgs) {
				builder.append(' ').append(arg);
			}

			target.legacyMinecraftArguments = builder.toString();
			return;
		}

		if (baseVersionInfo.arguments == null) {
			return;
		}

		Arguments arguments = new Arguments();
		arguments.jvm = baseVersionInfo.arguments.jvm;
		arguments.game = new ArrayList<>();

		if (baseVersionInfo.arguments.game != null) {
			arguments.game.addAll(baseVersionInfo.arguments.game);
		}

		for (String arg : extraArgs) {
			arguments.game.add(Argument.unconditional(arg));
		}

		target.arguments = arguments;
	}

	private List<Library> buildAdditionalLibraries(VersionInfo baseVersionInfo) {
		List<Library> libraries = new ArrayList<>();

		// Exclude on group:name, ignoring version: the parent already puts these modules on the classpath,
		// and adding a second copy at a different version is what breaks things like the LWJGL natives.
		Set<String> vanillaModules = new HashSet<>();
		for (Library library : baseVersionInfo.libraries) {
			vanillaModules.add(toModule(library.name));
		}

		ProjectDependencyResolver dependencyResolver = new ProjectDependencyResolver(getProject());
		List<ResolvedDependencyDownload> resolvedDependencies = dependencyResolver.resolve(getDependencyConfiguration().get(), vanillaModules);

		for (ResolvedDependencyDownload dependency : resolvedDependencies) {
			if (isGameJar(dependency) || isSourcesArtifact(dependency)) {
				continue;
			}

			libraries.add(toLibrary(dependency));
		}

		// Name-only entries: no downloads block, so the launcher classpaths them without trying to fetch.
		for (String coordinate : getExtraLibraries().get()) {
			if (coordinate == null || coordinate.trim().isEmpty()) {
				continue;
			}

			Library library = new Library();
			library.name = coordinate.trim();
			libraries.add(library);
		}

		return libraries;
	}

	private static String toModule(String libraryName) {
		String[] parts = libraryName.split(":");
		return parts.length >= 2 ? parts[0] + ":" + parts[1] : libraryName;
	}

	/**
	 * The deobfuscated/remapped Minecraft jar itself, which the launcher supplies from the inherited
	 * version's `downloads` rather than as a library.
	 */
	private static boolean isGameJar(ResolvedDependencyDownload dependency) {
		return "net.minecraft".equals(dependency.group) && dependency.name.startsWith("minecraft-");
	}

	/**
	 * Sources jars are development-only and have no place on the launch classpath.
	 */
	private static boolean isSourcesArtifact(ResolvedDependencyDownload dependency) {
		return "sources".equals(dependency.classifier) || "javadoc".equals(dependency.classifier);
	}

	private static Library toLibrary(ResolvedDependencyDownload dependency) {
		Library library = new Library();
		library.name = dependency.mavenCoordinateName();

		DownloadArtifact artifact = new DownloadArtifact();
		artifact.path = dependency.libraryPath();
		artifact.url = dependency.url;
		artifact.size = dependency.size;
		artifact.sha1 = dependency.sha1;

		library.downloads = new LibraryDownloads();
		library.downloads.artifact = artifact;

		return library;
	}
}
