package matchaclient.gradle.resolve;

import matchaclient.gradle.cache.MatchaPaths;
import matchaclient.gradle.dsl.Mappings;
import matchaclient.gradle.mapping.model.JarMapping;
import matchaclient.gradle.mapping.reader.McpMappingProvider;
import matchaclient.gradle.mapping.reader.ProguardMappingProvider;
import matchaclient.gradle.mapping.reader.TinyV1MappingProvider;
import matchaclient.gradle.mapping.reader.TinyV2MappingProvider;
import matchaclient.gradle.mapping.util.ChainedMappingProvider;
import matchaclient.pistonapi.PistonDownloader;
import matchaclient.pistonapi.model.DownloadArtifact;
import matchaclient.pistonapi.model.VersionInfo;
import org.gradle.api.Project;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Resolves a project's configured Mappings spec into an obfuscated -> named JarMapping for a given
 * Minecraft version, downloading/converting whatever the spec needs (official Proguard mappings, MCP's
 * srg+CSV bundle, a raw Tiny v1/v2 file, or a Yarn official->intermediary->named chain) along the way.
 * Human-written documentation (MCP CSV descriptions, Yarn tiny v2 comments) travels embedded directly on
 * the returned JarMapping's class/method/field entries -- see their javadoc fields -- rather than as a
 * separate result type, since every reader already builds the mapping model with docs attached.
 */
public class MappingsResolver {
	private final MatchaPaths paths;
	private final PistonDownloader downloader;
	private final MavenCoordinateResolver mavenResolver;

	public MappingsResolver(MatchaPaths paths, PistonDownloader downloader, Project project) {
		this.paths = paths;
		this.downloader = downloader;
		this.mavenResolver = new MavenCoordinateResolver(project);
	}

	/**
	 * Resolves an obfuscated -> named JarMapping for the given jar (client/server) of this version, or
	 * an empty Optional if this version's jar needs no remapping (already deobfuscated, or the spec is
	 * "official" mappings and no client/server mappings are published for this version).
	 */
	public Optional<JarMapping> resolve(VersionInfo versionInfo, Mappings spec, boolean isClient) throws IOException {
		DownloadArtifact officialMappingArtifact = isClient
				? versionInfo.downloads.clientMappings
				: versionInfo.downloads.serverMappings;

		if (spec instanceof Mappings.Official) {
			if (officialMappingArtifact == null) {
				return Optional.empty();
			}

			return Optional.of(resolveOfficial(versionInfo, officialMappingArtifact));
		}

		if (spec instanceof Mappings.Mcp) {
			return Optional.of(resolveMcp(versionInfo, (Mappings.Mcp) spec));
		}

		if (spec instanceof Mappings.TinyV1) {
			return Optional.of(resolveTinyV1((Mappings.TinyV1) spec));
		}

		if (spec instanceof Mappings.TinyV2) {
			return Optional.of(resolveTinyV2((Mappings.TinyV2) spec));
		}

		if (spec instanceof Mappings.Yarn) {
			return Optional.of(resolveYarn(versionInfo, (Mappings.Yarn) spec));
		}

		throw new IllegalArgumentException("Unknown mappings spec: " + spec);
	}

	private JarMapping resolveOfficial(VersionInfo versionInfo, DownloadArtifact mappingArtifact) throws IOException {
		String key = new Mappings.Official().cacheKey();
		Path destination = paths.mappingFile(key, versionInfo.id + "-" + mappingArtifact.sha1 + ".txt");
		downloader.downloadArtifact(mappingArtifact, destination);

		return new ProguardMappingProvider().create(destination);
	}

	private JarMapping resolveMcp(VersionInfo versionInfo, Mappings.Mcp mcp) throws IOException {
		String key = mcp.cacheKey();
		Path mappingsDir = paths.mappingFile(key, "").getParent();

		String forgeMavenBase = "https://maven.minecraftforge.net/de/oceanlabs/mcp";

		Path srgZip = mappingsDir.resolve("mcp-srg-" + versionInfo.id + ".zip");
		downloader.download(forgeMavenBase + "/mcp/" + versionInfo.id + "/mcp-" + versionInfo.id + "-srg.zip", srgZip, null);

		Path stableZip = mappingsDir.resolve("mcp_stable-" + mcp.mcpVersion + ".zip");
		downloader.download(forgeMavenBase + "/mcp_stable/" + mcp.mcpVersion + "/mcp_stable-" + mcp.mcpVersion + ".zip", stableZip, null);

		Path srgFile = mappingsDir.resolve("joined-" + versionInfo.id + ".srg");
		extractZipEntry(srgZip, "joined.srg", srgFile);

		Path methodsCsv = mappingsDir.resolve("methods-" + mcp.mcpVersion + ".csv");
		extractZipEntry(stableZip, "methods.csv", methodsCsv);

		Path fieldsCsv = mappingsDir.resolve("fields-" + mcp.mcpVersion + ".csv");
		extractZipEntry(stableZip, "fields.csv", fieldsCsv);

		Path paramsCsv = mappingsDir.resolve("params-" + mcp.mcpVersion + ".csv");
		extractZipEntry(stableZip, "params.csv", paramsCsv);

		return new McpMappingProvider().create(srgFile, methodsCsv, fieldsCsv, paramsCsv);
	}

	private JarMapping resolveTinyV1(Mappings.TinyV1 tiny) throws IOException {
		Path tinyFile = resolveTinyMappingFile(tiny.mavenCoordinate, tiny.cacheKey());
		return new TinyV1MappingProvider().create(tinyFile, tiny.fromNamespace, tiny.toNamespace);
	}

	private JarMapping resolveTinyV2(Mappings.TinyV2 tiny) throws IOException {
		Path tinyFile = resolveTinyMappingFile(tiny.mavenCoordinate, tiny.cacheKey());
		return new TinyV2MappingProvider().create(tinyFile, tiny.fromNamespace, tiny.toNamespace);
	}

	/**
	 * Resolves a Maven coordinate to either a raw .tiny file or a jar containing mappings/mappings.tiny
	 * (as published by intermediary/yarn artifacts), returning the path to the raw Tiny text file.
	 */
	private Path resolveTinyMappingFile(String mavenCoordinate, String cacheKey) throws IOException {
		File resolvedFile = mavenResolver.resolve(mavenCoordinate);

		if (resolvedFile.getName().endsWith(".tiny")) {
			return resolvedFile.toPath();
		}

		Path destination = paths.mappingFile(cacheKey, "mappings.tiny");
		extractZipEntry(resolvedFile.toPath(), "mappings/mappings.tiny", destination);
		return destination;
	}

	private JarMapping resolveYarn(VersionInfo versionInfo, Mappings.Yarn yarn) throws IOException {
		Mappings.TinyV1 intermediaryStep = yarn.intermediaryStep(versionInfo.id);
		Mappings.TinyV2 namedStep = yarn.namedStep();

		JarMapping officialToIntermediary = resolveTinyV1(intermediaryStep);
		JarMapping intermediaryToNamed = resolveTinyV2(namedStep);

		return ChainedMappingProvider.chain(officialToIntermediary, intermediaryToNamed);
	}

	private static void extractZipEntry(Path zipFile, String entryName, Path destination) throws IOException {
		if (Files.exists(destination)) {
			return;
		}

		Files.createDirectories(destination.getParent());

		try (ZipInputStream zipInput = new ZipInputStream(Files.newInputStream(zipFile))) {
			ZipEntry entry;

			while ((entry = zipInput.getNextEntry()) != null) {
				if (entry.getName().equals(entryName)) {
					Files.copy(zipInput, destination, StandardCopyOption.REPLACE_EXISTING);
					return;
				}
			}
		}

		throw new IOException("Entry " + entryName + " not found in " + zipFile);
	}
}
