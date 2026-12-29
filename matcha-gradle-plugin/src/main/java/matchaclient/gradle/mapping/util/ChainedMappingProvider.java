package matchaclient.gradle.mapping.util;

import matchaclient.gradle.mapping.model.ClassMapping;
import matchaclient.gradle.mapping.model.FieldMapping;
import matchaclient.gradle.mapping.model.JarMapping;
import matchaclient.gradle.mapping.model.MethodMapping;

/**
 * Composes two JarMappings (A -> B, then B -> C) into a single A -> C JarMapping, used for
 * Fabric/LegacyFabric Yarn: official -> intermediary -> named.
 */
public final class ChainedMappingProvider {
	private ChainedMappingProvider() {
	}

	public static JarMapping chain(JarMapping aToB, JarMapping bToC) {
		JarMapping chained = new JarMapping();

		for (ClassMapping classA : aToB.classes()) {
			String classB = classA.toName;
			ClassMapping classBEntry = bToC.getClass(classB);
			String classC = classBEntry != null ? classBEntry.toName : classB;

			// Javadoc is taken from the B step (never A): for Yarn specifically, A->B is always the
			// doc-less official->intermediary Tiny v1 step, and B->C (intermediary->named Tiny v2) is
			// where the actual human-written comments live -- carrying classA.javadoc through here would
			// silently always be null.
			String classDoc = classBEntry != null ? classBEntry.javadoc : null;

			ClassMapping chainedClass = new ClassMapping(classA.fromName, classC, classDoc);
			chained.put(chainedClass);

			for (FieldMapping fieldA : classA.fields()) {
				String fieldB = fieldA.toName;
				FieldMapping fieldBEntry = classBEntry != null ? classBEntry.getField(fieldB, null) : null;
				String fieldC = fieldBEntry != null ? fieldBEntry.toName : fieldB;
				String fieldDoc = fieldBEntry != null ? fieldBEntry.javadoc : null;

				chainedClass.putField(new FieldMapping(fieldA.fromName, fieldA.fromDescriptor, fieldC, fieldDoc));
			}

			// Method B's descriptor is in namespace B (the same shape as A's descriptor, just with A's
			// class references remapped through the A->B step) -- but since chaining here only needs
			// methodB's NAME to look up methodC, a null descriptor (bare name-only lookup) is used
			// instead of reconstructing B's exact descriptor, matching the same unambiguous-by-name
			// convention ClassMapping.getMethod(name, null) already relies on elsewhere.
			for (MethodMapping methodA : classA.methods()) {
				String methodB = methodA.toName;
				MethodMapping methodBEntry = classBEntry != null ? classBEntry.getMethod(methodB, null) : null;
				String methodC = methodBEntry != null ? methodBEntry.toName : methodB;
				String methodDoc = methodBEntry != null ? methodBEntry.javadoc : null;

				chainedClass.putMethod(new MethodMapping(methodA.fromName, methodA.fromDescriptor, methodC, methodDoc));
			}
		}

		return chained;
	}
}
