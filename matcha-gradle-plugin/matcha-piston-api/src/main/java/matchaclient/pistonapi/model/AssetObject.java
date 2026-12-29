package matchaclient.pistonapi.model;

public class AssetObject {
	public String hash;
	public long size;

	public String hashPrefix() {
		return hash.substring(0, 2);
	}

	public String remotePath() {
		return hashPrefix() + "/" + hash;
	}
}
