package matchaclient.client.ui.widget;

import java.util.function.Supplier;

import matchaclient.client.render.Draw;
import matchaclient.client.render.Gradient;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.ui.Theme;
import matchaclient.client.ui.core.Element;

/** A filled progress bar tracking a live {@code [0, 1]} value, eased so it never jumps. */
public class LoadingBar extends Element {
	private static final float HEIGHT = 4f;

	private final Supplier<Float> progressSupplier;

	/** Eased towards the reported progress each frame, so the fill glides between coarse steps. */
	private float displayedProgress;

	public LoadingBar(Supplier<Float> progressSupplier) {
		this.progressSupplier = progressSupplier;

		getStyle().height(HEIGHT).cornerRadius(HEIGHT / 2f);
	}

	@Override
	protected float[] measureContent(float availableWidth, float availableHeight) {
		return new float[] {availableWidth < 0f ? 200f : availableWidth, HEIGHT};
	}

	@Override
	protected void renderContent(float mouseX, float mouseY, float partialTicks, float opacity) {
		float target = Math.max(0f, Math.min(1f, this.progressSupplier.get()));

		this.displayedProgress += (target - this.displayedProgress) * 0.12f;

		float x = getBounds().getX();
		float y = getBounds().getY();
		float width = getBounds().getWidth();
		float height = getBounds().getHeight();
		float radius = height / 2f;

		Draw.roundedRect(x, y, width, height, radius, MatchaColor.rgba(255, 255, 255, 26).scaleAlpha(opacity));

		float filled = width * this.displayedProgress;

		if (filled <= 0f) return;

		// Below twice the radius a rounded rect has no straight section left and the end caps
		// overlap into a lozenge; keep the fill square until it is wide enough.
		Draw.roundedGradientRect(x, y, filled, height, filled < height ? 0f : radius,
				Gradient.of(Theme.MATCHA, Theme.MATCHA_BRIGHT, 0f).scaleAlpha(opacity));
	}
}
