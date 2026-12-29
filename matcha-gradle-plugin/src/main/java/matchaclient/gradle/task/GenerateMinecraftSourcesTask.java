package matchaclient.gradle.task;

import matchaclient.gradle.cache.MatchaPaths;
import matchaclient.gradle.decompiler.SourceJarGenerator;
import matchaclient.gradle.dsl.Mappings;
import matchaclient.gradle.mapping.model.JarMapping;
import matchaclient.gradle.resolve.MappingsResolver;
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
 * Decompiles the remapped Minecraft client/server jar (with CFR) into a standalone sources jar, for a
 * user who explicitly wants readable decompiled source to browse -- e.g. by manually attaching the
 * output as an IDE library. Never wired into any other task's dependencies or the compile classpath:
 * CFR decompiling ~1600 classes at once is slow and memory-heavy (see SourceJarGenerator), so it must
 * only ever run when a user directly requests this task, never as a side effect of an ordinary build.
 */
@CacheableTask
public abstract class GenerateMinecraftSourcesTask extends DefaultTask {
	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getVersionInfoFile();

	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getInputJar();

	@Input
	public abstract Property<Boolean> getClient();

	/**
	 * Not a task input: Mappings is a plain DSL object with no useful equals/hashCode for Gradle's
	 * snapshotting, and its actual identity for caching purposes is already captured by getMappingsKey().
	 */
	@Internal
	public abstract Property<Mappings> getMappings();

	@Input
	public abstract Property<String> getMappingsKey();

	@OutputFile
	public abstract RegularFileProperty getOutputSourcesJar();

	@TaskAction
	public void run() throws Exception {
		VersionInfo versionInfo = readVersionInfo(getVersionInfoFile().get().getAsFile().toPath());
		boolean isClient = getClient().get();

		MatchaPaths paths = new MatchaPaths(getProject());
		MappingsResolver mappingsResolver = new MappingsResolver(paths, new PistonDownloader(), getProject());

		Optional<JarMapping> mapping = mappingsResolver.resolve(versionInfo, getMappings().get(), isClient);

		if (!mapping.isPresent()) {
			throw new IOException("Could not resolve " + getMappings().get() + " mappings for Minecraft "
					+ versionInfo.id + " (" + (isClient ? "client" : "server") + "); cannot generate sources.");
		}

		Path inputJar = getInputJar().get().getAsFile().toPath();
		Path outputSourcesJar = getOutputSourcesJar().get().getAsFile().toPath();

		SourceJarGenerator.generate(inputJar, outputSourcesJar, mapping.get());

		getLogger().lifecycle("Generated sources jar for " + (isClient ? "client" : "server") + " "
				+ versionInfo.id + " -> " + outputSourcesJar);
	}

	private static VersionInfo readVersionInfo(Path versionInfoFile) throws IOException {
		String json = new String(Files.readAllBytes(versionInfoFile), StandardCharsets.UTF_8);
		return new PistonMetaClient().gson().fromJson(json, VersionInfo.class);
	}
}
