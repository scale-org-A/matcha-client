package matchaclient.gradle.task;

import matchaclient.pistonapi.PistonMetaClient;
import matchaclient.pistonapi.model.VersionInfo;
import matchaclient.pistonapi.model.VersionManifestV2;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.TaskAction;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Fetches Mojang's VersionInfo JSON for a single Minecraft version and writes it verbatim to
 * getVersionInfoFile(). Every other Minecraft-setup task (jar download, library download, natives
 * extraction, asset download, remapping) declares this file as its own @InputFile and re-parses
 * VersionInfo from it at execution time, rather than passing the parsed object between tasks directly --
 * Gradle's up-to-date checking and build cache operate on task inputs/outputs, not in-memory objects, so
 * the version info has to exist as a real file for those downstream tasks to be cacheable at all.
 */
@CacheableTask
public abstract class FetchVersionInfoTask extends DefaultTask {
	@Input
	public abstract Property<String> getVersionId();

	@OutputFile
	public abstract RegularFileProperty getVersionInfoFile();

	@TaskAction
	public void run() throws Exception {
		PistonMetaClient metaClient = new PistonMetaClient();

		VersionManifestV2 manifest = metaClient.fetchVersionManifest();
		VersionManifestV2.VersionEntry entry = metaClient.findVersion(manifest, getVersionId().get());
		VersionInfo versionInfo = metaClient.fetchVersionInfo(entry);

		Path destination = getVersionInfoFile().get().getAsFile().toPath();
		Files.createDirectories(destination.getParent());
		Files.write(destination, metaClient.gson().toJson(versionInfo).getBytes(StandardCharsets.UTF_8));

		getLogger().lifecycle("Fetched version info for " + getVersionId().get());
	}
}
