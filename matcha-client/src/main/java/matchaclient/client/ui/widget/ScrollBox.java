package matchaclient.client.ui.widget;

import java.util.List;

import matchaclient.client.render.Draw;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.ui.Theme;
import matchaclient.client.ui.core.Element;
import matchaclient.client.ui.core.Rect;
import matchaclient.client.ui.core.Style;
import matchaclient.client.ui.layout.FlexLayout;
import lombok.Getter;
import lombok.Setter;

/**
 * A vertically scrolling container.
 *
 * <p>Children are laid out at their natural height and the whole content is translated by an
 * eased scroll offset, so a notch of the wheel glides rather than jumping. The scrollbar
 * fades in while scrolling or hovering and fades back out when idle.
 */
public class ScrollBox extends Element {
	private static final float SCROLL_STEP = 16f;
	private static final float SCROLLBAR_WIDTH = 2.5f;
	private static final float SCROLLBAR_INSET = 2f;

	/** How quickly the rendered offset closes on the target, per frame at 60fps. */
	private static final float SMOOTHING = 0.35f;

	@Getter private float scrollTarget;
	@Getter private float scrollOffset;

	@Getter @Setter private boolean showScrollbar = true;

	/** Content height from the last layout, used to bound scrolling. */
	private float contentHeight;

	/** Offset the last layout ran at, for detecting that the content is mid-scroll. */
	private float lastLaidOutOffset;

	private long lastScrollMillis;

	/** Wall clock at the previous tick, for frame-rate independent smoothing. */
	private long lastTickMillis;

	public ScrollBox() {
		setLayout(FlexLayout.column().gap(Theme.GAP));
		getStyle().overflow(Style.Overflow.HIDDEN);
	}

	public ScrollBox(float gap) {
		setLayout(FlexLayout.column().gap(gap));
		getStyle().overflow(Style.Overflow.HIDDEN);
	}

	/**
	 * How far the content can scroll.
	 *
	 * <p>Measured against the target bounds rather than the animated ones: the animated height
	 * changes every frame while a bounds transition plays, which would make the scroll limit
	 * drift and clamp the offset to a moving target -- the content visibly jitters and resizes
	 * as you scroll.
	 */
	private float maxScroll() {
		float viewportHeight = getTargetBounds().getHeight() - getStyle().currentPadding().getVertical();

		return Math.max(0f, this.contentHeight - viewportHeight);
	}

	@Override
	public void layout(Rect newBounds) {
		setBounds(newBounds);

		if (!getStyle().isVisible()) return;

		Rect contentBox = newBounds.deflate(getStyle().currentPadding());
		List<Element> flowChildren = layoutChildren();

		if (getLayout() != null && !flowChildren.isEmpty()) {
			// Measure at the natural height so children are never squeezed to fit the viewport.
			float[] measured = getLayout().measure(flowChildren, contentBox.getWidth(), -1f);
			this.contentHeight = measured[1];

			// Clamp before arranging so a shrinking list cannot leave us scrolled past the end.
			float limit = maxScroll();

			if (this.scrollTarget > limit) this.scrollTarget = limit;
			if (this.scrollOffset > limit) this.scrollOffset = limit;

			Rect scrolled = new Rect(contentBox.getX(), contentBox.getY() - this.scrollOffset,
					contentBox.getWidth(), Math.max(contentBox.getHeight(), this.contentHeight));

			// While the offset is moving, children must track it exactly. Animated children
			// would otherwise have their transitions retargeted every frame and visibly lag
			// behind the scroll -- so their movement is snapped for the duration.
			if (Math.abs(this.scrollOffset - this.lastLaidOutOffset) > 0.001f) {
				for (Element child : flowChildren) {
					child.snapNextLayout();
				}
			}

			this.lastLaidOutOffset = this.scrollOffset;

			getLayout().arrange(flowChildren, scrolled);
		} else {
			this.contentHeight = 0f;
		}

		for (Element child : getChildren()) {
			if (child.getStyle().getPosition() == Style.Position.ABSOLUTE && child.getStyle().isVisible()) {
				child.layout(contentBox);
			}
		}
	}

	@Override
	protected boolean handleScroll(int delta) {
		float limit = maxScroll();

		if (limit <= 0f) return false;

		this.scrollTarget = clamp(this.scrollTarget - delta * SCROLL_STEP, 0f, limit);
		this.lastScrollMillis = System.currentTimeMillis();

		return true;
	}

	@Override
	public void tick() {
		float limit = maxScroll();
		this.scrollTarget = clamp(this.scrollTarget, 0f, limit);

		float difference = this.scrollTarget - this.scrollOffset;

		if (Math.abs(difference) < 0.05f) {
			this.scrollOffset = this.scrollTarget;
		} else {
			// Frame-rate independent easing: at 60fps this matches the old fixed step, but a
			// faster or slower frame covers a proportionate amount of the remaining distance.
			long now = System.currentTimeMillis();
			float deltaSeconds = this.lastTickMillis == 0L
					? 1f / 60f
					: Math.min(0.1f, (now - this.lastTickMillis) / 1000f);

			this.lastTickMillis = now;

			float factor = 1f - (float) Math.pow(1f - SMOOTHING, deltaSeconds * 60f);
			this.scrollOffset += difference * factor;
		}

		super.tick();
	}

	/**
	 * True while the offset is still catching up, so the screen keeps re-laying-out until the
	 * scroll settles. Without this the box would move one frame per wheel notch and stop.
	 */
	@Override
	public boolean isAnimating() {
		return Math.abs(this.scrollTarget - this.scrollOffset) > 0.05f || super.isAnimating();
	}

	@Override
	protected void renderForeground(float mouseX, float mouseY, float partialTicks, float opacity) {
		if (!this.showScrollbar) return;

		float limit = maxScroll();

		if (limit <= 0f) return;

		// Visible while scrolling or hovering, then fading away.
		long sinceScroll = System.currentTimeMillis() - this.lastScrollMillis;
		float activity = sinceScroll < 700L ? 1f : Math.max(0f, 1f - (sinceScroll - 700L) / 400f);
		float visibility = Math.max(isHovered() ? 0.55f : 0f, activity);

		if (visibility <= 0.01f) return;

		Rect bounds = getBounds();
		float trackHeight = bounds.getHeight() - SCROLLBAR_INSET * 2f;

		if (trackHeight <= 0f) return;

		float viewportRatio = this.contentHeight <= 0f
				? 1f
				: (bounds.getHeight() - getStyle().currentPadding().getVertical()) / this.contentHeight;
		float thumbHeight = Math.max(14f, trackHeight * Math.min(1f, viewportRatio));
		float progress = limit <= 0f ? 0f : this.scrollOffset / limit;
		float thumbY = bounds.getY() + SCROLLBAR_INSET + (trackHeight - thumbHeight) * progress;
		float thumbX = bounds.getRight() - SCROLLBAR_WIDTH - SCROLLBAR_INSET;

		Draw.roundedRect(thumbX, bounds.getY() + SCROLLBAR_INSET, SCROLLBAR_WIDTH, trackHeight,
				SCROLLBAR_WIDTH / 2f, MatchaColor.rgba(255, 255, 255, 18).scaleAlpha(opacity * visibility));

		Draw.roundedRect(thumbX, thumbY, SCROLLBAR_WIDTH, thumbHeight,
				SCROLLBAR_WIDTH / 2f, Theme.MATCHA.scaleAlpha(opacity * visibility));
	}

	/** Scrolls back to the start, used when the contents are replaced. */
	public void resetScroll() {
		this.scrollTarget = 0f;
		this.scrollOffset = 0f;
	}

	@Override
	public boolean mouseClicked(float mouseX, float mouseY, int button) {
		// A child scrolled out of view still has bounds that may contain the cursor. Rejecting
		// the click at the viewport edge is enough, since Element only descends into children
		// whose bounds contain the point and those are all inside this box.
		if (!getBounds().contains(mouseX, mouseY)) return false;

		return super.mouseClicked(mouseX, mouseY, button);
	}

	private static float clamp(float value, float min, float max) {
		if (value < min) return min;
		if (value > max) return max;

		return value;
	}
}
