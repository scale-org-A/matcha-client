package matchaclient.gradle.resolve;

public class ResolvedDependencyDownload {
	public final String group;
	public final String name;
	public final String version;
	public final String classifier;
	public final String url;
	public final long size;
	public final String sha1;

	public ResolvedDependencyDownload(String group, String name, String version, String classifier, String url, long size, String sha1) {
		this.group = group;
		this.name = name;
		this.version = version;
		this.classifier = classifier;
		this.url = url;
		this.size = size;
		this.sha1 = sha1;
	}

	public String mavenCoordinateName() {
		return group + ":" + name + ":" + version + (classifier != null ? ":" + classifier : "");
	}

	/**
	 * The launcher-relative library path. Taken from the resolved URL's filename so it matches what is
	 * actually downloaded -- for snapshots that filename is timestamped, not "-SNAPSHOT".
	 */
	public String libraryPath() {
		return group.replace('.', '/') + "/" + name + "/" + version + "/" + fileName();
	}

	private String fileName() {
		int lastSlash = url.lastIndexOf('/');
		return lastSlash >= 0 ? url.substring(lastSlash + 1) : url;
	}
}
