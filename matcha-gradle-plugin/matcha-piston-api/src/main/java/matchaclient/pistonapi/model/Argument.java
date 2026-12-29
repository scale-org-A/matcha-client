package matchaclient.pistonapi.model;

import java.util.Collections;
import java.util.List;

public class Argument {
	public final List<Rule> rules;
	public final List<String> values;

	public Argument(List<Rule> rules, List<String> values) {
		this.rules = rules;
		this.values = values;
	}

	public static Argument unconditional(String value) {
		return new Argument(Collections.emptyList(), Collections.singletonList(value));
	}

	public boolean isConditional() {
		return rules != null && !rules.isEmpty();
	}
}
