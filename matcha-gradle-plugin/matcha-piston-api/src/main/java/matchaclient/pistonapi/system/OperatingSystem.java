package matchaclient.pistonapi.system;

public enum OperatingSystem {
	WINDOWS("windows"),
	OSX("osx"),
	LINUX("linux"),
	UNKNOWN("unknown");

	private final String pistonName;

	OperatingSystem(String pistonName) {
		this.pistonName = pistonName;
	}

	public String pistonName() {
		return pistonName;
	}

	public static OperatingSystem detect() {
		return fromRawName(System.getProperty("os.name"));
	}

	public static OperatingSystem fromRawName(String rawName) {
		if (rawName == null) {
			return UNKNOWN;
		}

		String name = rawName.toLowerCase();

		if (name.contains("win")) {
			return WINDOWS;
		}

		if (name.contains("mac") || name.contains("darwin")) {
			return OSX;
		}

		if (name.contains("nux") || name.contains("nix")) {
			return LINUX;
		}

		return UNKNOWN;
	}
}
