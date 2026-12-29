package matchaclient.pistonapi.system;

public enum Architecture {
	X86("x86", "32"),
	X86_64("x86_64", "64"),
	ARM64("arm64", "64"),
	UNKNOWN("unknown", "64");

	private final String pistonName;
	private final String bitness;

	Architecture(String pistonName, String bitness) {
		this.pistonName = pistonName;
		this.bitness = bitness;
	}

	public String pistonName() {
		return pistonName;
	}

	public String bitness() {
		return bitness;
	}

	public static Architecture detect() {
		return fromRawName(System.getProperty("os.arch"));
	}

	public static Architecture fromRawName(String rawName) {
		if (rawName == null) {
			return UNKNOWN;
		}

		String arch = rawName.toLowerCase();

		if (arch.equals("amd64") || arch.equals("x86_64")) {
			return X86_64;
		}

		if (arch.equals("x86") || arch.equals("i386") || arch.equals("i686")) {
			return X86;
		}

		if (arch.contains("aarch64") || arch.contains("arm64")) {
			return ARM64;
		}

		return UNKNOWN;
	}
}
