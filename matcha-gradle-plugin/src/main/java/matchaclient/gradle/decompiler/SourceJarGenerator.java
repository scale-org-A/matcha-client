package matchaclient.gradle.decompiler;

import matchaclient.gradle.mapping.model.JarMapping;
import org.benf.cfr.reader.api.CfrDriver;
import org.benf.cfr.reader.api.OutputSinkFactory;
import org.benf.cfr.reader.api.SinkReturns;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Decompiles a remapped reference jar with CFR, splices in Javadoc comments carried on the JarMapping
 * where available, and packages the result into a -sources.jar. This exists so an IDE can show real,
 * readable decompiled source (with genuine mapped identifier names and documentation, when the
 * project's mappings carry any) for the Minecraft dependency, instead of falling back to its own
 * on-the-fly bytecode decompile view.
 */
public final class SourceJarGenerator {
	private SourceJarGenerator() {
	}

	/**
	 * Generates outputSourcesJar from inputJar's classes, or does nothing if outputSourcesJar already
	 * exists and holds one source file per input class.
	 *
	 * Deliberately not an mtime comparison: inputJar reaches its final path via Files.move, which
	 * preserves the moved file's original mtime instead of setting it to now, so a freshly regenerated
	 * inputJar can appear OLDER than a sources jar decompiled from an earlier version of it. Comparing
	 * entry counts instead ties the cache check to the actual content relationship between the two
	 * jars, and additionally catches a sources jar left truncated by an interrupted earlier run.
	 */
	public static void generate(Path inputJar, Path outputSourcesJar, JarMapping mappings) throws IOException {
		if (Files.exists(outputSourcesJar) && countEntries(outputSourcesJar, ".java") == countEntries(inputJar, ".class")) {
			return;
		}

		Files.createDirectories(outputSourcesJar.getParent());

		// Suffix deliberately does not end in ".jar" -- see the note in RemappingEngine.remap.
		Path tempOutput = Files.createTempFile(outputSourcesJar.getParent(), outputSourcesJar.getFileName().toString(), ".sources.tmp");

		Map<String, String> decompiledSources = new HashMap<>();

		OutputSinkFactory sinkFactory = new OutputSinkFactory() {
			@Override
			public List<SinkClass> getSupportedSinks(SinkType sinkType, Collection<SinkClass> collection) {
				if (sinkType == SinkType.JAVA) {
					return Collections.singletonList(SinkClass.DECOMPILED);
				}

				return Collections.singletonList(SinkClass.STRING);
			}

			@Override
			@SuppressWarnings("unchecked")
			public <T> Sink<T> getSink(SinkType sinkType, SinkClass sinkClass) {
				if (sinkType == SinkType.JAVA && sinkClass == SinkClass.DECOMPILED) {
					return (Sink<T>) (Sink<SinkReturns.Decompiled>) decompiled -> {
						String internalName = decompiled.getPackageName().isEmpty()
								? decompiled.getClassName()
								: decompiled.getPackageName().replace('.', '/') + "/" + decompiled.getClassName();

						decompiledSources.put(internalName, decompiled.getJava());
					};
				}

				// Ignore SUMMARY/PROGRESS/EXCEPTION/LINENUMBER output -- only the decompiled Java text
				// itself is needed.
				return ignored -> {
				};
			}
		};

		CfrDriver driver = new CfrDriver.Builder()
				.withOutputSink(sinkFactory)
				.withOptions(Collections.singletonMap("silent", "true"))
				.build();

		try {
			driver.analyse(Collections.singletonList(inputJar.toString()));

			try (java.io.OutputStream fileOut = Files.newOutputStream(tempOutput);
					JarOutputStream jarOut = new JarOutputStream(fileOut)) {

				for (Map.Entry<String, String> entry : decompiledSources.entrySet()) {
					String internalName = entry.getKey();
					String source = JavadocSplicer.splice(entry.getValue(), internalName, mappings);

					jarOut.putNextEntry(new JarEntry(internalName + ".java"));
					jarOut.write(source.getBytes(StandardCharsets.UTF_8));
					jarOut.closeEntry();
				}
			}

			Files.move(tempOutput, outputSourcesJar, StandardCopyOption.REPLACE_EXISTING);
		} finally {
			Files.deleteIfExists(tempOutput);
		}
	}

	private static int countEntries(Path jar, String suffix) throws IOException {
		try (ZipFile zip = new ZipFile(jar.toFile())) {
			int count = 0;
			Enumeration<? extends ZipEntry> entries = zip.entries();

			while (entries.hasMoreElements()) {
				ZipEntry entry = entries.nextElement();

				if (!entry.isDirectory() && entry.getName().endsWith(suffix)) {
					count++;
				}
			}

			return count;
		}
	}
}
