package matchaclient.gradle.mapping.model;

import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Type;

import java.util.HashMap;
import java.util.Map;

public class ClassMapping {
	public final String fromName;
	public final String toName;
	public final String javadoc;
	private final Map<String, FieldMapping> fields = new HashMap<>();
	private final Map<String, MethodMapping> methods = new HashMap<>();

	public ClassMapping(String fromName, String toName, String javadoc) {
		this.fromName = fromName;
		this.toName = toName;
		this.javadoc = javadoc;
	}

	public void putField(FieldMapping fieldMapping) {
		this.fields.put(key(fieldMapping.fromName, fieldMapping.fromDescriptor), fieldMapping);
	}

	public void putMethod(MethodMapping methodMapping) {
		this.methods.put(key(methodMapping.fromName, methodMapping.fromDescriptor), methodMapping);
	}

	/**
	 * A null descriptor matches a field by bare name alone -- unambiguous since a mapping set's field
	 * names are unique per class regardless of descriptor (unlike the underlying obfuscated names,
	 * which are frequently overloaded). Used when the caller only has a bare, descriptor-less reference
	 * to resolve (e.g. a Mixin @At "target" string with no ":desc" suffix).
	 */
	@Nullable
	public FieldMapping getField(String fromName, @Nullable String fromDescriptor) {
		if (fromDescriptor == null) {
			for (FieldMapping fieldMapping : this.fields.values()) {
				if (fieldMapping.fromName.equals(fromName)) {
					return fieldMapping;
				}
			}

			return null;
		}

		return this.fields.get(key(fromName, fromDescriptor));
	}

	/**
	 * A null descriptor matches a method by bare name alone -- unambiguous since a mapping set's method
	 * names are unique per class regardless of descriptor (unlike the underlying obfuscated names,
	 * which are frequently overloaded, e.g. many unrelated methods literally named "a"). Used when the
	 * caller only has a bare, descriptor-less reference to resolve (e.g. a Mixin @Inject "method" string
	 * with no descriptor suffix).
	 */
	@Nullable
	public MethodMapping getMethod(String fromName, @Nullable String fromDescriptor) {
		if (fromDescriptor == null) {
			for (MethodMapping methodMapping : this.methods.values()) {
				if (methodMapping.fromName.equals(fromName)) {
					return methodMapping;
				}
			}

			return null;
		}

		return this.methods.get(key(fromName, fromDescriptor));
	}

	public java.util.Collection<MethodMapping> methods() {
		return this.methods.values();
	}

	public java.util.Collection<FieldMapping> fields() {
		return this.fields.values();
	}

	/**
	 * Looks up a field by its DESTINATION (toName) name -- for JavadocSplicer, matching decompiled
	 * source text (already in the mapped namespace) back to its javadoc. Unambiguous by name alone: a
	 * mapping set's destination field names are unique per class regardless of descriptor.
	 */
	@Nullable
	public FieldMapping getFieldByToName(String toName) {
		for (FieldMapping fieldMapping : this.fields.values()) {
			if (fieldMapping.toName.equals(toName)) {
				return fieldMapping;
			}
		}

		return null;
	}

	/**
	 * Looks up a method by its DESTINATION (toName) name and PARAMETER COUNT -- for JavadocSplicer,
	 * which only has a decompiled TEXT declaration to match against (reconstructing a real JVM
	 * descriptor from decompiled source text isn't practical, so overloads are disambiguated by
	 * parameter count instead). Returns null (rather than guessing) when more than one overload shares
	 * both name and parameter count, since attaching the wrong overload's doc would be worse than
	 * attaching none.
	 */
	@Nullable
	public MethodMapping getMethodByToName(String toName, int paramCount) {
		MethodMapping match = null;

		for (MethodMapping methodMapping : this.methods.values()) {
			if (!methodMapping.toName.equals(toName)) {
				continue;
			}

			if (Type.getArgumentTypes(methodMapping.fromDescriptor).length != paramCount) {
				continue;
			}

			if (match != null) {
				return null;
			}

			match = methodMapping;
		}

		return match;
	}

	private static String key(String name, String descriptor) {
		return name + descriptor;
	}
}
