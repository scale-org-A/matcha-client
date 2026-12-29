package matchaclient.client.render;

import java.util.ArrayDeque;
import java.util.Deque;

import org.lwjgl.opengl.GL11;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;

/**
 * A clip-rectangle stack in GUI space.
 *
 * <p>{@code glScissor} works in framebuffer pixels with the origin at the bottom left, while
 * the UI works in scaled GUI units with the origin at the top left. This translates between
 * the two and intersects nested regions, so a scroll box inside a scroll box clips correctly.
 */
public final class Scissor {
	private static final Deque<Rect> STACK = new ArrayDeque<>();

	private Scissor() {
	}

	public static void push(float x, float y, float width, float height) {
		Rect requested = new Rect(x, y, x + width, y + height);
		Rect effective = STACK.isEmpty() ? requested : requested.intersect(STACK.peek());

		STACK.push(effective);
		apply(effective);
	}

	public static void pop() {
		if (STACK.isEmpty()) {
			throw new IllegalStateException("Scissor.pop() without a matching push()");
		}

		STACK.pop();

		if (STACK.isEmpty()) {
			GL11.glDisable(GL11.GL_SCISSOR_TEST);
		} else {
			apply(STACK.peek());
		}
	}

	/**
	 * Whether a point in GUI space is inside the current clip region. Widgets consult this
	 * before claiming a click, so input matches what is actually visible.
	 */
	public static boolean contains(float x, float y) {
		if (STACK.isEmpty()) return true;

		Rect top = STACK.peek();

		return x >= top.left && x < top.right && y >= top.top && y < top.bottom;
	}

	/**
	 * Drops any leftover regions. Called when a screen closes so a render that threw partway
	 * through cannot leave the whole game clipped.
	 */
	public static void reset() {
		STACK.clear();
		GL11.glDisable(GL11.GL_SCISSOR_TEST);
	}

	private static void apply(Rect rect) {
		Minecraft minecraft = Minecraft.getMinecraft();
		ScaledResolution resolution = new ScaledResolution(minecraft);
		int scale = resolution.getScaleFactor();

		int pixelWidth = Math.max(0, Math.round((rect.right - rect.left) * scale));
		int pixelHeight = Math.max(0, Math.round((rect.bottom - rect.top) * scale));
		int pixelX = Math.round(rect.left * scale);
		// Flip the origin: GL measures Y up from the bottom of the framebuffer.
		int pixelY = minecraft.displayHeight - Math.round(rect.bottom * scale);

		GL11.glEnable(GL11.GL_SCISSOR_TEST);
		GL11.glScissor(pixelX, pixelY, pixelWidth, pixelHeight);
	}

	private static final class Rect {
		final float left;
		final float top;
		final float right;
		final float bottom;

		Rect(float left, float top, float right, float bottom) {
			this.left = left;
			this.top = top;
			this.right = right;
			this.bottom = bottom;
		}

		Rect intersect(Rect other) {
			float newLeft = Math.max(this.left, other.left);
			float newTop = Math.max(this.top, other.top);
			// A fully disjoint intersection collapses to zero area rather than going negative.
			float newRight = Math.max(newLeft, Math.min(this.right, other.right));
			float newBottom = Math.max(newTop, Math.min(this.bottom, other.bottom));

			return new Rect(newLeft, newTop, newRight, newBottom);
		}
	}
}
