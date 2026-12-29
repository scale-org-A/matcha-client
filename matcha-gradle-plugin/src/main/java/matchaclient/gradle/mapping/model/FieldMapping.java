package matchaclient.gradle.mapping.model;

public class FieldMapping {
	public final String fromName;
	public final String fromDescriptor;
	public final String toName;
	public final String javadoc;

	public FieldMapping(String fromName, String fromDescriptor, String toName, String javadoc) {
		this.fromName = fromName;
		this.fromDescriptor = fromDescriptor;
		this.toName = toName;
		this.javadoc = javadoc;
	}
}
