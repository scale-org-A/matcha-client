package matchaclient.launcherapi;

import java.util.List;

public class VersionManifest {
	public Latest latest;
	public List<Version> versions;

	public static class Latest {
		public String release;
		public String snapshot;
	}

	public static class Version {
		public String id;
		public String type;
		public String url;
		public String time;
		public String releaseTime;
	}
}
