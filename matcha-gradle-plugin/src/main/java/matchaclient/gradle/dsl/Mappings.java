package matchaclient.gradle.dsl;

public abstract class Mappings {
	private Mappings() {
	}

	/**
	 * A stable, filesystem-safe identifier for this exact mapping set, used to key its on-disk cache
	 * location (MatchaPaths.mappingFile) so a change in minecraft { mappings(...) } resolves to a
	 * different cache entry instead of silently reusing another mapping set's downloaded/converted files.
	 */
	public abstract String cacheKey();

	public static Mappings official() {
		return new Official();
	}

	public static Mappings mcp(String mcpVersion) {
		return new Mcp(mcpVersion);
	}

	/**
	 * A single Tiny v1 mapping file, e.g. tinyV1("net.fabricmc:intermediary:1.8.9", "official", "intermediary").
	 */
	public static Mappings tinyV1(String mavenCoordinate, String fromNamespace, String toNamespace) {
		return new TinyV1(mavenCoordinate, fromNamespace, toNamespace);
	}

	/**
	 * A single Tiny v2 mapping file, e.g. tinyV2("net.fabricmc:yarn:1.20.4+build.1:v2", "intermediary", "named").
	 */
	public static Mappings tinyV2(String mavenCoordinate, String fromNamespace, String toNamespace) {
		return new TinyV2(mavenCoordinate, fromNamespace, toNamespace);
	}

	public static Mappings yarn(String yarnVersion) {
		return new Yarn(yarnVersion, false);
	}

	public static Mappings legacyFabricYarn(String yarnVersion) {
		return new Yarn(yarnVersion, true);
	}

	private static String sanitize(String coordinate) {
		return coordinate.replaceAll("[^a-zA-Z0-9.+_-]", "_");
	}

	public static final class Official extends Mappings {
		@Override
		public String cacheKey() {
			return "official";
		}
	}

	public static final class Mcp extends Mappings {
		public final String mcpVersion;

		public Mcp(String mcpVersion) {
			this.mcpVersion = mcpVersion;
		}

		@Override
		public String cacheKey() {
			return "mcp-" + mcpVersion;
		}
	}

	/**
	 * A single Tiny v1 mapping file resolved from a Maven coordinate, mapping fromNamespace -> toNamespace.
	 */
	public static final class TinyV1 extends Mappings {
		public final String mavenCoordinate;
		public final String fromNamespace;
		public final String toNamespace;

		public TinyV1(String mavenCoordinate, String fromNamespace, String toNamespace) {
			this.mavenCoordinate = mavenCoordinate;
			this.fromNamespace = fromNamespace;
			this.toNamespace = toNamespace;
		}

		@Override
		public String cacheKey() {
			return "tinyv1-" + sanitize(mavenCoordinate) + "-" + fromNamespace + "-" + toNamespace;
		}
	}

	/**
	 * A single Tiny v2 mapping file resolved from a Maven coordinate, mapping fromNamespace -> toNamespace.
	 */
	public static final class TinyV2 extends Mappings {
		public final String mavenCoordinate;
		public final String fromNamespace;
		public final String toNamespace;

		public TinyV2(String mavenCoordinate, String fromNamespace, String toNamespace) {
			this.mavenCoordinate = mavenCoordinate;
			this.fromNamespace = fromNamespace;
			this.toNamespace = toNamespace;
		}

		@Override
		public String cacheKey() {
			return "tinyv2-" + sanitize(mavenCoordinate) + "-" + fromNamespace + "-" + toNamespace;
		}
	}

	/**
	 * Yarn mappings: official -> intermediary (Tiny v1, from the intermediary artifact) chained with
	 * intermediary -> named (Tiny v2, from the yarn artifact). Delegates to TinyV1 + TinyV2 under the hood.
	 */
	public static final class Yarn extends Mappings {
		public final String yarnVersion;
		public final boolean legacyFabric;

		public Yarn(String yarnVersion, boolean legacyFabric) {
			this.yarnVersion = yarnVersion;
			this.legacyFabric = legacyFabric;
		}

		@Override
		public String cacheKey() {
			return (legacyFabric ? "legacyfabric-yarn-" : "yarn-") + yarnVersion;
		}

		public TinyV1 intermediaryStep(String minecraftVersion) {
			String group = legacyFabric ? "net.legacyfabric" : "net.fabricmc";
			return new TinyV1(group + ":intermediary:" + minecraftVersion, "official", "intermediary");
		}

		public TinyV2 namedStep() {
			String group = legacyFabric ? "net.legacyfabric" : "net.fabricmc";
			return new TinyV2(group + ":yarn:" + yarnVersion + ":v2", "intermediary", "named");
		}
	}
}
