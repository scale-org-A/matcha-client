package matchaclient.gradle.cache;

import org.gradle.api.Project;

import java.io.File;
import java.nio.file.Path;

public class MatchaPaths {
	/**
	 * Bumped whenever the remap/decompile pipeline changes in a way that makes previously cached output
	 * wrong. decompileRepoDir is otherwise keyed only on version + mappings, neither of which changes
	 * when the plugin's own logic does -- so a jar produced by older, buggy remap code was silently
	 * reused forever, and republishing the plugin did nothing to dislodge it.
	 *
	 * v2: reference jar copied unconditionally and content-verified; sources decompiled from the
	 *     published jar rather than the remapped one.
	 * v3: RemappingEngine now writes class jar entries under their MAPPED name/path instead of the
	 *     original obfuscated one -- previously every renamed class's bytecode was remapped correctly
	 *     but stored under its old obfuscated entry name, so javac (and any other jar-entry-path-based
	 *     reader) never saw the renamed class at all.
	 * v4: MappingRemapper.mapFieldName now falls back to a descriptor-less field lookup -- MCP's SRG
	 *     FD: lines carry no descriptor, so every MCP FieldMapping.fromDescriptor was null and never
	 *     matched the real descriptor ASM always supplies, silently leaving MCP fields unmapped.
	 * v5: MappingRemapper now walks the class hierarchy (via the new ClassHierarchy, read from the
	 *     jar being remapped) when a field/method isn't declared on the exact access-site owner class --
	 *     SRG only maps a member on the class that DECLARES it, so an inherited member accessed through
	 *     a subclass (e.g. DynamicTexture.getGlTextureId(), declared on AbstractTexture) previously fell
	 *     through unmapped in both the deobf reference jar and reobfuscated output.
	 */
	private static final String PIPELINE_FINGERPRINT = "v5";

	private final Path cacheRoot;

	public MatchaPaths(Project project) {
		this.cacheRoot = project.getGradle().getGradleUserHomeDir().toPath().resolve("caches").resolve("matcha");
	}

	public Path versionsDir(String versionId) {
		return cacheRoot.resolve("versions").resolve(versionId);
	}

	public Path versionJson(String versionId) {
		return versionsDir(versionId).resolve(versionId + ".json");
	}

	public Path clientJar(String versionId) {
		return versionsDir(versionId).resolve(versionId + "-client.jar");
	}

	public Path serverJar(String versionId) {
		return versionsDir(versionId).resolve(versionId + "-server.jar");
	}

	public Path remappedClientJar(String versionId, String mappingsKey) {
		return versionsDir(versionId).resolve(versionId + "-client-" + mappingsKey + "-" + PIPELINE_FINGERPRINT + ".jar");
	}

	public Path remappedServerJar(String versionId, String mappingsKey) {
		return versionsDir(versionId).resolve(versionId + "-server-" + mappingsKey + "-" + PIPELINE_FINGERPRINT + ".jar");
	}

	/**
	 * Shared per-version-per-mappings location for the on-demand decompiled sources jar (see
	 * GenerateMinecraftSourcesTask) -- generated only when a user explicitly runs generateMinecraftSources,
	 * never as a side effect of an ordinary build.
	 */
	public Path decompileRepoSourcesJar(String versionId, String mappingsKey, String artifactName) {
		return cacheRoot.resolve("decompile").resolve(versionId + "-" + mappingsKey + "-" + PIPELINE_FINGERPRINT)
				.resolve(artifactName + "-sources.jar");
	}

	public Path librariesDir() {
		return cacheRoot.resolve("libraries");
	}

	public Path libraryFile(String path) {
		return librariesDir().resolve(path);
	}

	public Path assetsDir() {
		return cacheRoot.resolve("assets");
	}

	public Path assetIndexFile(String assetIndexId) {
		return assetsDir().resolve("indexes").resolve(assetIndexId + ".json");
	}

	public Path nativesDir(String versionId) {
		return versionsDir(versionId).resolve("natives");
	}

	public Path mappingsDir() {
		return cacheRoot.resolve("mappings");
	}

	public Path mappingFile(String mappingsKey, String fileName) {
		return mappingsDir().resolve(mappingsKey).resolve(fileName);
	}

	public File asFile(Path path) {
		return path.toFile();
	}
}
