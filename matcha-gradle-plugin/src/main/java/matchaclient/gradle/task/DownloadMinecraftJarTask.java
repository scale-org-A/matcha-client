package matchaclient.gradle.task;

import matchaclient.pistonapi.PistonDownloader;
import matchaclient.pistonapi.PistonMetaClient;
import matchaclient.pistonapi.model.VersionInfo;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Downloads the obfuscated Minecraft client or server jar for a version, verified against the SHA-1
 * Mojang's own manifest declares. Client vs. server is a plain @Input flag rather than two separate task
 * classes, since the download logic is otherwise identical and only the manifest's downloads.client vs.
 * downloads.server artifact differs.
 */
@CacheableTask
public abstract class DownloadMinecraftJarTask extends DefaultTask {
	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getVersionInfoFile();

	@Input
	public abstract Property<Boolean> getClient();

	@OutputFile
	public abstract RegularFileProperty getOutputJar();

	@TaskAction
	public void run() throws Exception {
		VersionInfo versionInfo = readVersionInfo(getVersionInfoFile().get().getAsFile().toPath());
		boolean isClient = getClient().get();

		matchaclient.pistonapi.model.DownloadArtifact artifact = isClient
				? versionInfo.downloads.client
				: versionInfo.downloads.server;

		if (artifact == null) {
			throw new IllegalStateException("Version " + versionInfo.id + " has no "
					+ (isClient ? "client" : "server") + " download available");
		}

		new PistonDownloader().downloadArtifact(artifact, getOutputJar().get().getAsFile().toPath());

		getLogger().lifecycle("Downloaded " + (isClient ? "client" : "server") + " jar for " + versionInfo.id);
	}

	private static VersionInfo readVersionInfo(java.nio.file.Path versionInfoFile) throws Exception {
		String json = new String(Files.readAllBytes(versionInfoFile), StandardCharsets.UTF_8);
		return new PistonMetaClient().gson().fromJson(json, VersionInfo.class);
	}
}
