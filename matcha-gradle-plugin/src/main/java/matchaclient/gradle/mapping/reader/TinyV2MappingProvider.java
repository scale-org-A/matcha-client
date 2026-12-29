package matchaclient.gradle.mapping.reader;

import matchaclient.gradle.mapping.model.ClassMapping;
import matchaclient.gradle.mapping.model.FieldMapping;
import matchaclient.gradle.mapping.model.JarMapping;
import matchaclient.gradle.mapping.model.MethodMapping;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Reads a Tiny v2 mapping file. Tiny v2's "c" comment lines (real Javadoc-style documentation Yarn
 * carries inline in the mapping file itself) are carried straight onto each
 * ClassMapping/MethodMapping/FieldMapping's own javadoc field, for use by SourceJarGenerator when
 * splicing Javadoc into decompiled source. A comment line sits exactly one tab deeper than whatever
 * class/field/method entry line it documents (e.g. a method's "m" line at depth 1 is followed by its
 * "c" comment at depth 2), and uses a literal "\n" escape for embedded newlines rather than actual
 * newline characters.
 */
public class TinyV2MappingProvider {
	private static class ClassEntry {
		String fromName;
		String toName;
		String doc;
		final List<FieldEntry> fields = new ArrayList<>();
		final List<MethodEntry> methods = new ArrayList<>();
	}

	private static class FieldEntry {
		String descriptor;
		String fromName;
		String toName;
		String doc;
	}

	private static class MethodEntry {
		String descriptor;
		String fromName;
		String toName;
		String doc;
	}

	public JarMapping create(Path mappingFile, String fromNamespace, String toNamespace) throws IOException {
		List<String> lines = Files.readAllLines(mappingFile);

		String[] header = lines.get(0).split("\t");
		List<String> namespaces = Arrays.asList(header).subList(3, header.length);

		int fromIndex = namespaces.indexOf(fromNamespace);
		int toIndex = namespaces.indexOf(toNamespace);

		if (fromIndex < 0 || toIndex < 0) {
			throw new IllegalArgumentException("Tiny v2 mapping file does not contain namespaces " + fromNamespace + "/" + toNamespace + " (found " + namespaces + ")");
		}

		List<ClassEntry> classes = new ArrayList<>();
		ClassEntry currentClass = null;
		MethodEntry currentMethod = null;
		FieldEntry currentField = null;

		for (int i = 1; i < lines.size(); i++) {
			String rawLine = lines.get(i);
			int indent = countLeadingTabs(rawLine);
			String[] fields = rawLine.split("\t");

			if (indent == 0 && fields[0].equals("c")) {
				currentClass = new ClassEntry();
				currentClass.fromName = fields[1 + fromIndex];
				currentClass.toName = fields[1 + toIndex];
				classes.add(currentClass);
				currentMethod = null;
				currentField = null;
			} else if (indent == 1 && fields[1].equals("f")) {
				currentField = new FieldEntry();
				currentField.descriptor = fields[2];
				currentField.fromName = fields[3 + fromIndex];
				currentField.toName = fields[3 + toIndex];
				currentClass.fields.add(currentField);
				currentMethod = null;
			} else if (indent == 1 && fields[1].equals("m")) {
				currentMethod = new MethodEntry();
				currentMethod.descriptor = fields[2];
				currentMethod.fromName = fields[3 + fromIndex];
				currentMethod.toName = fields[3 + toIndex];
				currentClass.methods.add(currentMethod);
				currentField = null;
			} else if (fields[indent].equals("c")) {
				String comment = unescapeComment(rawLine.substring(rawLine.indexOf("c\t") + 2));

				if (indent == 1 && currentMethod == null && currentField == null && currentClass != null) {
					currentClass.doc = comment;
				} else if (indent == 2 && currentMethod != null) {
					currentMethod.doc = comment;
				} else if (indent == 2 && currentField != null) {
					currentField.doc = comment;
				}
			}
		}

		JarMapping jarMapping = new JarMapping();

		for (ClassEntry classEntry : classes) {
			jarMapping.put(new ClassMapping(classEntry.fromName, classEntry.toName, classEntry.doc));
		}

		for (ClassEntry classEntry : classes) {
			ClassMapping classMapping = jarMapping.getClass(classEntry.fromName);

			for (FieldEntry field : classEntry.fields) {
				classMapping.putField(new FieldMapping(field.fromName, field.descriptor, field.toName, field.doc));
			}

			for (MethodEntry method : classEntry.methods) {
				classMapping.putMethod(new MethodMapping(method.fromName, method.descriptor, method.toName, method.doc));
			}
		}

		return jarMapping;
	}

	private static String unescapeComment(String raw) {
		return raw.replace("\\n", "\n").replace("\\t", "\t").replace("\\\\", "\\");
	}

	private static int countLeadingTabs(String line) {
		int count = 0;

		while (count < line.length() && line.charAt(count) == '\t') {
			count++;
		}

		return count;
	}
}
