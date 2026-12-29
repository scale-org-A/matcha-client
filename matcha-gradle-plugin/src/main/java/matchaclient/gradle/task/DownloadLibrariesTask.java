package matchaclient.gradle.task;

import matchaclient.gradle.resolve.ResolvedLibraryManifest;
import matchaclient.pistonapi.PistonDownloader;
import matchaclient.pistonapi.PistonMetaClient;
import matchaclient.pistonapi.RuleEvaluator;
import matchaclient.pistonapi.model.DownloadArtifact;
import matchaclient.pistonapi.model.Library;
import matchaclient.pistonapi.model.LibraryDownloads;
import matchaclient.pistonapi.model.VersionInfo;
import matchaclient.pistonapi.system.SystemInfo;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Downloads every library (and, where present, native-library classifier for the current platform) this
 * version's manifest lists that RuleEvaluator allows on this OS/arch. The resolved list (name + on-disk
 * artifact/natives paths) is written as a JSON manifest (see ResolvedLibraryManifest) rather than only a
 * directory of files, since downstream tasks (ExtractNativesTask, RemapMinecraftJarTask) need the
 * structured name-to-path mapping, not just "some files changed under this directory".
 */
@CacheableTask
public abstract class DownloadLibrariesTask extends DefaultTask {
	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getVersionInfoFile();

	@OutputDirectory
	public abstract DirectoryProperty getLibrariesDir();

	@OutputFile
	public abstract RegularFileProperty getManifestFile();

	@TaskAction
	public void run() throws Exception {
		VersionInfo versionInfo = readVersionInfo(getVersionInfoFile().get().getAsFile().toPath());

		Path librariesDir = getLibrariesDir().get().getAsFile().toPath();
		PistonDownloader downloader = new PistonDownloader();
		SystemInfo systemInfo = SystemInfo.current();
		RuleEvaluator ruleEvaluator = new RuleEvaluator(systemInfo);

		List<ResolvedLibraryManifest.Entry> resolved = new ArrayList<>();

		for (Library library : versionInfo.libraries) {
			if (!ruleEvaluator.allows(library.rules)) {
				continue;
			}

			Path artifactFile = null;
			LibraryDownloads downloads = library.downloads;

			if (downloads != null && downloads.artifact != null) {
				artifactFile = librariesDir.resolve(downloads.artifact.path);
				downloader.downloadArtifact(downloads.artifact, artifactFile);
			}

			Path nativesFile = null;

			if (library.hasNatives()) {
				String classifier = library.nativesClassifierFor(systemInfo);

				if (classifier != null && downloads != null && downloads.classifiers != null) {
					DownloadArtifact nativesArtifact = downloads.classifiers.get(classifier);

					if (nativesArtifact != null) {
						nativesFile = librariesDir.resolve(nativesArtifact.path);
						downloader.downloadArtifact(nativesArtifact, nativesFile);
					}
				}
			}

			resolved.add(new ResolvedLibraryManifest.Entry(library.name, artifactFile, nativesFile));
		}

		ResolvedLibraryManifest.write(getManifestFile().get().getAsFile().toPath(), resolved);

		getLogger().lifecycle("Downloaded " + resolved.size() + " libraries for " + versionInfo.id);
	}

	private static VersionInfo readVersionInfo(Path versionInfoFile) throws IOException {
		String json = new String(Files.readAllBytes(versionInfoFile), StandardCharsets.UTF_8);
		return new PistonMetaClient().gson().fromJson(json, VersionInfo.class);
	}
}
