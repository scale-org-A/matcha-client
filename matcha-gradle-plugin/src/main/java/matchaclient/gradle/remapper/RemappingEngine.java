package matchaclient.gradle.remapper;

import matchaclient.gradle.mapping.model.JarMapping;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Remaps every class entry in a jar (renaming classes/methods/fields per the supplied JarMapping, and
 * rewriting @Mixin annotation target references in the same pass -- see MatchaClassRemapper), copying
 * non-class resources through and dropping entries that must not survive a remap (see
 * dropResourceEntry). Used both to remap the Minecraft client/server jar (obfuscated -> named, producing
 * a reference jar for compiling against) and to reobfuscate the user's compiled code (named ->
 * obfuscated, using an inverted JarMapping) -- the remap itself doesn't distinguish the two; only the
 * direction of the supplied JarMapping does.
 *
 * Plain ClassWriter/ClassReader (no COMPUTE_FRAMES/COMPUTE_MAXS, no EXPAND_FRAMES) is deliberate: the
 * whole remap pipeline (MatchaClassRemapper and everything it delegates to) only ever renames symbols
 * (classes/methods/fields, annotation values, local variable/parameter names) -- it never inserts,
 * removes, or reorders instructions, so a method's existing stack map frames remain structurally valid
 * as-is; ASM's ClassRemapper already remaps the type references embedded in those frames while copying
 * them through. Recomputing frames from scratch (COMPUTE_FRAMES) would need to resolve common
 * superclasses for arbitrary classpath types, which requires either loading those classes on the JVM's
 * own classloader (impossible for classes that exist only in the jar being remapped) or a separate
 * classpath index to answer that offline -- unnecessary complexity when nothing here ever needs a
 * common-superclass answer in the first place.
 */
public final class RemappingEngine {
	private RemappingEngine() {
	}

	/**
	 * Remaps inputJar into outputJar. Writes to a temp file first and moves it into place only on
	 * success, so a killed/interrupted remap never leaves a partial file at outputJar that a later
	 * "already exists" check would mistake for a completed remap.
	 */
	public static void remap(Path inputJar, Path outputJar, JarMapping jarMapping) throws IOException {
		remap(inputJar, outputJar, jarMapping, Collections.emptyList());
	}

	/**
	 * Same as {@link #remap(Path, Path, JarMapping)}, but also reads classpathJars into the class
	 * hierarchy used to resolve inherited members. Needed whenever the jar being remapped contains code
	 * that extends/implements classes it doesn't itself declare (e.g. a mod jar's classes extending
	 * Minecraft classes) -- SRG only maps a member on the class that DECLARES it, so resolving an
	 * inherited member's owner requires seeing the declaring class's supertype chain too, which may live
	 * entirely outside inputJar.
	 */
	public static void remap(Path inputJar, Path outputJar, JarMapping jarMapping, List<Path> classpathJars) throws IOException {
		// Suffix deliberately does not end in ".jar": these temp files are created in the same cache
		// directory that a synthetic Ivy repository is rooted at, and anything matching *.jar there is a
		// candidate artifact. A crashed run that leaves one behind must not be resolvable as the
		// Minecraft dependency.
		Path tempOutput = Files.createTempFile(outputJar.getParent(), outputJar.getFileName().toString(), ".remap.tmp");
		Files.delete(tempOutput);

		try {
			remapUnsafe(inputJar, tempOutput, jarMapping, classpathJars);
			Files.move(tempOutput, outputJar, StandardCopyOption.REPLACE_EXISTING);
		} finally {
			Files.deleteIfExists(tempOutput);
		}
	}

	private static void remapUnsafe(Path inputJar, Path outputJar, JarMapping jarMapping, List<Path> classpathJars) throws IOException {
		List<Path> hierarchyJars = new ArrayList<>();
		hierarchyJars.add(inputJar);
		hierarchyJars.addAll(classpathJars);
		ClassHierarchy hierarchy = ClassHierarchy.read(hierarchyJars);

		try (ZipFile input = new ZipFile(inputJar.toFile());
			 OutputStream fileOut = Files.newOutputStream(outputJar);
			 ZipOutputStream output = new ZipOutputStream(fileOut)) {

			java.util.Enumeration<? extends ZipEntry> entries = input.entries();

			while (entries.hasMoreElements()) {
				ZipEntry entry = entries.nextElement();
				String name = entry.getName();

				if (entry.isDirectory()) {
					continue;
				}

				if (dropResourceEntry(name)) {
					continue;
				}

				if (name.endsWith(".class")) {
					String fromInternalName = name.substring(0, name.length() - ".class".length());
					String toInternalName = jarMapping.getClass(fromInternalName) != null
							? jarMapping.getClass(fromInternalName).toName
							: fromInternalName;

					output.putNextEntry(new ZipEntry(toInternalName + ".class"));

					try (InputStream entryInput = input.getInputStream(entry)) {
						output.write(remapClass(entryInput, jarMapping, hierarchy));
					}
				} else {
					output.putNextEntry(new ZipEntry(name));

					try (InputStream entryInput = input.getInputStream(entry)) {
						copy(entryInput, output);
					}
				}

				output.closeEntry();
			}
		}
	}

	public static byte[] remapClass(InputStream inputStream, JarMapping jarMapping, ClassHierarchy hierarchy) throws IOException {
		byte[] classBytes = readAllBytes(inputStream);

		ClassReader classReader = new ClassReader(classBytes);
		ClassWriter classWriter = new ClassWriter(0);
		ClassVisitor visitor = new MatchaClassRemapper(classWriter, jarMapping, hierarchy);

		classReader.accept(visitor, 0);

		return classWriter.toByteArray();
	}

	private static byte[] readAllBytes(InputStream input) throws IOException {
		java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
		copy(input, buffer);
		return buffer.toByteArray();
	}

	/**
	 * Entries that must not survive a remap into the output jar:
	 *
	 * - Anything nested more than one level inside META-INF (e.g. META-INF/services/*), mirroring
	 *   tiny-remapper's NonClassCopyMode.SKIP_META_INF, while still preserving direct children like
	 *   MANIFEST.MF.
	 *
	 * - Signature files (META-INF/*.SF, *.RSA, *.DSA). Mojang's client/server jars are signed, and the
	 *   signature's recorded digests only match the ORIGINAL obfuscated class bytes -- once the remap
	 *   rewrites the classes, those digests no longer match, and the JVM throws a
	 *   SecurityException/ClassFormatError at class-load time if the stale signature files are left in.
	 *
	 * - Mixin refmap JSON files (mixins.*.refmap.json). Mixin's own annotation processor still writes
	 *   one of these at dev-compile time. Since MatchaClassRemapper rewrites every annotation's target
	 *   references directly in the compiled bytecode during this same remap pass, a leftover refmap
	 *   would be redundant at best -- dropping it here guarantees the distributed jar has no refmap for
	 *   Mixin to even attempt to consult.
	 */
	private static boolean dropResourceEntry(String entryName) {
		return isNestedMetaInf(entryName) || isSignatureFile(entryName) || isMixinRefmap(entryName);
	}

	private static boolean isNestedMetaInf(String entryName) {
		return entryName.startsWith("META-INF/") && entryName.indexOf('/', "META-INF/".length()) >= 0;
	}

	private static boolean isSignatureFile(String entryName) {
		if (!entryName.startsWith("META-INF/")) {
			return false;
		}

		String upperName = entryName.toUpperCase(java.util.Locale.ROOT);
		return upperName.endsWith(".SF") || upperName.endsWith(".RSA") || upperName.endsWith(".DSA");
	}

	private static boolean isMixinRefmap(String entryName) {
		return entryName.startsWith("mixins.") && entryName.endsWith(".refmap.json");
	}

	private static void copy(InputStream input, OutputStream output) throws IOException {
		byte[] buffer = new byte[8192];
		int read;

		while ((read = input.read(buffer)) != -1) {
			output.write(buffer, 0, read);
		}
	}
}
