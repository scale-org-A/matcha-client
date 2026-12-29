package matchaclient.gradle.resolve;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.TypeAdapter;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * Reads/writes a List&lt;Entry&gt; as JSON, so DownloadLibrariesTask can expose its resolved library
 * list (name + on-disk artifact/natives paths) as a real Gradle task output file -- downstream tasks
 * (ExtractNativesTask, RemapMinecraftJarTask) declare this file as their own @InputFile and parse it
 * back into Entry instances at execution time, the same way FetchVersionInfoTask's version.json is
 * re-parsed by every task that needs VersionInfo.
 */
public final class ResolvedLibraryManifest {
	private static final Type LIST_TYPE = new TypeToken<List<Entry>>() {
	}.getType();

	private static final Gson GSON = new GsonBuilder()
			.registerTypeHierarchyAdapter(Path.class, new PathAdapter())
			.create();

	private ResolvedLibraryManifest() {
	}

	public static void write(Path manifestFile, List<Entry> libraries) throws IOException {
		Files.createDirectories(manifestFile.getParent());
		Files.write(manifestFile, GSON.toJson(libraries, LIST_TYPE).getBytes(StandardCharsets.UTF_8));
	}

	public static List<Entry> read(Path manifestFile) throws IOException {
		String json = new String(Files.readAllBytes(manifestFile), StandardCharsets.UTF_8);
		return GSON.fromJson(json, LIST_TYPE);
	}

	/**
	 * A single resolved library: its declared name plus where its artifact/native-library classifier
	 * jar landed on disk (either may be null -- a library with no natives has no nativesFile, and one
	 * with no downloadable artifact, e.g. a name-only entry, has no file).
	 */
	public static final class Entry {
		public final String name;
		public final Path file;
		public final Path nativesFile;

		public Entry(String name, Path file, Path nativesFile) {
			this.name = name;
			this.file = file;
			this.nativesFile = nativesFile;
		}
	}

	private static final class PathAdapter extends TypeAdapter<Path> {
		@Override
		public void write(JsonWriter out, Path value) throws IOException {
			if (value == null) {
				out.nullValue();
			} else {
				out.value(value.toString());
			}
		}

		@Override
		public Path read(JsonReader in) throws IOException {
			if (in.peek() == com.google.gson.stream.JsonToken.NULL) {
				in.nextNull();
				return null;
			}

			return Paths.get(in.nextString());
		}
	}
}
