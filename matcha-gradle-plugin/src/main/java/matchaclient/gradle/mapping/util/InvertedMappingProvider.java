package matchaclient.gradle.mapping.util;

import matchaclient.gradle.mapping.model.ClassMapping;
import matchaclient.gradle.mapping.model.FieldMapping;
import matchaclient.gradle.mapping.model.JarMapping;
import matchaclient.gradle.mapping.model.MethodMapping;

import java.util.HashMap;
import java.util.Map;

/**
 * Wraps an obfuscated -> named JarMapping and swaps its direction, producing a named -> obfuscated
 * JarMapping suitable for reobfuscating a compiled mod/client jar back to Minecraft's real obfuscated
 * names.
 */
public final class InvertedMappingProvider {
	private InvertedMappingProvider() {
	}

	public static JarMapping invert(JarMapping original) {
		Map<String, String> classNames = new HashMap<>();

		for (ClassMapping classMapping : original.classes()) {
			classNames.put(classMapping.fromName, classMapping.toName);
		}

		JarMapping inverted = new JarMapping();

		for (ClassMapping classMapping : original.classes()) {
			String invertedFromName = classMapping.toName;
			String invertedToName = classMapping.fromName;

			ClassMapping invertedClass = new ClassMapping(invertedFromName, invertedToName, classMapping.javadoc);
			inverted.put(invertedClass);

			for (FieldMapping field : classMapping.fields()) {
				String namedDescriptor = mapDescriptor(field.fromDescriptor, classNames);
				invertedClass.putField(new FieldMapping(field.toName, namedDescriptor, field.fromName, field.javadoc));
			}

			for (MethodMapping method : classMapping.methods()) {
				String namedDescriptor = mapDescriptor(method.fromDescriptor, classNames);
				invertedClass.putMethod(new MethodMapping(method.toName, namedDescriptor, method.fromName, method.javadoc));
			}
		}

		return inverted;
	}

	/**
	 * The original member descriptors are in the obfuscated namespace (since that's what the original
	 * obf -> named mapping stores them as). The inverted mapping's input jar is the NAMED jar, so
	 * descriptors must be translated to named class names using the same class name mapping.
	 */
	private static String mapDescriptor(String descriptor, Map<String, String> classNames) {
		if (descriptor == null) {
			return null;
		}

		StringBuilder result = new StringBuilder();
		int i = 0;

		while (i < descriptor.length()) {
			char c = descriptor.charAt(i);

			if (c == 'L') {
				int end = descriptor.indexOf(';', i);
				String internalName = descriptor.substring(i + 1, end);
				String mapped = classNames.getOrDefault(internalName, internalName);
				result.append('L').append(mapped).append(';');
				i = end + 1;
			} else {
				result.append(c);
				i++;
			}
		}

		return result.toString();
	}
}
