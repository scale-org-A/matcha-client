package matchaclient.pistonapi;

import matchaclient.pistonapi.model.VersionManifestV2;

import java.util.ArrayList;
import java.util.List;

public class VersionManifestBuilder {
	private String latestRelease;
	private String latestSnapshot;
	private final List<VersionManifestV2.VersionEntry> versions = new ArrayList<>();

	public VersionManifestBuilder latest(String release, String snapshot) {
		this.latestRelease = release;
		this.latestSnapshot = snapshot;
		return this;
	}

	public VersionManifestBuilder addVersion(VersionManifestV2.VersionEntry entry) {
		versions.add(entry);
		return this;
	}

	public VersionManifestBuilder addVersion(String id, String type, String url, String time, String releaseTime, String sha1, int complianceLevel) {
		VersionManifestV2.VersionEntry entry = new VersionManifestV2.VersionEntry();
		entry.id = id;
		entry.type = type;
		entry.url = url;
		entry.time = time;
		entry.releaseTime = releaseTime;
		entry.sha1 = sha1;
		entry.complianceLevel = complianceLevel;
		return addVersion(entry);
	}

	public VersionManifestV2 build() {
		VersionManifestV2 manifest = new VersionManifestV2();

		manifest.latest = new VersionManifestV2.Latest();
		manifest.latest.release = latestRelease;
		manifest.latest.snapshot = latestSnapshot;

		manifest.versions = versions;

		return manifest;
	}
}
