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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class TinyV1MappingProvider {
	public JarMapping create(Path mappingFile, String fromNamespace, String toNamespace) throws IOException {
		List<String> namespaces = new ArrayList<>();
		List<String[]> classLines = new ArrayList<>();
		List<String[]> fieldLines = new ArrayList<>();
		List<String[]> methodLines = new ArrayList<>();

		int lineNumber = 0;

		for (String line : Files.readAllLines(mappingFile)) {
			String[] fields = line.split("\t");

			if (lineNumber == 0) {
				namespaces.addAll(Arrays.asList(fields).subList(1, fields.length));
			} else {
				switch (fields[0].toLowerCase()) {
					case "class":
						classLines.add(fields);
						break;
					case "field":
						fieldLines.add(fields);
						break;
					case "method":
						methodLines.add(fields);
						break;
					default:
						break;
				}
			}

			lineNumber++;
		}

		int fromIndex = namespaces.indexOf(fromNamespace);
		int toIndex = namespaces.indexOf(toNamespace);

		if (fromIndex < 0 || toIndex < 0) {
			throw new IllegalArgumentException("Tiny v1 mapping file does not contain namespaces " + fromNamespace + "/" + toNamespace + " (found " + namespaces + ")");
		}

		JarMapping jarMapping = new JarMapping();
		Map<String, ClassMapping> classesByFromName = new HashMap<>();

		for (String[] fields : classLines) {
			Map<String, String> byNamespace = namespaceMap(namespaces, fields, 1);
			String fromName = byNamespace.get(fromNamespace);
			ClassMapping classMapping = new ClassMapping(fromName, byNamespace.get(toNamespace), null);
			jarMapping.put(classMapping);
			classesByFromName.put(fromName, classMapping);
		}

		for (String[] fields : fieldLines) {
			Map<String, String> byNamespace = namespaceMap(namespaces, fields, 3);
			String ownerFrom = fields[1];
			String descriptor = fields[2];

			ClassMapping owner = classesByFromName.get(ownerFrom);

			if (owner == null) {
				continue;
			}

			owner.putField(new FieldMapping(byNamespace.get(fromNamespace), descriptor, byNamespace.get(toNamespace), null));
		}

		for (String[] fields : methodLines) {
			Map<String, String> byNamespace = namespaceMap(namespaces, fields, 3);
			String ownerFrom = fields[1];
			String descriptor = fields[2];

			ClassMapping owner = classesByFromName.get(ownerFrom);

			if (owner == null) {
				continue;
			}

			owner.putMethod(new MethodMapping(byNamespace.get(fromNamespace), descriptor, byNamespace.get(toNamespace), null));
		}

		return jarMapping;
	}

	private static Map<String, String> namespaceMap(List<String> namespaces, String[] fields, int startIndex) {
		Map<String, String> map = new LinkedHashMap<>();

		for (int i = 0; startIndex + i < fields.length; i++) {
			map.put(namespaces.get(i), fields[startIndex + i]);
		}

		return map;
	}
}
