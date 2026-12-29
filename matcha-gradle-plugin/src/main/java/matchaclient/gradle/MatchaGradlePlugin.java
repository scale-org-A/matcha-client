package matchaclient.gradle;

import matchaclient.gradle.cache.MatchaPaths;
import matchaclient.gradle.resolve.ResolvedLibraryManifest;
import matchaclient.gradle.dsl.Mappings;
import matchaclient.gradle.dsl.MinecraftExtension;
import matchaclient.gradle.dsl.MixinConfiguration;
import matchaclient.gradle.resolve.MappingsResolver;
import matchaclient.gradle.resolve.MavenCoordinateResolver;
import matchaclient.gradle.mapping.model.JarMapping;
import matchaclient.gradle.remapper.RemappingEngine;
import matchaclient.gradle.task.DownloadAssetsTask;
import matchaclient.gradle.task.DownloadLibrariesTask;
import matchaclient.gradle.task.DownloadMinecraftJarTask;
import matchaclient.gradle.task.ExtractNativesTask;
import matchaclient.gradle.task.FetchVersionInfoTask;
import matchaclient.gradle.task.GenerateMinecraftSourcesTask;
import matchaclient.gradle.task.GenerateVersionManifestTask;
import matchaclient.gradle.task.InstallToLauncherTask;
import matchaclient.gradle.task.RemapMinecraftJarTask;
import matchaclient.gradle.task.ReobfuscateJarTask;
import matchaclient.gradle.task.RunClientTask;
import matchaclient.gradle.task.RunServerTask;
import matchaclient.pistonapi.PistonDownloader;
import matchaclient.pistonapi.PistonMetaClient;
import matchaclient.pistonapi.model.VersionInfo;
import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.api.tasks.bundling.Jar;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

public class MatchaGradlePlugin implements Plugin<Project> {
	@Override
	public void apply(Project project) {
		MinecraftExtension extension = project.getExtensions().create("minecraft", MinecraftExtension.class);
		MatchaPaths paths = new MatchaPaths(project);

		// Every one of these paths lives under the Gradle user home's shared cache (see MatchaPaths),
		// keyed only by version (or version+mappings) -- never under this project's own build/ dir --
		// since the vanilla Minecraft version info/jars/libraries/natives/assets/remapped jar are
		// identical content for every project building against the same version, and previously each
		// project redundantly re-downloaded and re-remapped its own private copy into build/matcha.
		TaskProvider<FetchVersionInfoTask> fetchVersionInfoTask = project.getTasks().register("fetchMinecraftVersionInfo", FetchVersionInfoTask.class, task -> {
			task.setGroup("matcha");
			task.setDescription("Fetches Mojang's version info JSON for the configured Minecraft version");
			task.getVersionId().convention(extension.getVersion());
			task.getVersionInfoFile().convention(project.getLayout().file(extension.getVersion().map(versionId -> paths.asFile(paths.versionJson(versionId)))));
		});

		TaskProvider<DownloadLibrariesTask> downloadLibrariesTask = project.getTasks().register("downloadMinecraftLibraries", DownloadLibrariesTask.class, task -> {
			task.setGroup("matcha");
			task.setDescription("Downloads this Minecraft version's libraries (and native-library classifiers for this platform)");
			task.dependsOn(fetchVersionInfoTask);
			task.getVersionInfoFile().convention(fetchVersionInfoTask.flatMap(FetchVersionInfoTask::getVersionInfoFile));
			task.getLibrariesDir().convention(project.getLayout().dir(project.provider(() -> paths.asFile(paths.librariesDir()))));
			task.getManifestFile().convention(project.getLayout().file(extension.getVersion().map(versionId -> paths.asFile(paths.versionsDir(versionId).resolve("libraries-manifest.json")))));
		});

		TaskProvider<ExtractNativesTask> extractNativesTask = project.getTasks().register("extractMinecraftNatives", ExtractNativesTask.class, task -> {
			task.setGroup("matcha");
			task.setDescription("Extracts this Minecraft version's native libraries for this platform");
			task.dependsOn(downloadLibrariesTask);
			task.getLibrariesManifest().convention(downloadLibrariesTask.flatMap(DownloadLibrariesTask::getManifestFile));
			task.getNativesDir().convention(project.getLayout().dir(extension.getVersion().map(versionId -> paths.asFile(paths.nativesDir(versionId)))));
		});

		TaskProvider<DownloadAssetsTask> downloadAssetsTask = project.getTasks().register("downloadMinecraftAssets", DownloadAssetsTask.class, task -> {
			task.setGroup("matcha");
			task.setDescription("Downloads this Minecraft version's assets (sounds, textures, etc.)");
			task.dependsOn(fetchVersionInfoTask);
			task.getVersionInfoFile().convention(fetchVersionInfoTask.flatMap(FetchVersionInfoTask::getVersionInfoFile));
			task.getAssetsDir().convention(project.getLayout().dir(project.provider(() -> paths.asFile(paths.assetsDir()))));
		});

		// runClient/runServer are registered lazily in afterEvaluate, once client{}/server{} has been
		// configured (or not) by the build script -- a project may configure one or the other, never
		// both, since the client and server jars both contain some same-named classes (e.g.
		// net.minecraft.server.MinecraftServer ships in both), which would conflict on a shared
		// classpath if both were wired into the same project.
		project.afterEvaluate(evaluatedProject -> {
			if (extension.isClientConfigured()) {
				TaskProvider<DownloadMinecraftJarTask> downloadClientJarTask = evaluatedProject.getTasks().register("downloadMinecraftClientJar", DownloadMinecraftJarTask.class, task -> {
					task.setGroup("matcha");
					task.setDescription("Downloads the obfuscated Minecraft client jar");
					task.dependsOn(fetchVersionInfoTask);
					task.getVersionInfoFile().convention(fetchVersionInfoTask.flatMap(FetchVersionInfoTask::getVersionInfoFile));
					task.getClient().convention(true);
					task.getOutputJar().convention(evaluatedProject.getLayout().file(extension.getVersion().map(versionId -> paths.asFile(paths.clientJar(versionId)))));
				});

				evaluatedProject.getTasks().register("runClient", RunClientTask.class, task -> {
					task.setGroup("matcha");
					task.setDescription("Runs the configured Minecraft client");
					task.setExtension(extension);
					task.dependsOn(fetchVersionInfoTask, downloadClientJarTask, downloadLibrariesTask, extractNativesTask, downloadAssetsTask);
					task.getVersionInfoFile().convention(fetchVersionInfoTask.flatMap(FetchVersionInfoTask::getVersionInfoFile));
					task.getObfuscatedClientJar().convention(downloadClientJarTask.flatMap(DownloadMinecraftJarTask::getOutputJar));
					task.getLibrariesManifest().convention(downloadLibrariesTask.flatMap(DownloadLibrariesTask::getManifestFile));
					task.getNativesDir().convention(extractNativesTask.flatMap(ExtractNativesTask::getNativesDir));
					task.getAssetsDir().convention(downloadAssetsTask.flatMap(DownloadAssetsTask::getAssetsDir));
					// The task reobfuscates whatever is currently in sourceSets.main.output on every
					// run -- without this dependency, Gradle has no reason to run compileJava/processResources
					// first, so a source edit with no OTHER stale task to force a rebuild would silently
					// launch against yesterday's compiled classes.
					task.dependsOn(evaluatedProject.getTasks().named("classes"));
				});
			}

			if (extension.isServerConfigured()) {
				TaskProvider<DownloadMinecraftJarTask> downloadServerJarTask = evaluatedProject.getTasks().register("downloadMinecraftServerJar", DownloadMinecraftJarTask.class, task -> {
					task.setGroup("matcha");
					task.setDescription("Downloads the obfuscated Minecraft server jar");
					task.dependsOn(fetchVersionInfoTask);
					task.getVersionInfoFile().convention(fetchVersionInfoTask.flatMap(FetchVersionInfoTask::getVersionInfoFile));
					task.getClient().convention(false);
					task.getOutputJar().convention(evaluatedProject.getLayout().file(extension.getVersion().map(versionId -> paths.asFile(paths.serverJar(versionId)))));
				});

				evaluatedProject.getTasks().register("runServer", RunServerTask.class, task -> {
					task.setGroup("matcha");
					task.setDescription("Runs the configured Minecraft server");
					task.setExtension(extension);
					task.dependsOn(fetchVersionInfoTask, downloadServerJarTask, downloadLibrariesTask);
					task.getVersionInfoFile().convention(fetchVersionInfoTask.flatMap(FetchVersionInfoTask::getVersionInfoFile));
					task.getObfuscatedServerJar().convention(downloadServerJarTask.flatMap(DownloadMinecraftJarTask::getOutputJar));
					task.getLibrariesManifest().convention(downloadLibrariesTask.flatMap(DownloadLibrariesTask::getManifestFile));
					task.dependsOn(evaluatedProject.getTasks().named("classes"));
				});
			}
		});

		project.getTasks().register("generateVersionManifest", GenerateVersionManifestTask.class, task -> {
			task.setGroup("matcha");
			task.setDescription("Generates a version info JSON for this configured Minecraft client");
			task.setExtension(extension);
			task.dependsOn(fetchVersionInfoTask);
			task.getVersionInfoFile().convention(fetchVersionInfoTask.flatMap(FetchVersionInfoTask::getVersionInfoFile));
			task.getOutputFile().convention(project.getLayout().getBuildDirectory().file(
					project.provider(() -> versionInfoFileName(extension))
			));
			task.getClientId().convention(extension.getClient().getId());
			task.getClientMainClass().convention(extension.getClient().getMainClass());
			task.getClientInheritsFrom().convention(extension.getClient().getInheritsFrom());
			task.getExtraProgramArgs().convention(extension.getClient().getExtraProgramArgs());
			task.getExtraLibraries().convention(extension.getClient().getExtraLibraries());
			// Registers the resolved configuration's files as a declared task input, so changing dependency
			// versions/content invalidates the up-to-date check instead of leaving a stale manifest cached.
			task.getDependencyClasspath().from(project.provider(() -> {
				org.gradle.api.artifacts.Configuration configuration =
						project.getConfigurations().findByName(task.getDependencyConfiguration().get());
				return configuration != null && configuration.isCanBeResolved() ? configuration : project.files();
			}));
		});

		project.getTasks().register("installToLauncher", InstallToLauncherTask.class, task -> {
			task.setGroup("matcha");
			task.setDescription("Installs the generated version and a launcher profile into the local Minecraft launcher");
			task.setExtension(extension);

			TaskProvider<GenerateVersionManifestTask> manifestTask =
					project.getTasks().named("generateVersionManifest", GenerateVersionManifestTask.class);

			task.dependsOn(manifestTask);
			task.getVersionManifest().convention(manifestTask.flatMap(GenerateVersionManifestTask::getOutputFile));
			task.getLibraryCoordinates().convention(extension.getClient().getInstalledLibraries());
			task.getMinecraftDirectory().convention(
					project.getLayout().dir(extension.getClient().getLauncherDirectory().map(File::new)));
			task.getProfileName().convention(extension.getClient().getProfileName()
					.orElse(project.provider(() -> clientId(extension))));
			task.getProfileIcon().convention(extension.getClient().getProfileIcon());

			// The jar installed under the extraLibrary coordinates is the reobfuscated one when this is a
			// mod-style build, since the launcher loads it against a vanilla (obfuscated) Minecraft.
			project.getPlugins().withType(org.gradle.api.plugins.JavaPlugin.class, plugin -> {
				TaskProvider<ReobfuscateJarTask> reobfTask = project.getTasks().named("reobfJar", ReobfuscateJarTask.class);
				task.dependsOn(reobfTask);
				task.getClientJar().convention(reobfTask.flatMap(ReobfuscateJarTask::getOutputJar));
			});
		});

		project.getPlugins().withType(org.gradle.api.plugins.JavaPlugin.class, plugin -> {
			project.afterEvaluate(evaluatedProject -> {
				boolean isClient = extension.isClientConfigured();
				String versionInfoTaskName = isClient ? "downloadMinecraftClientJar" : "downloadMinecraftServerJar";

				if (!evaluatedProject.getTasks().getNames().contains(versionInfoTaskName)) {
					return;
				}

				evaluatedProject.getTasks().register("reobfJar", ReobfuscateJarTask.class, task -> {
					task.setGroup("matcha");
					task.setDescription("Reobfuscates this project's jar back to Minecraft's official obfuscated names");
					task.setExtension(extension);

					Jar jarTask = (Jar) evaluatedProject.getTasks().getByName("jar");
					task.dependsOn(jarTask, fetchVersionInfoTask);
					task.getInputJar().convention(jarTask.getArchiveFile());
					task.getVersionInfoFile().convention(fetchVersionInfoTask.flatMap(FetchVersionInfoTask::getVersionInfoFile));
					task.getClasspath().from(evaluatedProject.getConfigurations().getByName("compileClasspath"));
					task.getOutputJar().convention(evaluatedProject.getLayout().getBuildDirectory().dir("libs")
							.flatMap(dir -> jarTask.getArchiveFile().map(inputFile -> {
								String inputName = inputFile.getAsFile().getName();
								int dot = inputName.lastIndexOf('.');
								String withoutExtension = dot >= 0 ? inputName.substring(0, dot) : inputName;
								return dir.file(withoutExtension + "-reobf.jar");
							})));
				});
			});
		});

		project.afterEvaluate(evaluatedProject -> {
			configureMixin(evaluatedProject, extension);
			configureDependencies(evaluatedProject, paths, extension, fetchVersionInfoTask, downloadLibrariesTask);
		});
	}

	/**
	 * Registers generateMinecraftSources on demand once client{}/server{} has been configured, so a user
	 * who wants readable decompiled source can run it explicitly. Deliberately never a dependency of any
	 * other task (compileJava, build, etc.) or wired onto the compile classpath -- CFR decompiling the
	 * entire game jar in one pass is slow and memory-heavy (see SourceJarGenerator/GenerateMinecraftSourcesTask),
	 * so it must only run when a user directly asks for it.
	 */
	private void registerGenerateSourcesTask(Project project, MatchaPaths paths, MinecraftExtension extension, boolean isClient,
			TaskProvider<RemapMinecraftJarTask> remapTask) {
		project.getTasks().register("generateMinecraftSources", GenerateMinecraftSourcesTask.class, task -> {
			task.setGroup("matcha");
			task.setDescription("Decompiles the remapped Minecraft " + (isClient ? "client" : "server")
					+ " jar into a sources jar (slow -- only run when you actually want to browse decompiled source)");
			task.dependsOn(remapTask);
			task.getVersionInfoFile().convention(project.getTasks().named("fetchMinecraftVersionInfo", FetchVersionInfoTask.class)
					.flatMap(FetchVersionInfoTask::getVersionInfoFile));
			task.getInputJar().convention(remapTask.flatMap(RemapMinecraftJarTask::getOutputJar));
			task.getClient().convention(isClient);
			task.getMappings().set(project.provider(extension::mappingsSpec));
			task.getMappingsKey().convention(project.provider(() -> extension.mappingsSpec().cacheKey()));
			task.getOutputSourcesJar().convention(project.getLayout().file(project.provider(() -> {
				String versionId = extension.getVersion().get();
				String mappingsKey = extension.mappingsSpec().cacheKey();
				String artifactName = "minecraft-" + versionId + (isClient ? "-client" : "-server");
				return paths.asFile(paths.decompileRepoSourcesJar(versionId, mappingsKey, artifactName));
			})));
		});
	}

	/**
	 * Registers a RemapMinecraftJarTask consuming inputJarTaskName's output jar, keyed by mappingsKey so
	 * a change in minecraft { mappings(...) } correctly invalidates its up-to-date/build-cache state (see
	 * RemapMinecraftJarTask's own javadoc for why that can't just be derived from the Mappings object).
	 */
	private TaskProvider<RemapMinecraftJarTask> registerRemapTask(Project project, MatchaPaths paths, MinecraftExtension extension,
			TaskProvider<FetchVersionInfoTask> fetchVersionInfoTask, boolean isClient, String inputJarTaskName, String remapTaskName) {
		TaskProvider<DownloadMinecraftJarTask> inputJarTask = project.getTasks().named(inputJarTaskName, DownloadMinecraftJarTask.class);

		return project.getTasks().register(remapTaskName, RemapMinecraftJarTask.class, task -> {
			task.setGroup("matcha");
			task.setDescription("Remaps the obfuscated Minecraft " + (isClient ? "client" : "server")
					+ " jar to the project's configured mappings");
			task.dependsOn(fetchVersionInfoTask, inputJarTask);
			task.getVersionInfoFile().convention(fetchVersionInfoTask.flatMap(FetchVersionInfoTask::getVersionInfoFile));
			task.getInputJar().convention(inputJarTask.flatMap(DownloadMinecraftJarTask::getOutputJar));
			task.getClient().convention(isClient);
			task.getMappings().set(project.provider(extension::mappingsSpec));
			task.getMappingsKey().convention(project.provider(() -> extension.mappingsSpec().cacheKey()));
			task.getOutputJar().convention(project.getLayout().file(project.provider(() -> {
				String versionId = extension.getVersion().get();
				String mappingsKey = extension.mappingsSpec().cacheKey();
				return paths.asFile(isClient ? paths.remappedClientJar(versionId, mappingsKey) : paths.remappedServerJar(versionId, mappingsKey));
			})));
		});
	}

	private void configureMixin(Project project, MinecraftExtension extension) {
		MixinConfiguration mixin = extension.getMixin();

		if (!mixin.getEnabled().get()) {
			return;
		}

//		project.getRepositories().maven(repo -> {
//			repo.setName("SpongePowered");
//			repo.setUrl(URI.create("https://repo.spongepowered.org/repository/maven-public"));
//		});
//
//		String mixinCoordinate = "org.spongepowered:mixin:" + mixin.getMixinVersion().get();
//
//		project.getDependencies().add("implementation", mixinCoordinate);
	}

	/**
	 * The configured client id, falling back to the plain Minecraft version when unset.
	 */
	private static String clientId(MinecraftExtension extension) {
		return extension.getClient().getId().isPresent() && !extension.getClient().getId().get().isEmpty()
				? extension.getClient().getId().get()
				: extension.getVersion().get();
	}

	private static String versionInfoFileName(MinecraftExtension extension) {
		return "matcha/" + clientId(extension) + ".json";
	}

	/**
	 * Adds the remapped game jar (client or server, matching whichever of client{}/server{} was
	 * configured -- never both, see MinecraftExtension) plus its libraries as implementation
	 * dependencies, so the project compiles against real class names.
	 *
	 * The remapped jar/library dependencies are added as project.files(taskProvider.flatMap(...))
	 * Providers rather than resolved eagerly here -- Gradle defers evaluating a Provider-backed
	 * FileCollection dependency until the classpath it belongs to is actually resolved, and
	 * automatically depends on whichever task produced that Provider's value, so the remap/download
	 * tasks still only run (and get cached) through the ordinary task graph, never inside plugin
	 * configuration itself.
	 */
	private void configureDependencies(Project project, MatchaPaths paths, MinecraftExtension extension,
			TaskProvider<FetchVersionInfoTask> fetchVersionInfoTask, TaskProvider<DownloadLibrariesTask> downloadLibrariesTask) {
		// These two returns used to be silent, which is indistinguishable at compileJava time from the
		// dependencies having been added: both leave the classpath empty. Logged at lifecycle level so a
		// misconfigured (or not-yet-evaluated) extension is visible in the build output.
		if (!extension.getVersion().isPresent() || extension.getVersion().get().isEmpty()) {
			project.getLogger().lifecycle("matcha: " + project.getPath() + " has no minecraft { version(...) }; "
					+ "not adding any Minecraft dependencies.");
			return;
		}

		if (!extension.isClientConfigured() && !extension.isServerConfigured()) {
			project.getLogger().lifecycle("matcha: " + project.getPath() + " configures neither client{} nor "
					+ "server{}; not adding any Minecraft dependencies.");
			return;
		}

		project.getLogger().lifecycle("matcha: resolving Minecraft " + extension.getVersion().get()
				+ " dependencies for " + project.getPath() + " (client=" + extension.isClientConfigured() + ")");

		boolean isClient = extension.isClientConfigured();
		String downloadJarTaskName = isClient ? "downloadMinecraftClientJar" : "downloadMinecraftServerJar";

		if (!project.getTasks().getNames().contains(downloadJarTaskName)) {
			// runClient/runServer (and their downloadMinecraftClientJar/downloadMinecraftServerJar
			// dependency) are only registered once client{}/server{} has actually been configured -- see
			// the afterEvaluate block in apply(). If neither was configured, the earlier check above
			// already returned, so reaching here means client{}/server{} WAS configured but the task
			// registration afterEvaluate block (also queued via afterEvaluate) hasn't run yet relative to
			// this one; register it directly here rather than depending on afterEvaluate ordering.
			project.getTasks().register(downloadJarTaskName, DownloadMinecraftJarTask.class, task -> {
				task.setGroup("matcha");
				task.setDescription("Downloads the obfuscated Minecraft " + (isClient ? "client" : "server") + " jar");
				task.dependsOn(fetchVersionInfoTask);
				task.getVersionInfoFile().convention(fetchVersionInfoTask.flatMap(FetchVersionInfoTask::getVersionInfoFile));
				task.getClient().convention(isClient);
				task.getOutputJar().convention(project.getLayout().file(extension.getVersion().map(versionId ->
						paths.asFile(isClient ? paths.clientJar(versionId) : paths.serverJar(versionId)))));
			});
		}

		TaskProvider<RemapMinecraftJarTask> remapTask = registerRemapTask(
				project, paths, extension, fetchVersionInfoTask, isClient,
				downloadJarTaskName, isClient ? "remapMinecraftClientJar" : "remapMinecraftServerJar");

		project.getDependencies().add("implementation", project.files(remapTask.flatMap(RemapMinecraftJarTask::getOutputJar)));

		registerGenerateSourcesTask(project, paths, extension, isClient, remapTask);

		project.getDependencies().add("implementation", project.files(downloadLibrariesTask.map(task -> {
			try {
				return librariesToFiles(ResolvedLibraryManifest.read(task.getManifestFile().get().getAsFile().toPath()));
			} catch (IOException e) {
				throw new GradleException("matcha: failed to read libraries manifest for " + project.getPath(), e);
			}
		})));

		remapMinecraftLibraries(project, paths, extension, isClient);
	}

	private static List<File> librariesToFiles(List<ResolvedLibraryManifest.Entry> libraries) {
		List<File> files = new java.util.ArrayList<>();

		for (ResolvedLibraryManifest.Entry library : libraries) {
			if (library.file != null) {
				files.add(library.file.toFile());
			}
		}

		return files;
	}

	/**
	 * Resolves each minecraftLibrary(...) coordinate as a normal jar, then remaps it obfuscated -> the
	 * project's configured mappings using the SAME mapping set used for the client/server jar, so a
	 * library built against Minecraft's official obfuscated names becomes usable against whichever
	 * mappings (official/mcp/yarn/legacyFabricYarn/tinyV1/tinyV2) this project is configured with.
	 *
	 * This has no static task of its own -- the set of coordinates and each one's resolved jar are only
	 * known once Gradle resolves a detached Configuration, which (like the rest of this method) is
	 * inherently a configuration-time operation, so the actual remap work runs directly here rather than
	 * through a registered Task.
	 */
	private void remapMinecraftLibraries(Project project, MatchaPaths paths, MinecraftExtension extension, boolean isClient) {
		List<String> coordinates = extension.getMinecraftLibraries().get();

		if (coordinates.isEmpty()) {
			return;
		}

		try {
			Mappings mappings = extension.mappingsSpec();

			VersionInfo versionInfo = fetchVersionInfo(extension.getVersion().get());
			MappingsResolver mappingsResolver = new MappingsResolver(paths, new PistonDownloader(), project);
			Optional<JarMapping> mappingProvider = mappingsResolver.resolve(versionInfo, mappings, isClient);

			if (!mappingProvider.isPresent()) {
				for (String coordinate : coordinates) {
					project.getDependencies().add("implementation", coordinate);
				}

				return;
			}

			MavenCoordinateResolver mavenResolver = new MavenCoordinateResolver(project);

			for (String coordinate : coordinates) {
				File resolvedJar = mavenResolver.resolve(coordinate);

				Path outputJar = paths.mappingsDir()
						.resolve("libraries")
						.resolve(sanitize(coordinate) + "-" + mappings.cacheKey() + ".jar");

				if (!Files.exists(outputJar) || Files.size(outputJar) == 0) {
					Files.createDirectories(outputJar.getParent());
					RemappingEngine.remap(resolvedJar.toPath(), outputJar, mappingProvider.get());
				}

				project.getDependencies().add("implementation", project.files(outputJar.toFile()));
			}
		} catch (Exception e) {
			throw new GradleException("matcha: failed to remap minecraftLibrary(...) coordinates for "
					+ project.getPath() + ": " + e.getMessage(), e);
		}
	}

	/**
	 * Fetches VersionInfo directly from Piston Meta, for the eager configuration-time code paths
	 * (addReferenceDependencyWithSources, remapMinecraftLibraries) that cannot rely on
	 * FetchVersionInfoTask's own cached output file -- Gradle only executes tasks during the EXECUTION
	 * phase, so that file is never guaranteed to exist yet when these methods run.
	 */
	private static VersionInfo fetchVersionInfo(String versionId) throws IOException {
		PistonMetaClient metaClient = new PistonMetaClient();
		matchaclient.pistonapi.model.VersionManifestV2 manifest = metaClient.fetchVersionManifest();
		matchaclient.pistonapi.model.VersionManifestV2.VersionEntry entry = metaClient.findVersion(manifest, versionId);
		return metaClient.fetchVersionInfo(entry);
	}

	private static String sanitize(String coordinate) {
		return coordinate.replaceAll("[^a-zA-Z0-9.+_-]", "_");
	}
}
