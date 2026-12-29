package matchaclient.client.render.font;

import java.awt.Font;
import java.awt.FontFormatException;
import java.io.IOException;
import java.io.InputStream;

/**
 * Loads the bundled Inter and Montserrat faces and exposes the renderers the client draws
 * with.
 *
 * <p>Only the weights actually used are shipped; see {@code fonts/OFL.txt} for the license
 * they are distributed under.
 */
public final class Fonts {
	private static final String REGULAR = "/fonts/Inter_18pt-Regular.ttf";
	private static final String MEDIUM = "/fonts/Inter_18pt-Medium.ttf";
	private static final String SEMIBOLD = "/fonts/Inter_18pt-SemiBold.ttf";
	private static final String BOLD = "/fonts/Inter_18pt-Bold.ttf";
	private static final String DISPLAY = "/fonts/Montserrat-ExtraBold.ttf";

	public static MatchaFontRenderer small;
	public static MatchaFontRenderer regular;
	public static MatchaFontRenderer medium;
	public static MatchaFontRenderer semibold;
	public static MatchaFontRenderer bold;
	public static MatchaFontRenderer heading;
	public static MatchaFontRenderer title;

	/** Montserrat ExtraBold, for the wordmark on the main menu. */
	public static MatchaFontRenderer display;

	/** The same face at a size suited to small all-caps labels beneath the wordmark. */
	public static MatchaFontRenderer displaySmall;

	private static boolean loaded;

	private Fonts() {
	}

	public static boolean isLoaded() {
		return loaded;
	}

	/**
	 * Rasterizes every renderer. Must run on the render thread, since building an atlas
	 * uploads a GL texture.
	 */
	public static synchronized void load() throws IOException, FontFormatException {
		if (loaded) return;

		Font regularFace = loadFace(REGULAR);
		Font mediumFace = loadFace(MEDIUM);
		Font semiboldFace = loadFace(SEMIBOLD);
		Font boldFace = loadFace(BOLD);
		Font displayFace = loadFace(DISPLAY);

		// Sized to sit close to vanilla's 9px line height at the default GUI scale; the
		// earlier values were authored as if these were CSS pixels and rendered oversized.
		small = new MatchaFontRenderer(regularFace, 7f);
		regular = new MatchaFontRenderer(regularFace, 8f);
		medium = new MatchaFontRenderer(mediumFace, 8f);
		semibold = new MatchaFontRenderer(semiboldFace, 9f);
		bold = new MatchaFontRenderer(boldFace, 9f);
		heading = new MatchaFontRenderer(semiboldFace, 12f);
		title = new MatchaFontRenderer(boldFace, 26f);

		// Montserrat ExtraBold is a display face; it wants to be large and widely tracked.
		display = new MatchaFontRenderer(displayFace, 15f);
		displaySmall = new MatchaFontRenderer(displayFace, 7f);

		loaded = true;
	}

	private static Font loadFace(String resource) throws IOException, FontFormatException {
		try (InputStream stream = Fonts.class.getResourceAsStream(resource)) {
			if (stream == null) {
				throw new IOException("bundled font missing from resources: " + resource);
			}

			return Font.createFont(Font.TRUETYPE_FONT, stream);
		}
	}
}
