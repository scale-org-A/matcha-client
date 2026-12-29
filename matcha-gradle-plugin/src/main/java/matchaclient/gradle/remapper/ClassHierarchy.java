package matchaclient.gradle.remapper;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Maps a class's internal name to its supertypes (superclass + interfaces), read directly from the jars
 * involved in a remap. MCP's SRG mappings only record a method/field on the class that DECLARES it -- a
 * call site whose static type is some subclass (e.g. DynamicTexture calling the AbstractTexture-declared
 * getGlTextureId()) has no mapping entry under the subclass's own ClassMapping, and needs this hierarchy
 * to walk up to the declaring supertype instead. The jar being remapped alone is not enough: a mod jar's
 * own classes routinely extend/implement Minecraft classes that live only in the separate reference
 * jar (and its libraries), so the hierarchy must be built from every jar on the relevant classpath, not
 * just the one being rewritten.
 */
final class ClassHierarchy {
	private final Map<String, String> superclassOf = new HashMap<>();
	private final Map<String, String[]> interfacesOf = new HashMap<>();

	static ClassHierarchy read(Path jar) throws IOException {
		return read(Collections.singletonList(jar));
	}

	static ClassHierarchy read(List<Path> jars) throws IOException {
		ClassHierarchy hierarchy = new ClassHierarchy();

		for (Path jar : jars) {
			hierarchy.readInto(jar);
		}

		return hierarchy;
	}

	private void readInto(Path jar) throws IOException {
		try (ZipFile zipFile = new ZipFile(jar.toFile())) {
			java.util.Enumeration<? extends ZipEntry> entries = zipFile.entries();

			while (entries.hasMoreElements()) {
				ZipEntry entry = entries.nextElement();

				if (!entry.getName().endsWith(".class")) {
					continue;
				}

				try (InputStream input = zipFile.getInputStream(entry)) {
					ClassReader reader = new ClassReader(input);
					this.superclassOf.put(reader.getClassName(), reader.getSuperName());
					this.interfacesOf.put(reader.getClassName(), reader.getInterfaces());
				}
			}
		}
	}

	/**
	 * Every supertype (superclass, then interfaces, transitively) of the given class, in
	 * declaration-search order, NOT including the class itself. Classes outside the jar (e.g. JRE/LWJGL
	 * types) have no recorded superclass and simply end the walk up that branch.
	 */
	List<String> supertypesOf(String internalName) {
		List<String> result = new ArrayList<>();
		collectSupertypes(internalName, result);
		return result;
	}

	private void collectSupertypes(String internalName, List<String> result) {
		String superclass = superclassOf.get(internalName);

		if (superclass != null && !"java/lang/Object".equals(superclass)) {
			result.add(superclass);
			collectSupertypes(superclass, result);
		}

		String[] interfaces = interfacesOf.get(internalName);

		if (interfaces != null) {
			for (String interfaceName : interfaces) {
				result.add(interfaceName);
				collectSupertypes(interfaceName, result);
			}
		}
	}
}
