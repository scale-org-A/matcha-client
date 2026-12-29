package matchaclient.gradle.decompiler;

import matchaclient.gradle.mapping.model.ClassMapping;
import matchaclient.gradle.mapping.model.FieldMapping;
import matchaclient.gradle.mapping.model.JarMapping;
import matchaclient.gradle.mapping.model.MethodMapping;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Textually inserts /** ... *\/ Javadoc blocks into CFR-decompiled source, sourced from the javadoc
 * carried on each JarMapping class/method/field entry. CFR has no concept of "attach this comment to
 * this declaration" -- it only produces plain Java text -- so this works by scanning the generated
 * source line-by-line for declaration signatures (class/interface, method, field) and matching each one
 * back to a mapping entry by DESTINATION name (methods are additionally matched by parameter count, to
 * disambiguate overloads sharing a name).
 */
final class JavadocSplicer {
	private static final Pattern CLASS_DECLARATION = Pattern.compile(
			"^(\\s*)(?:public|private|protected|static|final|abstract|strictfp|\\s)*\\b(?:class|interface|enum|@interface)\\s+([A-Za-z_$][A-Za-z0-9_$]*)");

	private static final Pattern FIELD_DECLARATION = Pattern.compile(
			"^(\\s*)(?:public|private|protected|static|final|transient|volatile|\\s)+[A-Za-z_$][A-Za-z0-9_$<>\\[\\].,? ]*\\s+([A-Za-z_$][A-Za-z0-9_$]*)\\s*[=;]");

	private static final Pattern METHOD_DECLARATION = Pattern.compile(
			"^(\\s*)(?:public|private|protected|static|final|abstract|synchronized|native|strictfp|default|\\s)+[A-Za-z_$][A-Za-z0-9_$<>\\[\\].,? ]*\\s+([A-Za-z_$][A-Za-z0-9_$]*)\\s*\\(([^)]*)\\)");

	private JavadocSplicer() {
	}

	static String splice(String source, String internalClassName, JarMapping mappings) {
		ClassMapping classMapping = mappings.getClassByToName(internalClassName);

		if (classMapping == null) {
			return source;
		}

		String[] lines = source.split("\n", -1);
		List<String> result = new ArrayList<>(lines.length);

		for (String line : lines) {
			String doc = matchDoc(line, classMapping);

			if (doc != null) {
				String indent = leadingWhitespace(line);
				result.add(indent + "/**");

				for (String docLine : doc.split("\n", -1)) {
					result.add(indent + " * " + docLine);
				}

				result.add(indent + " */");
			}

			result.add(line);
		}

		return String.join("\n", result);
	}

	private static String matchDoc(String line, ClassMapping classMapping) {
		Matcher classMatcher = CLASS_DECLARATION.matcher(line);

		if (classMatcher.find()) {
			return classMapping.javadoc;
		}

		Matcher methodMatcher = METHOD_DECLARATION.matcher(line);

		if (methodMatcher.find()) {
			String methodName = methodMatcher.group(2);
			int paramCount = countParameters(methodMatcher.group(3));
			MethodMapping methodMapping = classMapping.getMethodByToName(methodName, paramCount);
			return methodMapping != null ? methodMapping.javadoc : null;
		}

		Matcher fieldMatcher = FIELD_DECLARATION.matcher(line);

		if (fieldMatcher.find()) {
			String fieldName = fieldMatcher.group(2);
			FieldMapping fieldMapping = classMapping.getFieldByToName(fieldName);
			return fieldMapping != null ? fieldMapping.javadoc : null;
		}

		return null;
	}

	private static int countParameters(String parameterList) {
		String trimmed = parameterList.trim();

		if (trimmed.isEmpty()) {
			return 0;
		}

		return trimmed.split(",").length;
	}

	private static String leadingWhitespace(String line) {
		int i = 0;

		while (i < line.length() && Character.isWhitespace(line.charAt(i))) {
			i++;
		}

		return line.substring(0, i);
	}
}
