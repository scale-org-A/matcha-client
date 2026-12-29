package matchaclient.pistonapi;

import matchaclient.pistonapi.http.HttpTransport;
import matchaclient.pistonapi.http.UrlConnectionHttpTransport;
import matchaclient.pistonapi.model.AssetIndexFile;
import matchaclient.pistonapi.model.AssetObject;
import matchaclient.pistonapi.model.DownloadArtifact;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;

public class PistonDownloader {
	public static final String RESOURCES_BASE_URL = "https://resources.download.minecraft.net";

	private final HttpTransport transport;

	public PistonDownloader() {
		this(new UrlConnectionHttpTransport());
	}

	public PistonDownloader(HttpTransport transport) {
		this.transport = transport;
	}

	public Path download(String url, Path destination, String expectedSha1) throws IOException {
		if (expectedSha1 != null && Files.exists(destination) && matchesSha1(destination, expectedSha1)) {
			return destination;
		}

		Files.createDirectories(destination.getParent());

		transport.downloadToFile(url, destination);

		if (expectedSha1 != null && !matchesSha1(destination, expectedSha1)) {
			throw new IOException("SHA-1 mismatch for " + url);
		}

		return destination;
	}

	public Path downloadArtifact(DownloadArtifact artifact, Path destination) throws IOException {
		return download(artifact.url, destination, artifact.sha1);
	}

	public Path downloadAsset(AssetObject asset, Path assetsRoot) throws IOException {
		Path destination = assetsRoot.resolve("objects").resolve(asset.hashPrefix()).resolve(asset.hash);
		String url = RESOURCES_BASE_URL + "/" + asset.remotePath();
		return download(url, destination, asset.hash);
	}

	public void downloadAssetIndexObjects(AssetIndexFile index, Path assetsRoot) throws IOException {
		for (Map.Entry<String, AssetObject> entry : index.objects.entrySet()) {
			downloadAsset(entry.getValue(), assetsRoot);
		}
	}

	public static boolean matchesSha1(Path file, String expectedSha1) throws IOException {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-1");
			byte[] hash = digest.digest(Files.readAllBytes(file));
			return toHex(hash).equalsIgnoreCase(expectedSha1);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-1 not available", e);
		}
	}

	private static String toHex(byte[] bytes) {
		StringBuilder builder = new StringBuilder(bytes.length * 2);

		for (byte b : bytes) {
			builder.append(String.format("%02x", b));
		}

		return builder.toString();
	}
}
