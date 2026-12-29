package matchaclient.pistonapi.model;

import java.util.Map;

public class AssetIndexFile {
	public Map<String, AssetObject> objects;
	public boolean virtual;
	@com.google.gson.annotations.SerializedName("map_to_resources")
	public boolean mapToResources;
}
