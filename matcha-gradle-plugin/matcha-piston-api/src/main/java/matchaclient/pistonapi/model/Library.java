package matchaclient.pistonapi.model;

import matchaclient.pistonapi.system.SystemInfo;

import java.util.List;
import java.util.Map;

public class Library {
	public String name;
	public LibraryDownloads downloads;
	public List<Rule> rules;
	public Map<String, String> natives;
	public LibraryExtract extract;
	public String url;

	public boolean hasNatives() {
		return natives != null && !natives.isEmpty();
	}

	public String nativesClassifierFor(SystemInfo systemInfo) {
		if (!hasNatives()) {
			return null;
		}

		String classifier = natives.get(systemInfo.operatingSystem().pistonName());

		if (classifier == null) {
			return null;
		}

		return classifier.replace("${arch}", systemInfo.architecture().bitness());
	}
}
