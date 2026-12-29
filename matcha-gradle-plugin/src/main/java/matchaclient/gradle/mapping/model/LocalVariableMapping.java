package matchaclient.gradle.mapping.model;

/**
 * A local variable rename, keyed by its LVT (local variable table) slot index -- ASM's
 * MethodVisitor.visitLocalVariable only ever exposes a local by index (plus a start/end Label range),
 * never by a pre-remap name the caller could look up by, and the same slot index is commonly reused by
 * multiple non-overlapping locals within one method (e.g. two sequential for-loop counters), so
 * lvtIndex alone isn't always unique -- startOffset (this variable's start-of-scope bytecode offset,
 * where available from the source mapping format) disambiguates those reused-slot cases. fromName is
 * retained purely for mapping-file readability/debugging, not as a lookup key.
 */
public class LocalVariableMapping {
	public final int lvtIndex;
	public final int startOffset;
	public final String fromName;
	public final String toName;

	public LocalVariableMapping(int lvtIndex, int startOffset, String fromName, String toName) {
		this.lvtIndex = lvtIndex;
		this.startOffset = startOffset;
		this.fromName = fromName;
		this.toName = toName;
	}
}
