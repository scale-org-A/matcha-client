package matchaclient.pistonapi;

import matchaclient.pistonapi.model.AssetIndexFile;
import matchaclient.pistonapi.model.VersionInfo;
import matchaclient.pistonapi.model.VersionManifestV2;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ManifestWriter {
	private ManifestWriter() {
	}

	public static void write(VersionManifestV2 manifest, Path destination) throws IOException {
		writeJson(manifest, destination);
	}

	public static void write(VersionInfo versionInfo, Path destination) throws IOException {
		writeJson(versionInfo, destination);
	}

	public static void write(AssetIndexFile assetIndex, Path destination) throws IOException {
		writeJson(assetIndex, destination);
	}

	private static void writeJson(Object value, Path destination) throws IOException {
		if (destination.getParent() != null) {
			Files.createDirectories(destination.getParent());
		}

		Files.write(destination, PistonJson.gson().toJson(value).getBytes(StandardCharsets.UTF_8));
	}
}
