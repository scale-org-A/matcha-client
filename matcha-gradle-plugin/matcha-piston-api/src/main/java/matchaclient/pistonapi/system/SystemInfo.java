package matchaclient.pistonapi.system;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class SystemInfo {
	private final OperatingSystem operatingSystem;
	private final String osVersion;
	private final Architecture architecture;
	private final Map<String, Boolean> features;

	public SystemInfo(OperatingSystem operatingSystem, String osVersion, Architecture architecture, Map<String, Boolean> features) {
		this.operatingSystem = operatingSystem;
		this.osVersion = osVersion;
		this.architecture = architecture;
		this.features = features == null ? Collections.emptyMap() : Collections.unmodifiableMap(new HashMap<>(features));
	}

	public static SystemInfo current() {
		return current(Collections.emptyMap());
	}

	public static SystemInfo current(Map<String, Boolean> features) {
		return new SystemInfo(
				OperatingSystem.detect(),
				System.getProperty("os.version"),
				Architecture.detect(),
				features
		);
	}

	public OperatingSystem operatingSystem() {
		return operatingSystem;
	}

	public String osVersion() {
		return osVersion;
	}

	public Architecture architecture() {
		return architecture;
	}

	public boolean hasFeature(String name) {
		return Boolean.TRUE.equals(features.get(name));
	}

	public Map<String, Boolean> features() {
		return features;
	}

	public SystemInfo withFeatures(Map<String, Boolean> newFeatures) {
		return new SystemInfo(operatingSystem, osVersion, architecture, newFeatures);
	}
}
