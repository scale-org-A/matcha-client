package matchaclient.gradle.mapping.reader;

import matchaclient.gradle.mapping.model.ClassMapping;
import matchaclient.gradle.mapping.model.FieldMapping;
import matchaclient.gradle.mapping.model.JarMapping;
import matchaclient.gradle.mapping.model.MethodMapping;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads Mojang's ProGuard-style client_mappings.txt / server_mappings.txt.
 * The file maps named (real) -> obfuscated, so this inverts direction to
 * produce an obfuscated -> named JarMapping, matching every other reader's
 * fromName/toName convention (fromName is always the obfuscated identifier).
 */
public class ProguardMappingProvider {
	private static final Pattern CLASS_HEADER = Pattern.compile("^(\\S+) -> (\\S+):$");
	private static final Pattern MEMBER_LINE = Pattern.compile("^\\s+(?:\\d+:\\d+:)?(\\S+) ([^\\s(]+)(?:\\(([^)]*)\\))? -> (\\S+)$");

	private static class ClassEntry {
		String namedName;
		String obfName;
	}

	private static class FieldEntry {
		String obfOwner;
		String namedType;
		String namedName;
		String obfName;
	}

	private static class MethodEntry {
		String obfOwner;
		String namedReturnType;
		String namedName;
		List<String> namedParamTypes;
		String obfName;
	}

	public JarMapping create(Path mappingFile) throws IOException {
		List<ClassEntry> classEntries = new ArrayList<>();
		List<FieldEntry> fieldEntries = new ArrayList<>();
		List<MethodEntry> methodEntries = new ArrayList<>();

		ClassEntry currentClass = null;

		for (String line : Files.readAllLines(mappingFile)) {
			if (line.isEmpty() || line.startsWith("#")) {
				continue;
			}

			if (!Character.isWhitespace(line.charAt(0))) {
				Matcher matcher = CLASS_HEADER.matcher(line);

				if (matcher.matches()) {
					currentClass = new ClassEntry();
					currentClass.namedName = matcher.group(1);
					currentClass.obfName = matcher.group(2);
					classEntries.add(currentClass);
				}

				continue;
			}

			if (currentClass == null) {
				continue;
			}

			Matcher member = MEMBER_LINE.matcher(line);

			if (!member.matches()) {
				continue;
			}

			String type = member.group(1);
			String name = member.group(2);
			String params = member.group(3);
			String obfName = member.group(4);

			if (params != null) {
				MethodEntry method = new MethodEntry();
				method.obfOwner = currentClass.obfName;
				method.namedReturnType = type;
				method.namedName = name;
				method.namedParamTypes = params.isEmpty() ? new ArrayList<>() : splitParams(params);
				method.obfName = obfName;
				methodEntries.add(method);
			} else {
				FieldEntry field = new FieldEntry();
				field.obfOwner = currentClass.obfName;
				field.namedType = type;
				field.namedName = name;
				field.obfName = obfName;
				fieldEntries.add(field);
			}
		}

		Map<String, String> namedToObfClass = new HashMap<>();
		for (ClassEntry entry : classEntries) {
			namedToObfClass.put(entry.namedName, entry.obfName);
		}

		JarMapping jarMapping = new JarMapping();
		Map<String, ClassMapping> classesByObfName = new HashMap<>();

		for (ClassEntry entry : classEntries) {
			ClassMapping classMapping = new ClassMapping(toInternalName(entry.obfName), toInternalName(entry.namedName), null);
			jarMapping.put(classMapping);
			classesByObfName.put(entry.obfName, classMapping);
		}

		for (FieldEntry field : fieldEntries) {
			ClassMapping owner = classesByObfName.get(field.obfOwner);

			if (owner == null) {
				continue;
			}

			String descriptor = toDescriptor(field.namedType, namedToObfClass);
			owner.putField(new FieldMapping(field.obfName, descriptor, field.namedName, null));
		}

		for (MethodEntry method : methodEntries) {
			ClassMapping owner = classesByObfName.get(method.obfOwner);

			if (owner == null) {
				continue;
			}

			String descriptor = toMethodDescriptor(method.namedReturnType, method.namedParamTypes, namedToObfClass);
			owner.putMethod(new MethodMapping(method.obfName, descriptor, method.namedName, null));
		}

		return jarMapping;
	}

	private static List<String> splitParams(String params) {
		List<String> result = new ArrayList<>();

		for (String part : params.split(",")) {
			result.add(part.trim());
		}

		return result;
	}

	private static String toInternalName(String dottedName) {
		return dottedName.replace('.', '/');
	}

	private static String toMethodDescriptor(String namedReturnType, List<String> namedParamTypes, Map<String, String> namedToObfClass) {
		StringBuilder builder = new StringBuilder("(");

		for (String paramType : namedParamTypes) {
			builder.append(toDescriptor(paramType, namedToObfClass));
		}

		builder.append(')');
		builder.append(toDescriptor(namedReturnType, namedToObfClass));

		return builder.toString();
	}

	private static String toDescriptor(String namedType, Map<String, String> namedToObfClass) {
		int arrayDimensions = 0;
		String baseType = namedType;

		while (baseType.endsWith("[]")) {
			arrayDimensions++;
			baseType = baseType.substring(0, baseType.length() - 2);
		}

		StringBuilder prefix = new StringBuilder();
		for (int i = 0; i < arrayDimensions; i++) {
			prefix.append('[');
		}

		String descriptor;

		switch (baseType) {
			case "void":
				descriptor = "V";
				break;
			case "boolean":
				descriptor = "Z";
				break;
			case "byte":
				descriptor = "B";
				break;
			case "char":
				descriptor = "C";
				break;
			case "short":
				descriptor = "S";
				break;
			case "int":
				descriptor = "I";
				break;
			case "long":
				descriptor = "J";
				break;
			case "float":
				descriptor = "F";
				break;
			case "double":
				descriptor = "D";
				break;
			default:
				String obfName = namedToObfClass.get(baseType);
				String internalName = toInternalName(obfName == null ? baseType : obfName);
				descriptor = "L" + internalName + ";";
				break;
		}

		return prefix + descriptor;
	}
}
