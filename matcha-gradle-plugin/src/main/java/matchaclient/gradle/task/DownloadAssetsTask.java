package matchaclient.gradle.task;

import matchaclient.pistonapi.PistonDownloader;
import matchaclient.pistonapi.PistonMetaClient;
import matchaclient.pistonapi.model.AssetIndexFile;
import matchaclient.pistonapi.model.VersionInfo;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Downloads this version's asset index plus every asset object it references (sounds, textures, etc.)
 * into the shared assets directory (objects are content-addressed by hash under objects/&lt;hash-prefix&gt;,
 * so this directory is safely shared across every Minecraft version/project using the same asset objects).
 */
@CacheableTask
public abstract class DownloadAssetsTask extends DefaultTask {
	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getVersionInfoFile();

	@OutputDirectory
	public abstract DirectoryProperty getAssetsDir();

	@TaskAction
	public void run() throws Exception {
		VersionInfo versionInfo = readVersionInfo(getVersionInfoFile().get().getAsFile().toPath());
		PistonMetaClient metaClient = new PistonMetaClient();

		AssetIndexFile assetIndex = metaClient.fetchAssetIndex(versionInfo.assetIndex);

		Path assetsDir = getAssetsDir().get().getAsFile().toPath();
		Path assetIndexFile = assetsDir.resolve("indexes").resolve(versionInfo.assetIndex.id + ".json");
		Files.createDirectories(assetIndexFile.getParent());
		Files.write(assetIndexFile, metaClient.gson().toJson(assetIndex).getBytes(StandardCharsets.UTF_8));

		new PistonDownloader().downloadAssetIndexObjects(assetIndex, assetsDir);

		getLogger().lifecycle("Downloaded " + assetIndex.objects.size() + " assets for " + versionInfo.id);
	}

	private static VersionInfo readVersionInfo(Path versionInfoFile) throws IOException {
		String json = new String(Files.readAllBytes(versionInfoFile), StandardCharsets.UTF_8);
		return new PistonMetaClient().gson().fromJson(json, VersionInfo.class);
	}
}
