package matchaclient.client.ui.widget;

import java.util.function.Supplier;

import matchaclient.client.render.Draw;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.ui.Theme;
import matchaclient.client.ui.anim.AnimatedValue;
import matchaclient.client.ui.anim.Interpolator;
import matchaclient.client.ui.core.Element;
import lombok.Setter;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/**
 * A square image, such as a server icon or a public server's logo.
 *
 * <p>The texture is resolved lazily through a supplier rather than fixed at construction, since
 * both saved-server icons and downloaded logos become available only after some asynchronous
 * work finishes; the supplier is polled every frame until it returns something. A rounded plate
 * is drawn underneath so a missing or still-loading image still reads as a slot in the list.
 *
 * <p>The first frame a texture resolves, it fades in from the placeholder rather than popping in
 * instantly -- a ping response can land at any moment while the row is already on screen, and an
 * instant swap reads as a flicker, especially with several rows resolving a fraction of a second
 * apart on the public server browser.
 */
public class Icon extends Element {
	private final Supplier<ResourceLocation> textureSupplier;

	@Setter private float cornerRadius = Theme.RADIUS_SMALL;

	/** Null until a texture first resolves; drives the fade-in for exactly that transition. */
	private AnimatedValue<Float> imageOpacity;

	public Icon(Supplier<ResourceLocation> textureSupplier) {
		this.textureSupplier = textureSupplier;

		getStyle().size(32f, 32f);
	}

	@Override
	protected float[] measureContent(float availableWidth, float availableHeight) {
		return new float[] {32f, 32f};
	}

	@Override
	protected void renderContent(float mouseX, float mouseY, float partialTicks, float opacity) {
		float x = getBounds().getX();
		float y = getBounds().getY();
		float width = getBounds().getWidth();
		float height = getBounds().getHeight();

		ResourceLocation texture = this.textureSupplier == null ? null : this.textureSupplier.get();

		if (texture == null) {
			Draw.roundedRect(x, y, width, height, this.cornerRadius,
					MatchaColor.rgba(255, 255, 255, 22).scaleAlpha(opacity));

			return;
		}

		if (this.imageOpacity == null) {
			this.imageOpacity = new AnimatedValue<>(0f, Interpolator.FLOAT, Theme.FADE);
			this.imageOpacity.set(1f);
		}

		float imageAlpha = this.imageOpacity.get() * opacity;

		// The placeholder plate shows through as the image fades in, rather than a hard cut from
		// one to the other.
		if (imageAlpha < 0.999f) {
			Draw.roundedRect(x, y, width, height, this.cornerRadius,
					MatchaColor.rgba(255, 255, 255, 22).scaleAlpha(opacity));
		}

		Minecraft.getMinecraft().getTextureManager().bindTexture(texture);

		GlStateManager.enableBlend();
		GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
		GlStateManager.color(1f, 1f, 1f, imageAlpha);

		Tessellator tessellator = Tessellator.getInstance();
		WorldRenderer renderer = tessellator.getWorldRenderer();

		renderer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
		renderer.pos(x, y + height, 0d).tex(0d, 1d).endVertex();
		renderer.pos(x + width, y + height, 0d).tex(1d, 1d).endVertex();
		renderer.pos(x + width, y, 0d).tex(1d, 0d).endVertex();
		renderer.pos(x, y, 0d).tex(0d, 0d).endVertex();
		tessellator.draw();

		GlStateManager.disableBlend();
		GlStateManager.color(1f, 1f, 1f, 1f);
	}

	@Override
	public boolean isAnimating() {
		return (this.imageOpacity != null && this.imageOpacity.isAnimating()) || super.isAnimating();
	}
}
