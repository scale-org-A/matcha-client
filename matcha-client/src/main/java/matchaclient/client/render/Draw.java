package matchaclient.client.render;

import org.lwjgl.opengl.GL11;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;

/**
 * 2D drawing primitives in GUI (scaled-resolution) space.
 *
 * <p>Geometry goes through {@link Tessellator}. Simple shapes use the {@code POSITION} format
 * with colour supplied by {@code GlStateManager}, mirroring how the game's own 2D rendering
 * works. Rounded rectangles instead use {@code POSITION_COLOR} and carry colour per vertex.
 *
 * <p>An earlier comment here claimed {@code POSITION_COLOR} did not render at all. It does; the
 * original failure was a stale {@code GlStateManager} colour modulating the vertex colours to
 * nothing, not the format. Anything drawing with it must reset that colour to opaque white
 * first.
 *
 * <p>A rounded rectangle is emitted as a single {@code GL_TRIANGLE_FAN} in one {@code draw()}
 * call. This matters for correctness, not just batching: when the shape was composed from
 * separate quads and arc wedges, every seam and corner was alpha-blended two or three times
 * over, so translucent fills came out visibly darker at the corners than in the middle.
 *
 * <p>Arcs are emitted as {@code GL_TRIANGLE_FAN}, the same mode the game uses for its own
 * circles.
 */
public final class Draw {
	/** Corner subdivisions per 90 degrees. Eight is smooth at the radii UIs actually use. */
	private static final int CORNER_SEGMENTS = 8;

	/** Horizontal slices used to fake a gradient fill, since vertex colour is unavailable. */
	private static final int GRADIENT_SLICES = 24;

	/** Rings across the feather band. Two is enough at a one-pixel width. */
	private static final int FEATHER_STEPS = 2;

	private Draw() {
	}

	private static void enable2D() {
		GlStateManager.enableBlend();
		GlStateManager.disableTexture2D();
		GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);

		// Flat 2D geometry has no meaningful facing, and the corner wedges wind the opposite
		// way to the quads. With culling left on, those wedges are back-facing and silently
		// discarded -- which is why rounded rects rendered as plus signs.
		GlStateManager.disableCull();

		// Demand smooth shading rather than assuming it.
		//
		// GL_SMOOTH is OpenGL's default, so per-vertex colour interpolates correctly on a fresh
		// context -- but vanilla's GuiSlot and Gui.drawGradientRect both switch to GL_SMOOTH for
		// their own gradients and then reset to GL_FLAT, not to the default. GlStateManager does
		// not track this mode, so nothing puts it back. Opening a screen that uses a scrolling
		// list (the world select menu, for one) therefore leaves the whole game in GL_FLAT, and
		// every triangle in a fan afterwards takes a single flat colour -- which showed up as the
		// gradient fills breaking into visible facets after navigating away and back.
		GlStateManager.shadeModel(GL11.GL_SMOOTH);
	}

	private static void disable2D() {
		GlStateManager.enableCull();
		GlStateManager.enableTexture2D();
		GlStateManager.disableBlend();

		// Vanilla's own gradient helpers leave this at GL_FLAT, so matching them keeps this
		// method's net effect on shared state the same as the game's.
		GlStateManager.shadeModel(GL11.GL_FLAT);

		// The shapes above set the vertex colour through GlStateManager rather than per-vertex,
		// and nothing else puts it back. A textured blit drawn afterwards with POSITION_TEX
		// carries no colour of its own, so it is multiplied by whatever was left here -- which
		// is why potion icons came out tinted with the colour of the last shape drawn.
		GlStateManager.color(1f, 1f, 1f, 1f);
	}

	/**
	 * Width of the softened band along a curved edge, in GUI units.
	 *
	 * <p>Derived from the GUI scale so the band is one physical pixel wide whatever the scale
	 * is. A constant in GUI units instead grows with the scale factor and reads as blurry --
	 * at scale 3 it was three times as soft as intended.
	 */
	private static float feather() {
		int scale = new ScaledResolution(Minecraft.getMinecraft()).getScaleFactor();

		return scale <= 0 ? 1f : 1f / scale;
	}

	private static void bind(MatchaColor color) {
		GlStateManager.color(color.red, color.green, color.blue, color.alpha);
	}

	// --- Rectangles -------------------------------------------------------------------

	public static void rect(float x, float y, float width, float height, MatchaColor color) {
		if (width <= 0f || height <= 0f || color.alpha <= 0f) return;

		enable2D();
		bind(color);
		quad(x, y, x + width, y + height);
		disable2D();
	}

	/**
	 * Fills a rectangle with a gradient, drawn as a run of solid slices along the gradient
	 * axis. Not as smooth as true per-vertex interpolation, but it is what this vertex format
	 * allows and the banding is invisible at UI sizes.
	 */
	public static void gradientRect(float x, float y, float width, float height, Gradient gradient) {
		if (width <= 0f || height <= 0f) return;

		enable2D();

		// Slice along whichever axis the gradient mostly runs, so the bands stay perpendicular
		// to the colour sweep.
		boolean vertical = isMostlyVertical(gradient);
		int slices = GRADIENT_SLICES;

		for (int i = 0; i < slices; i++) {
			float from = i / (float) slices;
			float to = (i + 1) / (float) slices;

			// Sample the middle of the slice so the run reads as evenly graded.
			bind(sampleAxis(gradient, (from + to) / 2f, width, height, vertical));

			if (vertical) {
				quad(x, y + height * from, x + width, y + height * to);
			} else {
				quad(x + width * from, y, x + width * to, y + height);
			}
		}

		disable2D();
	}

	public static void roundedRect(float x, float y, float width, float height, float radius,
								   MatchaColor color) {
		roundedRect(x, y, width, height, radius, radius, radius, radius, color);
	}

	/**
	 * Fills a rounded rectangle with an independent radius per corner, in the order
	 * top-left, top-right, bottom-right, bottom-left.
	 *
	 * <p>Per-corner control matters for panes inside a rounded window: clipping is
	 * rectangular, so a child filling its parent must round the corners it shares and leave
	 * its interior ones square, or its background paints over the parent's.
	 */
	public static void roundedRect(float x, float y, float width, float height,
								   float topLeft, float topRight, float bottomRight,
								   float bottomLeft, MatchaColor color) {
		roundedShape(x, y, width, height, topLeft, topRight, bottomRight, bottomLeft, color, null);
	}

	/**
	 * Fills a rounded rectangle in one draw call, optionally gradient-shaded.
	 *
	 * <p>The whole silhouette is emitted as a single {@code GL_TRIANGLE_FAN} centred on the
	 * rectangle, walking the outline once. This replaces an earlier approach that composed the
	 * shape from separate quads and arc wedges, each its own {@code draw()}.
	 *
	 * <p>That decomposition was the cause of a visible defect: wherever two pieces met -- along
	 * every interior seam, and across the corner arcs' feather rings -- the pixels were blended
	 * twice or three times instead of once. With a translucent fill each pass composites over
	 * the last, so a nominal alpha of 0.88 reached ~0.99 at the overlaps and the corners read as
	 * darker patches than the middle. Drawing the silhouette exactly once makes overlap
	 * impossible, so the fill is uniform by construction.
	 *
	 * <p>Colour is per-vertex via {@code POSITION_COLOR}, which is also what allows a real
	 * interpolated gradient here rather than the banded approximation the sliced path uses.
	 *
	 * @param gradient shading to apply, or {@code null} to use {@code color} flat
	 */
	private static void roundedShape(float x, float y, float width, float height,
									 float topLeft, float topRight, float bottomRight,
									 float bottomLeft, MatchaColor color, Gradient gradient) {
		if (width <= 0f || height <= 0f) return;
		if (gradient == null && color.alpha <= 0f) return;

		float limit = Math.min(width, height) / 2f;
		float tl = clampRadius(topLeft, limit);
		float tr = clampRadius(topRight, limit);
		float br = clampRadius(bottomRight, limit);
		float bl = clampRadius(bottomLeft, limit);

		enable2D();

		// Vertex colour supersedes the fixed-function colour, but a stale non-white value here
		// still modulates the result, so it is reset explicitly.
		GlStateManager.color(1f, 1f, 1f, 1f);

		Tessellator tessellator = Tessellator.getInstance();
		WorldRenderer renderer = tessellator.getWorldRenderer();

		renderer.begin(GL11.GL_TRIANGLE_FAN, DefaultVertexFormats.POSITION_COLOR);

		// Fan hub at the centre. Every outline vertex pairs with it, so the fan covers the
		// interior and the corners in one sweep.
		float centerX = x + width / 2f;
		float centerY = y + height / 2f;

		vertex(renderer, centerX, centerY, x, y, width, height, color, gradient);

		// Walk the outline clockwise from the top-left corner. Each corner contributes an arc
		// when rounded, or its single square point when not.
		// Each call passes both the arc's centre and the square corner to fall back on, so a
		// zero radius needs no special handling at this level.
		emitCorner(renderer, x + tl, y + tl, tl, 180f,
				x, y, x, y, width, height, color, gradient);
		emitCorner(renderer, x + width - tr, y + tr, tr, 270f,
				x + width, y, x, y, width, height, color, gradient);
		emitCorner(renderer, x + width - br, y + height - br, br, 0f,
				x + width, y + height, x, y, width, height, color, gradient);
		emitCorner(renderer, x + bl, y + height - bl, bl, 90f,
				x, y + height, x, y, width, height, color, gradient);

		// Close the loop back onto the first outline vertex, or the final wedge is missing.
		if (tl > 0f) {
			vertex(renderer, x, y + tl, x, y, width, height, color, gradient);
		} else {
			vertex(renderer, x, y, x, y, width, height, color, gradient);
		}

		tessellator.draw();

		disable2D();
	}

	/**
	 * Emits one corner's outline vertices.
	 *
	 * <p>A zero radius emits the corner point itself, which keeps the fan closed without a
	 * special case at the call site.
	 */
	private static void emitCorner(WorldRenderer renderer, float centerX, float centerY,
								   float radius, float startDegrees, float squareX, float squareY,
								   float rectX, float rectY, float rectWidth, float rectHeight,
								   MatchaColor color, Gradient gradient) {
		if (radius <= 0f) {
			vertex(renderer, squareX, squareY, rectX, rectY, rectWidth, rectHeight, color, gradient);

			return;
		}

		int segments = segmentsFor(radius);

		for (int i = 0; i <= segments; i++) {
			double angle = Math.toRadians(startDegrees + (90d * i) / segments);

			vertex(renderer, centerX + (float) Math.cos(angle) * radius,
					centerY + (float) Math.sin(angle) * radius,
					rectX, rectY, rectWidth, rectHeight, color, gradient);
		}
	}

	/**
	 * Emits one vertex, coloured either flat or by sampling the gradient at its own position.
	 */
	private static void vertex(WorldRenderer renderer, float px, float py, float rectX,
							   float rectY, float rectWidth, float rectHeight,
							   MatchaColor color, Gradient gradient) {
		MatchaColor resolved = gradient == null
				? color
				: sample(gradient, px - rectX, py - rectY, rectWidth, rectHeight);

		renderer.pos(px, py, 0d)
				.color(resolved.red, resolved.green, resolved.blue, resolved.alpha)
				.endVertex();
	}

	/**
	 * Fills a rounded rectangle with a gradient, in one draw call.
	 *
	 * <p>Because colour is now per-vertex, this is a true interpolated gradient rather than the
	 * run of discrete colour bands the previous implementation used -- and it no longer has to
	 * clip slices against the rounded silhouette, which is what made that version both intricate
	 * and prone to the same double-blending as the flat fill.
	 *
	 * <p>One consequence worth knowing: interpolation is across the fan's triangles, so the
	 * sweep is exact along the outline and at the centre, and very slightly eased in between.
	 * At UI sizes this is not distinguishable from a linear ramp.
	 */
	public static void roundedGradientRect(float x, float y, float width, float height,
										   float radius, Gradient gradient) {
		roundedGradientRect(x, y, width, height, radius, radius, radius, radius, gradient);
	}

	public static void roundedGradientRect(float x, float y, float width, float height,
										   float topLeft, float topRight, float bottomRight,
										   float bottomLeft, Gradient gradient) {
		roundedShape(x, y, width, height, topLeft, topRight, bottomRight, bottomLeft,
				MatchaColor.WHITE, gradient);
	}

	/** Draws a rounded-rect border: four straight edges plus four arc rings. */
	public static void outlineRoundedRect(float x, float y, float width, float height,
										  float radius, float thickness, MatchaColor color) {
		if (thickness <= 0f || width <= 0f || height <= 0f || color.alpha <= 0f) return;

		float r = clampRadius(radius, Math.min(width, height) / 2f);

		enable2D();
		bind(color);

		quad(x + r, y, x + width - r, y + thickness);
		quad(x + r, y + height - thickness, x + width - r, y + height);
		quad(x, y + r, x + thickness, y + height - r);
		quad(x + width - thickness, y + r, x + width, y + height - r);

		if (r > 0f) {
			arcRing(x + r, y + r, r, thickness, 180f);
			arcRing(x + width - r, y + r, r, thickness, 270f);
			arcRing(x + width - r, y + height - r, r, thickness, 0f);
			arcRing(x + r, y + height - r, r, thickness, 90f);
		}

		disable2D();
	}

	public static void circle(float centerX, float centerY, float radius, MatchaColor color) {
		if (radius <= 0f || color.alpha <= 0f) return;

		// Enough segments that the facets are finer than a pixel at this radius.
		int segments = Math.max(16, (int) (radius * 6f));
		float inner = Math.max(0f, radius - feather());

		enable2D();
		bind(color);

		Tessellator tessellator = Tessellator.getInstance();
		WorldRenderer renderer = tessellator.getWorldRenderer();

		renderer.begin(GL11.GL_TRIANGLE_FAN, DefaultVertexFormats.POSITION);
		renderer.pos(centerX, centerY, 0d).endVertex();

		for (int i = 0; i <= segments; i++) {
			double angle = (Math.PI * 2d * i) / segments;

			renderer.pos(centerX + Math.cos(angle) * inner,
					centerY + Math.sin(angle) * inner, 0d).endVertex();
		}

		tessellator.draw();

		// Feathered rim, for the same reason as the corner wedges.
		if (radius - inner > 0f) {
			for (int step = 0; step < FEATHER_STEPS; step++) {
				float from = inner + (radius - inner) * (step / (float) FEATHER_STEPS);
				float to = inner + (radius - inner) * ((step + 1) / (float) FEATHER_STEPS);
				float coverage = 1f - (step + 0.5f) / FEATHER_STEPS;

				GlStateManager.color(color.red, color.green, color.blue, color.alpha * coverage);

				renderer.begin(GL11.GL_TRIANGLE_STRIP, DefaultVertexFormats.POSITION);

				for (int i = 0; i <= segments; i++) {
					double angle = (Math.PI * 2d * i) / segments;
					double cos = Math.cos(angle);
					double sin = Math.sin(angle);

					renderer.pos(centerX + cos * from, centerY + sin * from, 0d).endVertex();
					renderer.pos(centerX + cos * to, centerY + sin * to, 0d).endVertex();
				}

				tessellator.draw();
			}
		}

		disable2D();
	}

	public static void line(float x1, float y1, float x2, float y2, float thickness,
							MatchaColor color) {
		// A quad rather than GL_LINES: line width support is inconsistent across drivers.
		float deltaX = x2 - x1;
		float deltaY = y2 - y1;
		float length = (float) Math.sqrt(deltaX * deltaX + deltaY * deltaY);

		if (length <= 0f) return;

		float offsetX = -deltaY / length * thickness / 2f;
		float offsetY = deltaX / length * thickness / 2f;

		Tessellator tessellator = Tessellator.getInstance();
		WorldRenderer renderer = tessellator.getWorldRenderer();

		enable2D();
		bind(color);

		renderer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION);
		renderer.pos(x1 + offsetX, y1 + offsetY, 0d).endVertex();
		renderer.pos(x2 + offsetX, y2 + offsetY, 0d).endVertex();
		renderer.pos(x2 - offsetX, y2 - offsetY, 0d).endVertex();
		renderer.pos(x1 - offsetX, y1 - offsetY, 0d).endVertex();
		tessellator.draw();

		disable2D();
	}

	// --- Primitives -------------------------------------------------------------------

	/** Draws one axis-aligned quad in the currently bound colour. */
	private static void quad(float left, float top, float right, float bottom) {
		if (right <= left || bottom <= top) return;

		Tessellator tessellator = Tessellator.getInstance();
		WorldRenderer renderer = tessellator.getWorldRenderer();

		renderer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION);
		renderer.pos(left, bottom, 0d).endVertex();
		renderer.pos(right, bottom, 0d).endVertex();
		renderer.pos(right, top, 0d).endVertex();
		renderer.pos(left, top, 0d).endVertex();
		tessellator.draw();
	}

	/** Draws a 90-degree ring segment, for rounded borders. */
	private static void arcRing(float centerX, float centerY, float radius, float thickness,
								float startDegrees) {
		float inner = Math.max(0f, radius - thickness);

		Tessellator tessellator = Tessellator.getInstance();
		WorldRenderer renderer = tessellator.getWorldRenderer();

		int segments = segmentsFor(radius);

		renderer.begin(GL11.GL_TRIANGLE_STRIP, DefaultVertexFormats.POSITION);

		for (int i = 0; i <= segments; i++) {
			double angle = Math.toRadians(startDegrees + (90d * i) / segments);
			double cos = Math.cos(angle);
			double sin = Math.sin(angle);

			renderer.pos(centerX + cos * radius, centerY + sin * radius, 0d).endVertex();
			renderer.pos(centerX + cos * inner, centerY + sin * inner, 0d).endVertex();
		}

		tessellator.draw();
	}

	// --- Helpers ----------------------------------------------------------------------

	/**
	 * Subdivisions for a 90-degree arc of the given radius, so the facets stay under about a
	 * pixel regardless of how large the corner is.
	 */
	private static int segmentsFor(float radius) {
		return Math.max(CORNER_SEGMENTS, Math.min(32, (int) Math.ceil(radius * 2f)));
	}

	private static float clampRadius(float radius, float limit) {
		if (radius <= 0f) return 0f;

		return Math.min(radius, limit);
	}

	private static boolean isMostlyVertical(Gradient gradient) {
		double radians = Math.toRadians(gradient.getAngleDegrees());

		return Math.abs(Math.sin(radians)) >= Math.abs(Math.cos(radians));
	}

	private static MatchaColor sample(Gradient gradient, float localX, float localY,
									  float width, float height) {
		return gradient.sample(gradient.project(localX, localY, width, height));
	}

	/** Samples the gradient at a normalized position along whichever axis it runs. */
	private static MatchaColor sampleAxis(Gradient gradient, float position, float width,
										  float height, boolean vertical) {
		return vertical
				? sample(gradient, width / 2f, height * position, width, height)
				: sample(gradient, width * position, height / 2f, width, height);
	}
}
