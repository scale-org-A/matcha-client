package matchaclient.gradle.mapping.reader;

import matchaclient.gradle.mapping.model.ClassMapping;
import matchaclient.gradle.mapping.model.FieldMapping;
import matchaclient.gradle.mapping.model.JarMapping;
import matchaclient.gradle.mapping.model.MethodMapping;
import matchaclient.gradle.mapping.model.ParameterMapping;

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
 * Reads MCP mappings: a joined.srg file (obfuscated -> SRG names) plus methods.csv/fields.csv/params.csv
 * (SRG -> human-readable MCP names) from mcp_stable. Produces an obfuscated -> MCP-named mapping directly,
 * so fromNamespace/toNamespace are ignored (MCP mappings are always obfuscated -> mcp). The "desc" column
 * of methods.csv/fields.csv (a human-written description MCP provides per searge name) is carried
 * straight onto each ClassMapping/MethodMapping/FieldMapping's own javadoc field, for use by
 * SourceJarGenerator when splicing Javadoc into decompiled source. MCP has no class-level descriptions,
 * only method/field.
 */
public class McpMappingProvider {
	private static final Pattern SRG_METHOD_ID = Pattern.compile("func_(\\d+)_.*");

	private static class ClassEntry {
		String obfName;
		String srgName;
		final List<FieldEntry> fields = new ArrayList<>();
		final List<MethodEntry> methods = new ArrayList<>();
	}

	private static class FieldEntry {
		String obfName;
		String seargeName;
		String srgName;
	}

	private static class MethodEntry {
		String obfName;
		String obfDescriptor;
		String srgName;
		String mcpName;
	}

	public JarMapping create(Path srgFile, Path methodsCsv, Path fieldsCsv, Path paramsCsv) throws IOException {
		Map<String, ClassEntry> classesByObfName = new HashMap<>();
		Map<String, String> methodNames = new HashMap<>();
		Map<String, String> fieldNames = new HashMap<>();
		Map<String, String> paramNames = new HashMap<>();
		Map<String, String> methodDescs = new HashMap<>();
		Map<String, String> fieldDescs = new HashMap<>();

		readCsvNames(methodsCsv, methodNames, methodDescs);
		readCsvNames(fieldsCsv, fieldNames, fieldDescs);
		readCsvNames(paramsCsv, paramNames, null);

		for (String line : Files.readAllLines(srgFile)) {
			if (line.startsWith("CL:")) {
				String[] parts = line.substring(4).trim().split(" ");
				ClassEntry entry = new ClassEntry();
				entry.obfName = parts[0];
				entry.srgName = parts[1];
				classesByObfName.put(entry.obfName, entry);
			}
		}

		for (String line : Files.readAllLines(srgFile)) {
			if (line.startsWith("FD:")) {
				String[] parts = line.substring(4).trim().split(" ");
				String[] obf = splitOwnerName(parts[0]);
				String[] srg = splitOwnerName(parts[1]);

				ClassEntry owner = classesByObfName.get(obf[0]);
				if (owner == null) {
					continue;
				}

				FieldEntry field = new FieldEntry();
				field.obfName = obf[1];
				field.seargeName = srg[1];
				field.srgName = mcpName(srg[1], fieldNames);
				owner.fields.add(field);
			} else if (line.startsWith("MD:")) {
				String[] parts = line.substring(4).trim().split(" ");
				String[] obf = splitOwnerName(parts[0]);
				String obfDescriptor = parts[1];
				String[] srg = splitOwnerName(parts[2]);

				ClassEntry owner = classesByObfName.get(obf[0]);
				if (owner == null) {
					continue;
				}

				MethodEntry method = new MethodEntry();
				method.obfName = obf[1];
				method.obfDescriptor = obfDescriptor;
				method.srgName = srg[1];
				method.mcpName = mcpName(srg[1], methodNames);
				owner.methods.add(method);
			}
		}

		JarMapping jarMapping = new JarMapping();

		for (ClassEntry classEntry : classesByObfName.values()) {
			jarMapping.put(new ClassMapping(classEntry.obfName, classEntry.srgName, null));
		}

		for (ClassEntry classEntry : classesByObfName.values()) {
			ClassMapping classMapping = jarMapping.getClass(classEntry.obfName);

			for (FieldEntry field : classEntry.fields) {
				classMapping.putField(new FieldMapping(field.obfName, null, field.srgName, fieldDescs.get(field.seargeName)));
			}

			for (MethodEntry method : classEntry.methods) {
				MethodMapping methodMapping = new MethodMapping(method.obfName, method.obfDescriptor, method.mcpName, methodDescs.get(method.srgName));
				classMapping.putMethod(methodMapping);

				Matcher matcher = SRG_METHOD_ID.matcher(method.srgName);

				if (matcher.matches()) {
					String methodId = matcher.group(1);
					addParameterMappings(methodMapping, methodId, paramNames);
				}
			}
		}

		return jarMapping;
	}

	private static void addParameterMappings(MethodMapping methodMapping, String methodId, Map<String, String> paramNames) {
		for (int slot = 0; slot < 32; slot++) {
			String seargeParamName = "p_" + methodId + "_" + slot + "_";
			String mcpParamName = paramNames.get(seargeParamName);

			if (mcpParamName != null) {
				methodMapping.addParameter(new ParameterMapping(slot, seargeParamName, mcpParamName));
			}
		}
	}

	private static String[] splitOwnerName(String ownerSlashName) {
		int lastSlash = ownerSlashName.lastIndexOf('/');
		return new String[] {ownerSlashName.substring(0, lastSlash), ownerSlashName.substring(lastSlash + 1)};
	}

	private static String mcpName(String srgName, Map<String, String> csvNames) {
		String mapped = csvNames.get(srgName);
		return mapped == null ? srgName : mapped;
	}

	/**
	 * Parses a "searge,name,side,desc" CSV row. The desc column can contain embedded commas wrapped in
	 * double quotes (e.g. "True if potion effect duration is at maximum, false otherwise."), which a
	 * plain indexOf(',') split would incorrectly break on -- so this walks the line char-by-char,
	 * tracking quote state, rather than splitting naively.
	 */
	private static void readCsvNames(Path csvFile, Map<String, String> target, Map<String, String> descTarget) throws IOException {
		List<String> lines = Files.readAllLines(csvFile);

		for (int i = 1; i < lines.size(); i++) {
			List<String> columns = splitCsvLine(lines.get(i));

			if (columns.size() < 2) {
				continue;
			}

			String searge = columns.get(0);
			String name = columns.get(1);
			target.put(searge, name);

			if (descTarget != null && columns.size() >= 4) {
				String desc = unquote(columns.get(3));

				if (!desc.isEmpty()) {
					descTarget.put(searge, desc);
				}
			}
		}
	}

	private static List<String> splitCsvLine(String line) {
		List<String> columns = new ArrayList<>();
		StringBuilder current = new StringBuilder();
		boolean inQuotes = false;

		for (int i = 0; i < line.length(); i++) {
			char c = line.charAt(i);

			if (c == '"') {
				inQuotes = !inQuotes;
				current.append(c);
			} else if (c == ',' && !inQuotes) {
				columns.add(current.toString());
				current.setLength(0);
			} else {
				current.append(c);
			}
		}

		columns.add(current.toString());
		return columns;
	}

	private static String unquote(String value) {
		if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
			return value.substring(1, value.length() - 1).replace("\"\"", "\"");
		}

		return value;
	}
}
