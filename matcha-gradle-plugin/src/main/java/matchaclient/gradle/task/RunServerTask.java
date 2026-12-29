package matchaclient.gradle.task;

import matchaclient.gradle.cache.MatchaPaths;
import matchaclient.gradle.resolve.ResolvedLibraryManifest;
import matchaclient.gradle.dsl.Mappings;
import matchaclient.gradle.dsl.MinecraftExtension;
import matchaclient.gradle.dsl.ServerConfiguration;
import matchaclient.gradle.resolve.MappingsResolver;
import matchaclient.gradle.mapping.model.JarMapping;
import matchaclient.gradle.mapping.util.InvertedMappingProvider;
import matchaclient.gradle.remapper.RemappingEngine;
import matchaclient.pistonapi.PistonDownloader;
import matchaclient.pistonapi.PistonMetaClient;
import matchaclient.pistonapi.model.VersionInfo;
import org.gradle.api.file.FileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.JavaExec;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.SourceSetContainer;
import org.gradle.work.DisableCachingByDefault;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

@DisableCachingByDefault(because = "Runs the Minecraft server as a long-lived process; not a cacheable build output")
public abstract class RunServerTask extends JavaExec {
	private MinecraftExtension extension;

	public void setExtension(MinecraftExtension extension) {
		this.extension = extension;
	}

	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getVersionInfoFile();

	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getObfuscatedServerJar();

	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getLibrariesManifest();

	@Override
	public void exec() {
		try {
			configureFromMinecraftVersion();
		} catch (Exception e) {
			throw new RuntimeException("matcha: failed to prepare Minecraft server launch", e);
		}

		super.exec();
	}

	private void configureFromMinecraftVersion() throws Exception {
		MatchaPaths paths = new MatchaPaths(getProject());

		ServerConfiguration server = extension.getServer();
		Mappings mappings = extension.mappingsSpec();

		VersionInfo versionInfo = readVersionInfo(getVersionInfoFile().get().getAsFile().toPath());

		if (versionInfo.downloads.server == null) {
			throw new IllegalStateException("Version " + versionInfo.id + " has no server download available");
		}

		// The ORIGINAL, untouched obfuscated server jar is what actually runs -- see RemappingEngine's
		// package Javadoc for why.
		Path obfuscatedServerJar = getObfuscatedServerJar().get().getAsFile().toPath();
		List<ResolvedLibraryManifest.Entry> libraries = ResolvedLibraryManifest.read(getLibrariesManifest().get().getAsFile().toPath());

		MappingsResolver mappingsResolver = new MappingsResolver(paths, new PistonDownloader(), getProject());
		Optional<JarMapping> devMappingProvider = mappingsResolver.resolve(versionInfo, mappings, false);

		Path gameDirectory = extension.getGameDirectory().isPresent()
				? extension.getGameDirectory().get().getAsFile().toPath()
				: getProject().getLayout().getProjectDirectory().dir("run-server").getAsFile().toPath();

		Files.createDirectories(gameDirectory);

		String mainClass = server.getMainClass().isPresent() && !server.getMainClass().get().isEmpty()
				? server.getMainClass().get()
				: readMainClassFromManifest(obfuscatedServerJar);

		List<File> classpath = new ArrayList<>();
		classpath.add(obfuscatedServerJar.toFile());
		for (ResolvedLibraryManifest.Entry library : libraries) {
			if (library.file != null) {
				classpath.add(library.file.toFile());
			}
		}

		List<String> args = new ArrayList<>();
		if (server.getNogui().get()) {
			args.add("nogui");
		}
		args.addAll(server.getExtraArgs().get());

		SourceSetContainer sourceSets = getProject().getExtensions().findByType(SourceSetContainer.class);

		if (sourceSets != null && devMappingProvider.isPresent()) {
			// remappedReferenceJar itself is never passed into the reobfuscation below -- RemappingEngine
			// only ever renames symbols already present in the jar being remapped, with no classpath-based
			// resolution step -- but its path is still needed further down to exclude it from the actual
			// game classpath.
			Path remappedReferenceJar = paths.remappedServerJar(versionInfo.id, mappings.cacheKey());
			Path reobfuscatedUserJar = reobfuscateUserCode(sourceSets, devMappingProvider.get());
			classpath.add(reobfuscatedUserJar.toFile());

			// See RunClientTask for why the REMAPPED reference jar (added as an implementation
			// dependency by MatchaPlugin so the project compiles against real names) must be excluded
			// from the actual game classpath -- it would otherwise sit alongside the real obfuscated
			// jar and split-brain class resolution between two mutually inconsistent copies.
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
		setArgs(args);
		setJvmArgs(extension.getJvmArgs().get());
		setWorkingDir(gameDirectory.toFile());
	}

	/**
	 * Piston Meta's VersionInfo.mainClass is always the CLIENT's entry point -- there is no separate
	 * server main class field in the manifest at all, since Mojang's server jar is just a self-contained
	 * launcher jar declaring its own entry point in its own META-INF/MANIFEST.MF (net.minecraft.server.
	 * MinecraftServer). The server always runs against the ORIGINAL obfuscated jar (see RemappingEngine's
	 * package Javadoc for why), so the obfuscated name read from that jar's own manifest is exactly the
	 * one to launch with -- no translation needed.
	 */
	private static String readMainClassFromManifest(Path jarFile) throws IOException {
		try (JarFile jar = new JarFile(jarFile.toFile())) {
			Manifest manifest = jar.getManifest();

			if (manifest == null) {
				throw new IllegalStateException("Server jar " + jarFile + " has no manifest");
			}

			String mainClass = manifest.getMainAttributes().getValue(Attributes.Name.MAIN_CLASS);

			if (mainClass == null) {
				throw new IllegalStateException("Server jar " + jarFile + " manifest has no Main-Class attribute");
			}

			return mainClass;
		}
	}

	private Path reobfuscateUserCode(SourceSetContainer sourceSets, JarMapping devMappingProvider) throws Exception {
		Path buildDir = getProject().getLayout().getBuildDirectory().get().getAsFile().toPath().resolve("matcha");
		Files.createDirectories(buildDir);

		Path packagedJar = buildDir.resolve(getProject().getName() + "-dev.jar");
		packageClassesDirs(sourceSets, packagedJar);

		Path reobfuscatedJar = buildDir.resolve(getProject().getName() + "-dev-reobf.jar");
		Files.deleteIfExists(reobfuscatedJar);

		JarMapping reobfMappingProvider = InvertedMappingProvider.invert(devMappingProvider);

		RemappingEngine.remap(packagedJar, reobfuscatedJar, reobfMappingProvider);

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
}
