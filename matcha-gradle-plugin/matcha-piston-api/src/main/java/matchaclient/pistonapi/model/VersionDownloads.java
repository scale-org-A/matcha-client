package matchaclient.pistonapi.model;

import com.google.gson.annotations.SerializedName;

public class VersionDownloads {
	public DownloadArtifact client;
	@SerializedName("client_mappings")
	public DownloadArtifact clientMappings;
	public DownloadArtifact server;
	@SerializedName("server_mappings")
	public DownloadArtifact serverMappings;
	@SerializedName("windows_server")
	public DownloadArtifact windowsServer;
}
