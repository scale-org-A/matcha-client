package matchaclient.pistonapi.model;

import com.google.gson.annotations.SerializedName;

import java.util.List;

public class VersionInfo {
	public String id;
	/**
	 * When set, this version only overrides fields of the version with this id; the launcher merges the
	 * parent's fields in for everything left null/absent here.
	 */
	public String inheritsFrom;
	public String type;
	public String time;
	public String releaseTime;
	public String mainClass;
	public int minimumLauncherVersion;
	/**
	 * Boxed so an inheriting version can leave it absent rather than serializing 0 and overriding the
	 * parent's value.
	 */
	public Integer complianceLevel;

	public AssetIndexReference assetIndex;
	public String assets;

	public JavaVersionInfo javaVersion;
	public VersionDownloads downloads;
	public List<Library> libraries;
	public LoggingInfo logging;

	public Arguments arguments;
	@SerializedName("minecraftArguments")
	public String legacyMinecraftArguments;

	public boolean usesLegacyArguments() {
		return arguments == null && legacyMinecraftArguments != null;
	}
}
