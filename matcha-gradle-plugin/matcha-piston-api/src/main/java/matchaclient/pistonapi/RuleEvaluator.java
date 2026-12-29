package matchaclient.pistonapi;

import matchaclient.pistonapi.model.OsRule;
import matchaclient.pistonapi.model.Rule;
import matchaclient.pistonapi.model.RuleAction;
import matchaclient.pistonapi.system.SystemInfo;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public class RuleEvaluator {
	private final SystemInfo systemInfo;

	public RuleEvaluator(SystemInfo systemInfo) {
		this.systemInfo = systemInfo;
	}

	public static RuleEvaluator forCurrentSystem() {
		return new RuleEvaluator(SystemInfo.current());
	}

	public boolean allows(List<Rule> rules) {
		if (rules == null || rules.isEmpty()) {
			return true;
		}

		boolean allowed = false;

		for (Rule rule : rules) {
			if (matches(rule)) {
				allowed = rule.action == RuleAction.ALLOW;
			}
		}

		return allowed;
	}

	private boolean matches(Rule rule) {
		if (rule.os != null && !matchesOs(rule.os)) {
			return false;
		}

		if (rule.features != null) {
			for (Map.Entry<String, Boolean> feature : rule.features.entrySet()) {
				if (feature.getValue() != systemInfo.hasFeature(feature.getKey())) {
					return false;
				}
			}
		}

		return true;
	}

	private boolean matchesOs(OsRule os) {
		if (os.name != null && !os.name.equals(systemInfo.operatingSystem().pistonName())) {
			return false;
		}

		if (os.arch != null && !os.arch.equals(systemInfo.architecture().pistonName())) {
			return false;
		}

		if (os.version != null) {
			String osVersion = systemInfo.osVersion();

			if (osVersion == null || !Pattern.compile(os.version).matcher(osVersion).find()) {
				return false;
			}
		}

		return true;
	}
}
