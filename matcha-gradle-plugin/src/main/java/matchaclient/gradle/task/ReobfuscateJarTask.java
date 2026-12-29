package matchaclient.gradle.task;

import matchaclient.gradle.cache.MatchaPaths;
import matchaclient.gradle.dsl.Mappings;
import matchaclient.gradle.dsl.MinecraftExtension;
import matchaclient.gradle.mapping.model.JarMapping;
import matchaclient.gradle.mapping.util.InvertedMappingProvider;
import matchaclient.gradle.resolve.MappingsResolver;
import matchaclient.gradle.remapper.RemappingEngine;
import matchaclient.pistonapi.PistonDownloader;
import matchaclient.pistonapi.PistonMetaClient;
import matchaclient.pistonapi.model.VersionInfo;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Reobfuscates a compiled jar (e.g. this project's own `jar` task output) from the project's configured
 * mappings back to Minecraft's real obfuscated names, so it can be distributed and run standalone
 * against a vanilla, unmodified obfuscated Minecraft jar. If the jar contains a Mixin config, also
 * generates a runtime refmap (see RemappingEngine) so the same compiled mixin classes correctly target
 * the real obfuscated Minecraft classes.
 */
@DisableCachingByDefault(because = "Depends on external Minecraft mapping downloads; not worth caching")
public abstract class ReobfuscateJarTask extends DefaultTask {
	private MinecraftExtension extension;

	public void setExtension(MinecraftExtension extension) {
		this.extension = extension;
	}

	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getInputJar();

	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getVersionInfoFile();

	@OutputFile
	public abstract RegularFileProperty getOutputJar();

	/**
	 * The compiled classes' compile classpath (Minecraft reference jar + libraries) -- needed because the
	 * mod jar being reobfuscated routinely extends/implements Minecraft classes it doesn't itself
	 * declare, and SRG only maps a member on the class that DECLARES it. Resolving which declaring class
	 * actually owns an inherited member requires seeing those classes' supertype chains too.
	 */
	@Classpath
	public abstract ConfigurableFileCollection getClasspath();

	@TaskAction
	public void run() throws Exception {
		MatchaPaths paths = new MatchaPaths(getProject());
		MappingsResolver mappingsResolver = new MappingsResolver(paths, new PistonDownloader(), getProject());

		Mappings mappings = extension.mappingsSpec();
		boolean isClient = extension.isClientConfigured();

		VersionInfo versionInfo = readVersionInfo(getVersionInfoFile().get().getAsFile().toPath());

		Optional<JarMapping> devMappingProvider = mappingsResolver.resolve(versionInfo, mappings, isClient);

		if (!devMappingProvider.isPresent()) {
			throw new IllegalStateException("Cannot reobfuscate: version " + versionInfo.id + " has no mapping information to invert (jar is already unobfuscated for this version)");
		}

		JarMapping reobfMappingProvider = InvertedMappingProvider.invert(devMappingProvider.get());

		Path inputJar = getInputJar().get().getAsFile().toPath();
		Path outputJar = getOutputJar().get().getAsFile().toPath();

		List<Path> classpathJars = getClasspath().getFiles().stream()
				.map(java.io.File::toPath)
				.collect(Collectors.toList());

		RemappingEngine.remap(inputJar, outputJar, reobfMappingProvider, classpathJars);

		getLogger().lifecycle("Reobfuscated jar written to " + outputJar);
	}

	private static VersionInfo readVersionInfo(Path versionInfoFile) throws Exception {
		String json = new String(Files.readAllBytes(versionInfoFile), StandardCharsets.UTF_8);
		return new PistonMetaClient().gson().fromJson(json, VersionInfo.class);
	}
}
