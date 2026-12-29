package matchaclient.gradle.task;

import matchaclient.gradle.cache.MatchaPaths;
import matchaclient.gradle.dsl.Mappings;
import matchaclient.gradle.resolve.MappingsResolver;
import matchaclient.gradle.mapping.model.JarMapping;
import matchaclient.gradle.remapper.RemappingEngine;
import matchaclient.pistonapi.PistonDownloader;
import matchaclient.pistonapi.PistonMetaClient;
import matchaclient.pistonapi.model.VersionInfo;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Remaps an obfuscated Minecraft client/server jar to the project's configured mappings (obfuscated ->
 * MCP/Yarn/Tiny/official-named), using the same ASM-based RemappingEngine/MatchaClassRemapper pipeline
 * used for reobfuscation. getMappingsKey() is a plain @Input (rather than deriving cache identity from
 * the Mappings DSL object itself, which isn't a simple serializable value) so a change in minecraft {
 * mappings(...) } correctly invalidates this task's up-to-date/build-cache state -- see
 * Mappings.cacheKey(), which computes exactly this string from the same spec.
 */
@CacheableTask
public abstract class RemapMinecraftJarTask extends DefaultTask {
	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getVersionInfoFile();

	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getInputJar();

	@Input
	public abstract Property<Boolean> getClient();

	@Input
	public abstract Property<String> getMappingsKey();

	/**
	 * Not a task input: Mappings is a plain DSL object with no useful equals/hashCode for Gradle's
	 * snapshotting, and its actual identity for caching purposes is already captured by getMappingsKey().
	 */
	@Internal
	public abstract Property<Mappings> getMappings();

	@OutputFile
	public abstract RegularFileProperty getOutputJar();

	@TaskAction
	public void run() throws Exception {
		VersionInfo versionInfo = readVersionInfo(getVersionInfoFile().get().getAsFile().toPath());
		boolean isClient = getClient().get();

		MatchaPaths paths = new MatchaPaths(getProject());
		MappingsResolver mappingsResolver = new MappingsResolver(paths, new PistonDownloader(), getProject());

		Optional<JarMapping> mapping = mappingsResolver.resolve(versionInfo, getMappings().get(), isClient);

		if (!mapping.isPresent()) {
			// Returning inputJar here would hand back the raw OBFUSCATED game jar, which still looks
			// plausible (right size, right filename, resolves fine) but carries almost no net.minecraft.*
			// classes -- so the failure only surfaces hundreds of "package net.minecraft.* does not exist"
			// errors later in compileJava, pointing nowhere near the real cause.
			throw new IOException("Could not resolve " + getMappings().get() + " mappings for Minecraft "
					+ versionInfo.id + " (" + (isClient ? "client" : "server") + "). Refusing to fall back to "
					+ "the obfuscated jar; nothing would compile against it.");
		}

		Path inputJar = getInputJar().get().getAsFile().toPath();
		Path outputJar = getOutputJar().get().getAsFile().toPath();

		RemappingEngine.remap(inputJar, outputJar, mapping.get());

		getLogger().lifecycle("Remapped " + (isClient ? "client" : "server") + " jar for " + versionInfo.id
				+ " -> " + outputJar);
	}

	private static VersionInfo readVersionInfo(Path versionInfoFile) throws IOException {
		String json = new String(Files.readAllBytes(versionInfoFile), StandardCharsets.UTF_8);
		return new PistonMetaClient().gson().fromJson(json, VersionInfo.class);
	}
}
