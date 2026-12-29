package matchaclient.pistonapi.model;

import java.util.Map;

public class Rule {
	public RuleAction action;
	public OsRule os;
	public Map<String, Boolean> features;
}
