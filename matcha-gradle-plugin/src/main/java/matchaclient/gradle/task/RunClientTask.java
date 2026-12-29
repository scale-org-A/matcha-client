package matchaclient.gradle.task;

import matchaclient.gradle.cache.MatchaPaths;
import matchaclient.gradle.resolve.ResolvedLibraryManifest;
import matchaclient.gradle.dsl.ClientConfiguration;
import matchaclient.gradle.dsl.Mappings;
import matchaclient.gradle.dsl.MinecraftExtension;
import matchaclient.gradle.resolve.MappingsResolver;
import matchaclient.gradle.mapping.model.JarMapping;
import matchaclient.gradle.mapping.util.InvertedMappingProvider;
import matchaclient.gradle.remapper.RemappingEngine;
import matchaclient.pistonapi.PistonDownloader;
import matchaclient.pistonapi.PistonMetaClient;
import matchaclient.pistonapi.RuleEvaluator;
import matchaclient.pistonapi.model.Argument;
import matchaclient.pistonapi.model.VersionInfo;
import matchaclient.pistonapi.system.SystemInfo;
import org.gradle.api.file.FileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.JavaExec;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.SourceSetContainer;
import org.gradle.work.DisableCachingByDefault;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

@DisableCachingByDefault(because = "Runs the Minecraft client as a long-lived process; not a cacheable build output")
public abstract class RunClientTask extends JavaExec {
	private MinecraftExtension extension;

	public void setExtension(MinecraftExtension extension) {
		this.extension = extension;
	}

	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getVersionInfoFile();

	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getObfuscatedClientJar();

	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getLibrariesManifest();

	@org.gradle.api.tasks.InputDirectory
	@PathSensitive(PathSensitivity.NONE)
	public abstract org.gradle.api.file.DirectoryProperty getNativesDir();

	@org.gradle.api.tasks.InputDirectory
	@PathSensitive(PathSensitivity.NONE)
	public abstract org.gradle.api.file.DirectoryProperty getAssetsDir();

	@Override
	public void exec() {
		try {
			configureFromMinecraftVersion();
		} catch (Exception e) {
			throw new RuntimeException("matcha: failed to prepare Minecraft client launch", e);
		}

		super.exec();
	}

	private void configureFromMinecraftVersion() throws Exception {
		MatchaPaths paths = new MatchaPaths(getProject());

		ClientConfiguration client = extension.getClient();
		Mappings mappings = extension.mappingsSpec();

		VersionInfo versionInfo = readVersionInfo(getVersionInfoFile().get().getAsFile().toPath());

		// The ORIGINAL, untouched obfuscated client jar is what actually runs -- see RemappingEngine's
		// package Javadoc for why remapping the Minecraft jar into real packages and running against
		// that instead is unsafe (it can silently break same-package protected/package-private access
		// that vanilla relies on, with no reliable general fix short of reobfuscating on every launch,
		// which is exactly what this task now does for the user's OWN code instead).
		Path obfuscatedClientJar = getObfuscatedClientJar().get().getAsFile().toPath();
		List<ResolvedLibraryManifest.Entry> libraries = ResolvedLibraryManifest.read(getLibrariesManifest().get().getAsFile().toPath());
		Path nativesDir = getNativesDir().get().getAsFile().toPath();
		Path assetsDir = getAssetsDir().get().getAsFile().toPath();

		MappingsResolver mappingsResolver = new MappingsResolver(paths, new PistonDownloader(), getProject());
		Optional<JarMapping> devMappingProvider = mappingsResolver.resolve(versionInfo, mappings, true);

		Path gameDirectory = extension.getGameDirectory().isPresent()
				? extension.getGameDirectory().get().getAsFile().toPath()
				: getProject().getLayout().getProjectDirectory().dir("run").getAsFile().toPath();

		Files.createDirectories(gameDirectory);

		String clientId = client.getId().isPresent() && !client.getId().get().isEmpty()
				? client.getId().get()
				: versionInfo.id;

		String mainClass = client.getMainClass().isPresent() && !client.getMainClass().get().isEmpty()
				? client.getMainClass().get()
				: versionInfo.mainClass;

		Map<String, String> substitutions = new HashMap<>();
		substitutions.put("auth_player_name", client.getUsername().get());
		substitutions.put("version_name", clientId);
		substitutions.put("game_directory", gameDirectory.toString());
		substitutions.put("assets_root", assetsDir.toString());
		substitutions.put("assets_index_name", versionInfo.assetIndex.id);
		substitutions.put("auth_uuid", client.getUuid().get());
		substitutions.put("auth_access_token", client.getAccessToken().get());
		substitutions.put("user_properties", "{}");
		substitutions.put("user_type", client.getUserType().get());
		substitutions.put("version_type", versionInfo.type);
		substitutions.put("natives_directory", nativesDir.toString());
		substitutions.put("launcher_name", "matcha");
		substitutions.put("launcher_version", "1.0");

		if (client.getResolutionWidth().isPresent()) {
			substitutions.put("resolution_width", String.valueOf(client.getResolutionWidth().get()));
		}

		if (client.getResolutionHeight().isPresent()) {
			substitutions.put("resolution_height", String.valueOf(client.getResolutionHeight().get()));
		}

		if (!client.getQuickPlaySingleplayer().get().isEmpty()) {
			substitutions.put("quickPlaySingleplayer", client.getQuickPlaySingleplayer().get());
		}

		if (!client.getQuickPlayMultiplayer().get().isEmpty()) {
			substitutions.put("quickPlayMultiplayer", client.getQuickPlayMultiplayer().get());
		}

		if (!client.getQuickPlayRealms().get().isEmpty()) {
			substitutions.put("quickPlayRealms", client.getQuickPlayRealms().get());
		}

		Map<String, Boolean> features = new HashMap<>();
		features.put("is_demo_user", client.getDemo().get());
		features.put("has_custom_resolution", client.getResolutionWidth().isPresent() && client.getResolutionHeight().isPresent());
		features.put("has_quick_plays_support", false);
		features.put("is_quick_play_singleplayer", !client.getQuickPlaySingleplayer().get().isEmpty());
		features.put("is_quick_play_multiplayer", !client.getQuickPlayMultiplayer().get().isEmpty());
		features.put("is_quick_play_realms", !client.getQuickPlayRealms().get().isEmpty());

		RuleEvaluator ruleEvaluator = new RuleEvaluator(SystemInfo.current(features));

		List<String> gameArgs = new ArrayList<>(LaunchArguments.gameArguments(versionInfo, ruleEvaluator, substitutions));
		gameArgs.addAll(client.getExtraProgramArgs().get());

		List<String> jvmArgs = new ArrayList<>();

		// Legacy versions (pre-1.13) have no arguments.jvm block at all, so java.library.path must be
		// set explicitly here rather than relying on substitution into a JVM argument token that may
		// not exist for this version. LWJGL/OpenAL/etc. load via System.loadLibrary, which only
		// searches java.library.path -- without this, native library loading fails at runtime even
		// though the natives were extracted correctly.
		jvmArgs.add("-Djava.library.path=" + nativesDir);
		jvmArgs.add("-Djna.tmpdir=" + nativesDir);
		jvmArgs.add("-Dorg.lwjgl.librarypath=" + nativesDir);

		jvmArgs.addAll(LaunchArguments.jvmArguments(versionInfo, ruleEvaluator, substitutions));
		jvmArgs.addAll(extension.getJvmArgs().get());

		List<File> classpath = new ArrayList<>();
		classpath.add(obfuscatedClientJar.toFile());
		for (ResolvedLibraryManifest.Entry library : libraries) {
			if (library.file != null) {
				classpath.add(library.file.toFile());
			}
		}

		SourceSetContainer sourceSets = getProject().getExtensions().findByType(SourceSetContainer.class);

		if (sourceSets != null && devMappingProvider.isPresent()) {
			// remappedReferenceJar itself is never passed into the reobfuscation below -- its path is
			// still needed further down to exclude it (and its decompile-repo copy) from the actual game
			// classpath.
			Path remappedReferenceJar = paths.remappedClientJar(versionInfo.id, mappings.cacheKey());

			// The reobf hierarchy walk (see MappingRemapper.ownerAndSupertypes) resolves supertypes by the
			// class names as they appear in the bytecode being remapped -- i.e. the NAMED/deobfuscated
			// names the mod's compiled code actually references (net.minecraft.client.renderer.texture.
			// DynamicTexture, etc), not the raw obfuscated ones. So the classpath fed into that hierarchy
			// must be the named reference jar, not the obfuscated client jar.
			List<Path> reobfClasspath = new ArrayList<>();
			reobfClasspath.add(remappedReferenceJar);
			for (ResolvedLibraryManifest.Entry library : libraries) {
				if (library.file != null) {
					reobfClasspath.add(library.file);
				}
			}

			Path reobfuscatedUserJar = reobfuscateUserCode(sourceSets, devMappingProvider.get(), reobfClasspath);
			classpath.add(reobfuscatedUserJar.toFile());

			// MatchaPlugin.configureDependencies() added the REMAPPED Minecraft jar as an implementation
			// dependency (so the project compiles against real names) -- that reference jar must never
			// reach the actual game classpath, since it would sit alongside the real obfuscated jar we
			// just added above and split-brain class resolution between two different, mutually
			// inconsistent copies of the same Minecraft classes (this was the actual cause of
			// IllegalAccessError persisting even after switching to launch against the obfuscated jar:
			// the remapped reference jar was never excluded, only the project's own class output was).
			// Dependencies of the user's own code (Mixin, LaunchWrapper, etc.) still need their real
			// (unobfuscated) classes on the classpath -- only the Minecraft jar itself must be excluded.
			FileCollection nonProjectClasspath = sourceSets.getByName("main").getRuntimeClasspath()
					.minus(sourceSets.getByName("main").getOutput())
					.filter(file -> !file.toPath().equals(remappedReferenceJar));

			setClasspath(nonProjectClasspath.plus(getProject().files((Object[]) classpath.toArray(new File[0]))));
		} else {
			FileCollection projectClasspath = sourceSets != null
					? sourceSets.getByName("main").getRuntimeClasspath()
					: getProject().files();

			setClasspath(projectClasspath.plus(getProject().files((Object[]) classpath.toArray(new File[0]))));
		}

		getMainClass().set(mainClass);
		setArgs(gameArgs);
		setJvmArgs(jvmArgs);
		setWorkingDir(gameDirectory.toFile());
	}

	/**
	 * Packages the project's own compiled classes/resources into a jar and reobfuscates it (named ->
	 * obfuscated) so it can run directly against the ORIGINAL obfuscated Minecraft jar, using the same
	 * pipeline as ReobfuscateJarTask (including Mixin refmap generation).
	 */
	private Path reobfuscateUserCode(SourceSetContainer sourceSets, JarMapping devMappingProvider, List<Path> classpathJars) throws Exception {
		Path buildDir = getProject().getLayout().getBuildDirectory().get().getAsFile().toPath().resolve("matcha");
		Files.createDirectories(buildDir);

		Path packagedJar = buildDir.resolve(getProject().getName() + "-dev.jar");
		packageClassesDirs(sourceSets, packagedJar);

		Path reobfuscatedJar = buildDir.resolve(getProject().getName() + "-dev-reobf.jar");
		Files.deleteIfExists(reobfuscatedJar);

		JarMapping reobfMappingProvider = InvertedMappingProvider.invert(devMappingProvider);

		RemappingEngine.remap(packagedJar, reobfuscatedJar, reobfMappingProvider, classpathJars);

		return reobfuscatedJar;
	}

	private static void packageClassesDirs(SourceSetContainer sourceSets, Path outputJar) throws Exception {
		Files.deleteIfExists(outputJar);
		Files.createDirectories(outputJar.getParent());

		try (JarOutputStream jarOut = new JarOutputStream(Files.newOutputStream(outputJar))) {
			for (File classesDir : sourceSets.getByName("main").getOutput().getClassesDirs()) {
				addDirectoryToJar(classesDir.toPath(), classesDir.toPath(), jarOut);
			}

			File resourcesDir = sourceSets.getByName("main").getOutput().getResourcesDir();

			if (resourcesDir != null && resourcesDir.exists()) {
				addDirectoryToJar(resourcesDir.toPath(), resourcesDir.toPath(), jarOut);
			}
		}
	}

	private static void addDirectoryToJar(Path root, Path dir, JarOutputStream jarOut) throws Exception {
		if (!Files.exists(dir)) {
			return;
		}

		try (java.util.stream.Stream<Path> paths = Files.walk(dir)) {
			for (Path path : (Iterable<Path>) paths.filter(Files::isRegularFile)::iterator) {
				String entryName = root.relativize(path).toString().replace(File.separatorChar, '/');
				jarOut.putNextEntry(new JarEntry(entryName));
				Files.copy(path, jarOut);
				jarOut.closeEntry();
			}
		}
	}

	private static VersionInfo readVersionInfo(Path versionInfoFile) throws Exception {
		String json = new String(Files.readAllBytes(versionInfoFile), StandardCharsets.UTF_8);
		return new PistonMetaClient().gson().fromJson(json, VersionInfo.class);
	}

	public static final class LaunchArguments {
		private LaunchArguments() {
		}

		public static List<String> gameArguments(VersionInfo versionInfo, RuleEvaluator ruleEvaluator, Map<String, String> substitutions) {
			List<String> result = new ArrayList<>();

			if (versionInfo.usesLegacyArguments()) {
				for (String token : versionInfo.legacyMinecraftArguments.split(" ")) {
					result.add(substitute(token, substitutions));
				}

				return result;
			}

			for (Argument argument : versionInfo.arguments.game) {
				if (!ruleEvaluator.allows(argument.rules)) {
					continue;
				}

				for (String value : argument.values) {
					result.add(substitute(value, substitutions));
				}
			}

			return result;
		}

		public static List<String> jvmArguments(VersionInfo versionInfo, RuleEvaluator ruleEvaluator, Map<String, String> substitutions) {
			List<String> result = new ArrayList<>();

			if (versionInfo.arguments == null || versionInfo.arguments.jvm == null) {
				return result;
			}

			for (Argument argument : versionInfo.arguments.jvm) {
				if (!ruleEvaluator.allows(argument.rules)) {
					continue;
				}

				for (String value : argument.values) {
					result.add(substitute(value, substitutions));
				}
			}

			return result;
		}

		private static String substitute(String token, Map<String, String> substitutions) {
			String result = token;

			for (Map.Entry<String, String> entry : substitutions.entrySet()) {
				result = result.replace("${" + entry.getKey() + "}", entry.getValue());
			}

			return result;
		}
	}
}
