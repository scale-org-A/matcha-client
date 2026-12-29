package matchaclient.gradle.mapping.model;

/**
 * A method parameter rename, keyed by its LVT (local variable table) index rather than its source name
 * -- ASM's MethodVisitor.visitParameter (and the parameter slot ASM assigns in visitLocalVariable) only
 * ever exposes a parameter by index, never by a pre-remap name the caller could look up by. fromName is
 * retained purely for mapping-file readability/debugging, not as a lookup key.
 */
public class ParameterMapping {
	public final int index;
	public final String fromName;
	public final String toName;

	public ParameterMapping(int index, String fromName, String toName) {
		this.index = index;
		this.fromName = fromName;
		this.toName = toName;
	}
}
