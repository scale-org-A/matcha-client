package matchaclient.gradle.resolve;

import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.ResolvedArtifact;
import org.gradle.api.artifacts.repositories.ArtifactRepository;
import org.gradle.api.artifacts.repositories.MavenArtifactRepository;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;

/**
 * Inspects a project's resolved dependencies (from a given configuration, e.g. "runtimeClasspath") and
 * figures out where each artifact would be downloaded from, by checking the project's configured Maven
 * repositories in order for one that actually serves that artifact. Used to describe third-party
 * dependencies (added via normal Gradle dependency notation) in a generated Minecraft version manifest.
 */
public class ProjectDependencyResolver {
	private static final String USER_AGENT = "matcha-gradle-plugin";

	private final Project project;

	public ProjectDependencyResolver(Project project) {
		this.project = project;
	}

	/**
	 * @param excludeModules "group:name" pairs to skip, matched without regard to version.
	 */
	public List<ResolvedDependencyDownload> resolve(String configurationName, java.util.Set<String> excludeModules) {
		List<ResolvedDependencyDownload> result = new ArrayList<>();

		Configuration configuration = project.getConfigurations().findByName(configurationName);

		if (configuration == null || !configuration.isCanBeResolved()) {
			return result;
		}

		List<MavenArtifactRepository> mavenRepos = new ArrayList<>();
		for (ArtifactRepository repository : project.getRepositories()) {
			if (repository instanceof MavenArtifactRepository) {
				mavenRepos.add((MavenArtifactRepository) repository);
			}
		}

		for (ResolvedArtifact artifact : configuration.getResolvedConfiguration().getResolvedArtifacts()) {
			String group = artifact.getModuleVersion().getId().getGroup();
			String name = artifact.getModuleVersion().getId().getName();
			String version = artifact.getModuleVersion().getId().getVersion();
			String classifier = artifact.getClassifier();

			if (excludeModules.contains(group + ":" + name)) {
				continue;
			}

			String url = findDownloadUrl(mavenRepos, group, name, version, classifier, artifact.getExtension());

			if (url == null) {
				project.getLogger().warn("Matcha: no configured repository serves " + group + ":" + name + ":" + version
						+ (classifier != null ? ":" + classifier : "") + "; omitting it from the version manifest.");
				continue;
			}

			long size;
			String sha1;

			try {
				size = Files.size(artifact.getFile().toPath());
				sha1 = sha1Of(artifact.getFile().toPath());
			} catch (IOException e) {
				size = 0;
				sha1 = null;
			}

			result.add(new ResolvedDependencyDownload(group, name, version, classifier, url, size, sha1));
		}

		return result;
	}

	private String findDownloadUrl(List<MavenArtifactRepository> repos, String group, String name, String version, String classifier, String extension) {
		String groupPath = group.replace('.', '/');
		String directory = groupPath + "/" + name + "/" + version;

		for (MavenArtifactRepository repo : repos) {
			String base = repo.getUrl().toString().replaceAll("/$", "");

			// Snapshots are published under a timestamped filename, so the plain "-SNAPSHOT" path 404s;
			// maven-metadata.xml in the version directory maps it to the real filename.
			String fileVersion = version.endsWith("-SNAPSHOT")
					? resolveSnapshotVersion(base + "/" + directory + "/maven-metadata.xml", classifier, extension, version)
					: version;

			String candidate = base + "/" + directory + "/" + name + "-" + fileVersion
					+ (classifier != null ? "-" + classifier : "") + "." + extension;

			if (existsRemotely(candidate)) {
				return candidate;
			}
		}

		return null;
	}

	/**
	 * Reads the snapshotVersion entry matching the given classifier/extension out of a snapshot's
	 * maven-metadata.xml, returning e.g. "0.7.11-20180703.121122-1". Falls back to the plain version when
	 * the metadata is missing or unparseable.
	 */
	private static String resolveSnapshotVersion(String metadataUrl, String classifier, String extension, String fallback) {
		String metadata = fetch(metadataUrl);

		if (metadata == null) {
			return fallback;
		}

		java.util.regex.Matcher matcher = java.util.regex.Pattern
				.compile("<snapshotVersion>(.*?)</snapshotVersion>", java.util.regex.Pattern.DOTALL)
				.matcher(metadata);

		while (matcher.find()) {
			String entry = matcher.group(1);
			String entryClassifier = tagValue(entry, "classifier");
			String entryExtension = tagValue(entry, "extension");

			boolean classifierMatches = classifier == null ? entryClassifier == null : classifier.equals(entryClassifier);
			boolean extensionMatches = extension == null || extension.equals(entryExtension);

			if (classifierMatches && extensionMatches) {
				String value = tagValue(entry, "value");

				if (value != null) {
					return value;
				}
			}
		}

		return fallback;
	}

	private static String tagValue(String xml, String tag) {
		java.util.regex.Matcher matcher = java.util.regex.Pattern
				.compile("<" + tag + ">(.*?)</" + tag + ">", java.util.regex.Pattern.DOTALL)
				.matcher(xml);
		return matcher.find() ? matcher.group(1).trim() : null;
	}

	private static String fetch(String url) {
		try {
			if (url.startsWith("file:")) {
				java.nio.file.Path path = java.nio.file.Paths.get(URI.create(url));
				return Files.exists(path) ? new String(Files.readAllBytes(path), java.nio.charset.StandardCharsets.UTF_8) : null;
			}

			HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
			connection.setRequestProperty("User-Agent", USER_AGENT);
			connection.setConnectTimeout(5000);
			connection.setReadTimeout(5000);

			if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
				connection.disconnect();
				return null;
			}

			try (java.io.InputStream stream = connection.getInputStream()) {
				java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
				byte[] chunk = new byte[8192];
				int read;
				while ((read = stream.read(chunk)) != -1) {
					buffer.write(chunk, 0, read);
				}
				return new String(buffer.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
			} finally {
				connection.disconnect();
			}
		} catch (IOException e) {
			return null;
		}
	}

	private static boolean existsRemotely(String url) {
		try {
			if (url.startsWith("file:")) {
				return Files.exists(java.nio.file.Paths.get(URI.create(url)));
			}

			HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
			connection.setRequestMethod("HEAD");
			// Some repositories (repo.spongepowered.org among them) 403 requests with the default Java
			// User-Agent, which would make a perfectly valid artifact look missing.
			connection.setRequestProperty("User-Agent", USER_AGENT);
			connection.setConnectTimeout(5000);
			connection.setReadTimeout(5000);
			int status = connection.getResponseCode();
			connection.disconnect();

			// Treat anything that isn't an outright "not found" as present: some repositories answer HEAD
			// with 403/405 even for artifacts they will happily serve on GET.
			return status != HttpURLConnection.HTTP_NOT_FOUND && status != HttpURLConnection.HTTP_GONE;
		} catch (IOException e) {
			return false;
		}
	}

	private static String sha1Of(java.nio.file.Path file) throws IOException {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-1");
			byte[] hash = digest.digest(Files.readAllBytes(file));
			StringBuilder builder = new StringBuilder(hash.length * 2);
			for (byte b : hash) {
				builder.append(String.format("%02x", b));
			}
			return builder.toString();
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-1 not available", e);
		}
	}
}
