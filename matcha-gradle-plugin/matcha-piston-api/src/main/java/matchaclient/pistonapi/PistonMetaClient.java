package matchaclient.pistonapi;

import com.google.gson.Gson;
import matchaclient.pistonapi.http.HttpTransport;
import matchaclient.pistonapi.http.UrlConnectionHttpTransport;
import matchaclient.pistonapi.model.AssetIndexFile;
import matchaclient.pistonapi.model.AssetIndexReference;
import matchaclient.pistonapi.model.VersionInfo;
import matchaclient.pistonapi.model.VersionManifestV2;

import java.io.IOException;

public class PistonMetaClient {
	public static final String VERSION_MANIFEST_V2_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";

	private final HttpTransport transport;
	private final Gson gson;

	public PistonMetaClient() {
		this(new UrlConnectionHttpTransport());
	}

	public PistonMetaClient(HttpTransport transport) {
		this.transport = transport;
		this.gson = PistonJson.gson();
	}

	public VersionManifestV2 fetchVersionManifest() throws IOException {
		return fetchVersionManifest(VERSION_MANIFEST_V2_URL);
	}

	public VersionManifestV2 fetchVersionManifest(String manifestUrl) throws IOException {
		return fetchJson(manifestUrl, VersionManifestV2.class);
	}

	public VersionManifestV2.VersionEntry findVersion(VersionManifestV2 manifest, String versionId) {
		for (VersionManifestV2.VersionEntry entry : manifest.versions) {
			if (entry.id.equals(versionId)) {
				return entry;
			}
		}

		throw new IllegalArgumentException("No such version in manifest: " + versionId);
	}

	public VersionInfo fetchVersionInfo(VersionManifestV2.VersionEntry entry) throws IOException {
		return fetchJson(entry.url, VersionInfo.class);
	}

	public VersionInfo fetchVersionInfo(String versionId) throws IOException {
		VersionManifestV2 manifest = fetchVersionManifest();
		return fetchVersionInfo(findVersion(manifest, versionId));
	}

	public AssetIndexFile fetchAssetIndex(AssetIndexReference reference) throws IOException {
		return fetchJson(reference.url, AssetIndexFile.class);
	}

	public <T> T fetchJson(String url, Class<T> type) throws IOException {
		String body = fetchString(url);
		return gson.fromJson(body, type);
	}

	public String fetchString(String url) throws IOException {
		return transport.getString(url);
	}

	public Gson gson() {
		return gson;
	}
}
