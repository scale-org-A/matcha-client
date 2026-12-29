package matchaclient.gradle.task;

import matchaclient.gradle.resolve.ResolvedLibraryManifest;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Extracts every resolved library's native-library classifier jar (see DownloadLibrariesTask) into a flat
 * directory, for LWJGL/OpenAL/etc.'s System.loadLibrary to find via java.library.path at launch.
 */
@CacheableTask
public abstract class ExtractNativesTask extends DefaultTask {
	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getLibrariesManifest();

	@OutputDirectory
	public abstract DirectoryProperty getNativesDir();

	@TaskAction
	public void run() throws Exception {
		List<ResolvedLibraryManifest.Entry> libraries = ResolvedLibraryManifest.read(getLibrariesManifest().get().getAsFile().toPath());
		Path nativesDir = getNativesDir().get().getAsFile().toPath();
		Files.createDirectories(nativesDir);

		int extracted = 0;

		for (ResolvedLibraryManifest.Entry library : libraries) {
			if (library.nativesFile == null) {
				continue;
			}

			try (ZipFile zip = new ZipFile(library.nativesFile.toFile())) {
				Enumeration<? extends ZipEntry> entries = zip.entries();

				while (entries.hasMoreElements()) {
					ZipEntry entry = entries.nextElement();

					if (entry.isDirectory() || entry.getName().startsWith("META-INF/")) {
						continue;
					}

					Path target = nativesDir.resolve(entry.getName());
					Files.createDirectories(target.getParent());

					try (java.io.InputStream input = zip.getInputStream(entry)) {
						Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
					}
				}
			}

			extracted++;
		}

		getLogger().lifecycle("Extracted natives from " + extracted + " libraries to " + nativesDir);
	}
}
