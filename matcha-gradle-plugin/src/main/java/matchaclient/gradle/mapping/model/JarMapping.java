package matchaclient.gradle.mapping.model;

import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

public class JarMapping {
	private final Map<String, ClassMapping> classes = new HashMap<>();

	public void put(ClassMapping classMapping) {
		this.classes.put(classMapping.fromName, classMapping);
	}

	public ClassMapping getClass(String fromName) {
		return this.classes.get(fromName);
	}

	public Collection<ClassMapping> classes() {
		return this.classes.values();
	}

	/**
	 * Looks up a class by its DESTINATION (toName) identifier -- the mapped name that actually appears
	 * in remapped/decompiled output -- for JavadocSplicer, which only has decompiled source text (already
	 * in the mapped namespace) to match javadoc against, never the original fromName. A linear scan is
	 * fine here: this is only ever called while decompiling/splicing sources, never on a remap hot path.
	 */
	@Nullable
	public ClassMapping getClassByToName(String toName) {
		for (ClassMapping classMapping : classes.values()) {
			if (classMapping.toName.equals(toName)) {
				return classMapping;
			}
		}

		return null;
	}
}
