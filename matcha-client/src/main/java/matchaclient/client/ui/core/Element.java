package matchaclient.client.ui.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

import matchaclient.client.render.Draw;
import matchaclient.client.render.Gradient;
import matchaclient.client.render.MatchaColor;
import matchaclient.client.render.Scissor;
import matchaclient.client.ui.anim.AnimatedValue;
import matchaclient.client.ui.anim.Interpolator;
import matchaclient.client.ui.anim.Transition;
import lombok.Getter;
import lombok.Setter;

/**
 * A node in the UI tree.
 *
 * <p>An element owns a {@link Style}, a list of children and an optional {@link Layout}.
 * Rendering is a depth-first walk: each element paints its own background and border, then
 * its children, clipping them first when overflow is hidden.
 *
 * <p>Input is dispatched top-down and consumed by the first element that handles it, walking
 * children in reverse paint order so the visually topmost element wins.
 */
public class Element {
	@Getter private final List<Element> children = new ArrayList<>();
	@Getter private final Style style = new Style();

	@Getter @Setter private Element parent;
	@Getter @Setter private Layout layout;

	/**
	 * Where the layout pass most recently placed this element. Rendering and hit testing use
	 * {@link #getBounds()}, which may lag behind while a bounds transition plays.
	 */
	@Getter private Rect targetBounds = Rect.EMPTY;

	/**
	 * Optional easing of position and size. When set, {@link #getBounds()} interpolates
	 * towards {@link #targetBounds} so an element glides to a new spot rather than jumping --
	 * useful for reflowing lists and panes that slide in.
	 */
	private AnimatedValue<Float> animatedX;
	private AnimatedValue<Float> animatedY;
	private AnimatedValue<Float> animatedWidth;
	private AnimatedValue<Float> animatedHeight;

	/** True once a layout has run, so the first placement is never animated from the origin. */
	private boolean placed;

	/** Set to make the next placement snap instead of easing; see {@link #snapNextLayout()}. */
	private boolean snapNextLayout;

	/** Vertical distance a newly placed element slides in from; see {@link #enterFrom}. */
	private float entryOffsetY;

	/**
	 * When {@link #enterFrom} was called, so the entry's delay can be measured from then rather
	 * than from the first layout. Zero when no entry is pending.
	 */
	private long entryStartMillis;

	/**
	 * The Y transition as configured, held while the entry runs with a shortened delay so it can
	 * be put back afterwards.
	 */
	private Transition pendingEntryTransition;

	/** Flex child properties, read by {@link matchaclient.client.ui.layout.FlexLayout}. */
	@Getter @Setter private float flexGrow;
	@Getter @Setter private float flexShrink = 1f;
	@Getter @Setter private Size flexBasis;

	/** Grid child properties, read by {@link matchaclient.client.ui.layout.GridLayout}. */
	@Getter @Setter private int columnSpan = 1;
	@Getter @Setter private int rowSpan = 1;

	@Getter @Setter private boolean hovered;
	@Getter @Setter private boolean enabled = true;

	/** True between press and release, for the pressed-state background. */
	@Getter private boolean pressed;

	/**
	 * The screen's focus manager, inherited from the parent when this element is added.
	 *
	 * <p>Held rather than passed so a widget can ask whether it is focused, and take focus when
	 * clicked, without every call site threading the manager through.
	 */
	private FocusManager focusManager;

	/** Whether this element takes keyboard focus. Interactive widgets override to true. */
	@Getter @Setter private boolean focusable;

	/**
	 * Draw the shared focus ring when focused. Off for elements that indicate focus themselves,
	 * such as a text field showing a caret in addition to the ring.
	 */
	@Getter @Setter private boolean focusRing = true;

	/** Opaque tag so callers can associate a domain object with a node. */
	@Getter @Setter private Object userData;

	private Consumer<Element> clickHandler;

	// --- Bounds ----------------------------------------------------------------------

	/**
	 * The element's border box for this frame. Equal to {@link #getTargetBounds()} unless a
	 * bounds transition is configured and still playing.
	 */
	public Rect getBounds() {
		if (this.animatedX == null) return this.targetBounds;

		return new Rect(this.animatedX.get(), this.animatedY.get(),
				this.animatedWidth.get(), this.animatedHeight.get());
	}

	/**
	 * Suppresses bounds animation for the next placement, so the element jumps straight to
	 * where it is put.
	 *
	 * <p>Scrolling re-lays-out every frame; without this a container could not move its
	 * animated children in step with the scroll, because each frame would restart their
	 * transitions and leave them lagging behind and visibly stretching.
	 */
	public void snapNextLayout() {
		this.snapNextLayout = true;

		for (Element child : this.children) {
			child.snapNextLayout();
		}
	}

	/**
	 * Places the element. Called by layouts; the animated bounds retarget rather than snap,
	 * except on the very first placement.
	 */
	public void setBounds(Rect newBounds) {
		this.targetBounds = newBounds;

		if (this.animatedX == null) {
			this.placed = true;
			return;
		}

		if (!this.placed || this.snapNextLayout) {
			boolean entering = !this.placed && this.entryOffsetY != 0f;

			this.snapNextLayout = false;
			this.animatedX.snapTo(newBounds.getX());
			this.animatedY.snapTo(newBounds.getY() + (entering ? this.entryOffsetY : 0f));
			this.animatedWidth.snapTo(newBounds.getWidth());
			this.animatedHeight.snapTo(newBounds.getHeight());
			this.placed = true;

			// Snapped to the offset position, then immediately retargeted at the real one, so
			// the element eases the rest of the way rather than appearing there.
			if (entering) {
				// Credit the time between enterFrom and this first placement against the delay, so
				// the travel keeps step with an opacity transition that has been running since
				// enterFrom was called. Without this the slide starts a frame or more late and
				// plays after the fade has already finished.
				creditEntryDelay();

				this.animatedY.set(newBounds.getY());
				this.entryOffsetY = 0f;
				this.entryStartMillis = 0L;
			}

			return;
		}

		this.animatedX.set(newBounds.getX());
		this.animatedY.set(newBounds.getY());
		this.animatedWidth.set(newBounds.getWidth());
		this.animatedHeight.set(newBounds.getHeight());
	}

	/**
	 * Slides the element in from {@code offsetY} above its first placement.
	 *
	 * <p>The first placement normally snaps, so a newly added element would simply appear where
	 * it belongs. This gives it somewhere to travel from, which is what makes an element
	 * appearing in a list read as movement rather than a pop.
	 *
	 * <p>The travel is timed from when the element is first laid out, not from when this is
	 * called. Those are different moments -- the tree is built, then measured and placed on the
	 * next frame -- and any opacity transition set alongside this one starts ticking immediately.
	 * Left unsynchronised the fade would run to completion while the element was still waiting
	 * for its first placement, and the slide would only begin afterwards, reading as two separate
	 * stages instead of one entry.
	 */
	public Element enterFrom(float offsetY, Transition transition) {
		animateBounds(transition);

		this.entryOffsetY = offsetY;
		this.entryStartMillis = System.currentTimeMillis();

		return this;
	}

	public Element animateBounds(Transition transition) {
		Rect start = this.targetBounds;

		this.animatedX = new AnimatedValue<>(start.getX(), Interpolator.FLOAT, transition);
		this.animatedY = new AnimatedValue<>(start.getY(), Interpolator.FLOAT, transition);
		this.animatedWidth = new AnimatedValue<>(start.getWidth(), Interpolator.FLOAT, transition);
		this.animatedHeight = new AnimatedValue<>(start.getHeight(), Interpolator.FLOAT, transition);

		return this;
	}

	/**
	 * Shortens the entry's delay by however long the element waited to be laid out.
	 *
	 * <p>Only the Y transition is adjusted -- it is the one the entry offset moves -- and only for
	 * this entry: the value is restored once the slide is retargeted, so later moves of the same
	 * element use the delay as configured.
	 */
	private void creditEntryDelay() {
		if (this.entryStartMillis <= 0L) return;

		Transition transition = this.animatedY.getTransition();
		long waited = System.currentTimeMillis() - this.entryStartMillis;
		long remaining = Math.max(0L, transition.getDelayMillis() - waited);

		this.animatedY.setTransition(transition.withDelay(remaining));

		// Restored after the retarget below, so this only affects the entry itself.
		this.pendingEntryTransition = transition;
	}

	/** Whether a bounds transition is currently in flight. */
	private boolean isBoundsAnimating() {
		if (this.animatedX == null) return false;

		boolean animating = this.animatedX.isAnimating() || this.animatedY.isAnimating()
				|| this.animatedWidth.isAnimating() || this.animatedHeight.isAnimating();

		// The entry has finished travelling, so put back the delay it was configured with; any
		// later move of this element should honour it in full.
		if (!animating && this.pendingEntryTransition != null) {
			this.animatedY.setTransition(this.pendingEntryTransition);
			this.pendingEntryTransition = null;
		}

		return animating;
	}

	// --- Focus -----------------------------------------------------------------------

	/** Installs the focus manager on this subtree's root. Called once by the hosting screen. */
	public void setFocusManager(FocusManager manager) {
		this.focusManager = manager;
	}

	/**
	 * The focus manager for this element, found by walking up to the root.
	 *
	 * <p>Resolved on demand rather than pushed down when children are added, because widgets are
	 * routinely constructed and configured before being attached to a rooted tree.
	 */
	public FocusManager getFocusManager() {
		for (Element cursor = this; cursor != null; cursor = cursor.parent) {
			if (cursor.focusManager != null) return cursor.focusManager;
		}

		return null;
	}

	public boolean isFocused() {
		FocusManager manager = getFocusManager();

		return manager != null && manager.isFocused(this);
	}

	/** Takes keyboard focus, if this element accepts it and is attached to a screen. */
	public void requestFocus() {
		if (!this.focusable || !this.enabled) return;

		FocusManager manager = getFocusManager();

		if (manager != null) {
			manager.focus(this);
		}
	}

	/** Notified when focus arrives or leaves. Widgets override to reset carets and the like. */
	protected void onFocusChanged(boolean gained) {
	}

	/** Paints the shared focus ring just outside the element's border box. */
	private void renderFocusRing(float opacity) {
		if (!this.focusRing || !isFocused()) return;

		Rect box = getBounds();
		float inset = -1.5f;
		float radius = this.style.currentCornerRadius();

		Draw.outlineRoundedRect(box.getX() + inset, box.getY() + inset,
				box.getWidth() - inset * 2f, box.getHeight() - inset * 2f,
				radius <= 0f ? 0f : radius + 1.5f, 1f,
				matchaclient.client.ui.Theme.MATCHA_BRIGHT.scaleAlpha(opacity));
	}

	// --- Tree ------------------------------------------------------------------------

	public Element add(Element child) {
		child.setParent(this);
		this.children.add(child);

		return this;
	}

	public Element addAll(Element... newChildren) {
		for (Element child : newChildren) {
			add(child);
		}

		return this;
	}

	public void remove(Element child) {
		if (this.children.remove(child)) {
			releaseFocus(child);
			child.setParent(null);
		}
	}

	public void clearChildren() {
		for (Element child : this.children) {
			releaseFocus(child);
			child.setParent(null);
		}

		this.children.clear();
	}

	/**
	 * Drops focus held anywhere inside a subtree that is being detached, so the manager cannot
	 * be left pointing at a widget that is no longer in the tree.
	 */
	private void releaseFocus(Element child) {
		FocusManager manager = getFocusManager();

		if (manager != null) {
			manager.clearIfWithin(child);
		}
	}

	public Element withLayout(Layout newLayout) {
		this.layout = newLayout;
		return this;
	}

	public Element onClick(Consumer<Element> handler) {
		this.clickHandler = handler;
		return this;
	}

	/** Applies a style block inline, keeping construction expressions readable. */
	public Element styled(Consumer<Style> block) {
		block.accept(this.style);
		return this;
	}

	// --- Measurement -----------------------------------------------------------------

	/**
	 * The element's preferred size including its own padding and border, but excluding margin.
	 * Definite sizes win; otherwise the content decides.
	 */
	public float[] measure(float availableWidth, float availableHeight) {
		if (!this.style.isVisible()) return new float[] {0f, 0f};

		Insets padding = this.style.currentPadding();

		float contentWidth = Math.max(0f, availableWidth - padding.getHorizontal());
		float contentHeight = Math.max(0f, availableHeight - padding.getVertical());

		float[] intrinsic = measureContent(contentWidth, contentHeight);

		float resolvedWidth = resolveAxis(this.style.getWidth(), this.style.getAnimatedWidth(),
				availableWidth, intrinsic[0] + padding.getHorizontal());
		float resolvedHeight = resolveAxis(this.style.getHeight(), this.style.getAnimatedHeight(),
				availableHeight, intrinsic[1] + padding.getVertical());

		resolvedWidth = clampAxis(resolvedWidth, this.style.getMinWidth(), this.style.getMaxWidth(), availableWidth);
		resolvedHeight = clampAxis(resolvedHeight, this.style.getMinHeight(), this.style.getMaxHeight(), availableHeight);

		return new float[] {resolvedWidth, resolvedHeight};
	}

	/**
	 * Intrinsic content size, excluding this element's own padding. Subclasses that draw their
	 * own content (text, for instance) override this.
	 */
	protected float[] measureContent(float availableWidth, float availableHeight) {
		if (this.layout == null || this.children.isEmpty()) return new float[] {0f, 0f};

		return this.layout.measure(layoutChildren(), availableWidth, availableHeight);
	}

	private float resolveAxis(Size size, matchaclient.client.ui.anim.AnimatedValue<Float> animated,
							  float available, float intrinsic) {
		// An animated pixel size takes precedence, which is how open/close transitions work.
		if (animated != null) return animated.get();

		if (size == null) return intrinsic;

		switch (size.getMode()) {
			case PIXELS:
				return size.getValue();
			case PERCENT:
				return available < 0f ? intrinsic : available * size.getValue();
			case GROW:
				// Resolved by the parent flex pass; fall back to intrinsic when measured alone.
				return available < 0f ? intrinsic : available;
			default:
				return intrinsic;
		}
	}

	private float clampAxis(float value, Size min, Size max, float available) {
		float result = value;

		if (min != null) {
			result = Math.max(result, min.resolve(available, 0f));
		}

		if (max != null) {
			result = Math.min(result, max.resolve(available, Float.MAX_VALUE));
		}

		return Math.max(0f, result);
	}

	// --- Layout ----------------------------------------------------------------------

	/**
	 * Assigns this element's bounds and lays out its subtree. Absolutely positioned children
	 * are placed against the content box separately from the flow children.
	 */
	public void layout(Rect newBounds) {
		setBounds(newBounds);

		if (!this.style.isVisible()) return;

		// Children are arranged against the animated box, so a subtree slides along with its
		// parent instead of snapping ahead of it.
		Rect contentBox = getBounds().deflate(this.style.currentPadding());

		if (this.layout != null) {
			List<Element> flowChildren = layoutChildren();

			if (!flowChildren.isEmpty()) {
				this.layout.arrange(flowChildren, contentBox);
			}
		}

		for (Element child : this.children) {
			if (child.getStyle().getPosition() == Style.Position.ABSOLUTE && child.getStyle().isVisible()) {
				child.layout(resolveAbsoluteBounds(child, contentBox));
			}
		}
	}

	/** Children that participate in normal flow, i.e. everything not absolutely positioned. */
	protected List<Element> layoutChildren() {
		List<Element> flow = new ArrayList<>(this.children.size());

		for (Element child : this.children) {
			if (child.getStyle().isVisible() && child.getStyle().getPosition() != Style.Position.ABSOLUTE) {
				flow.add(child);
			}
		}

		return flow;
	}

	/**
	 * Resolves an absolutely positioned child. Opposing offsets both set means the child is
	 * stretched between them; a single offset anchors it to that edge at its measured size.
	 */
	private Rect resolveAbsoluteBounds(Element child, Rect contentBox) {
		Style childStyle = child.getStyle();

		float[] measured = child.measure(contentBox.getWidth(), contentBox.getHeight());
		float width = measured[0];
		float height = measured[1];

		Float left = childStyle.getLeft();
		Float right = childStyle.getRight();
		Float top = childStyle.getTop();
		Float bottom = childStyle.getBottom();

		float x;

		if (left != null && right != null) {
			x = contentBox.getX() + left;
			width = Math.max(0f, contentBox.getWidth() - left - right);
		} else if (right != null) {
			x = contentBox.getRight() - right - width;
		} else {
			x = contentBox.getX() + (left == null ? 0f : left);
		}

		float y;

		if (top != null && bottom != null) {
			y = contentBox.getY() + top;
			height = Math.max(0f, contentBox.getHeight() - top - bottom);
		} else if (bottom != null) {
			y = contentBox.getBottom() - bottom - height;
		} else {
			y = contentBox.getY() + (top == null ? 0f : top);
		}

		return new Rect(x, y, width, height);
	}

	// --- Rendering -------------------------------------------------------------------

	/**
	 * Paints this element and its subtree.
	 *
	 * @param inheritedOpacity opacity accumulated from ancestors, multiplied into this element's own
	 */
	public void render(float mouseX, float mouseY, float partialTicks, float inheritedOpacity) {
		if (!this.style.isVisible()) return;

		float opacity = inheritedOpacity * this.style.currentOpacity();

		if (opacity <= 0.001f) return;

		Rect box = getBounds();

		this.hovered = box.contains(mouseX, mouseY) && Scissor.contains(mouseX, mouseY);

		applyInteractionColors();

		renderBackground(opacity);
		renderContent(mouseX, mouseY, partialTicks, opacity);

		boolean clipping = this.style.getOverflow() == Style.Overflow.HIDDEN;

		if (clipping) {
			Scissor.push(box.getX(), box.getY(), box.getWidth(), box.getHeight());
		}

		for (Element child : paintOrder()) {
			child.render(mouseX, mouseY, partialTicks, opacity);
		}

		if (clipping) {
			Scissor.pop();
		}

		renderForeground(mouseX, mouseY, partialTicks, opacity);

		// Above the children and outside any clip this element pushed, so the ring is never
		// cut off by its own overflow or painted over by a child's background.
		renderFocusRing(opacity);
	}

	/**
	 * Points the animated background and border at whichever state colour applies now.
	 *
	 * <p>Retargeting an animated value that is already heading there is a no-op, so this runs
	 * every frame without restarting anything; the easing configured on the style is what makes
	 * the change glide rather than snap.
	 */
	private void applyInteractionColors() {
		boolean interactive = this.enabled
				&& (this.style.getHoverBackground() != null
				|| this.style.getPressedBackground() != null
				|| this.style.getHoverBorderColor() != null);

		if (!interactive) return;

		MatchaColor background = this.style.getRestingBackground();

		if (this.pressed && this.style.getPressedBackground() != null) {
			background = this.style.getPressedBackground();
		} else if (this.hovered && this.style.getHoverBackground() != null) {
			background = this.style.getHoverBackground();
		}

		this.style.getBackgroundColor().set(background);

		if (this.style.getHoverBorderColor() != null) {
			this.style.getBorderColor().set(this.hovered
					? this.style.getHoverBorderColor()
					: this.style.getRestingBorderColor());
		}
	}

	protected void renderBackground(float opacity) {
		Rect box = getBounds();
		float radius = this.style.currentCornerRadius();
		Gradient gradient = this.style.getBackgroundGradient();

		float[] radii = this.style.getCornerRadii();

		if (gradient != null) {
			Gradient faded = gradient.scaleAlpha(opacity);

			if (radii == null) {
				Draw.roundedGradientRect(box.getX(), box.getY(),
						box.getWidth(), box.getHeight(), radius, faded);
			} else {
				Draw.roundedGradientRect(box.getX(), box.getY(), box.getWidth(), box.getHeight(),
						radii[0], radii[1], radii[2], radii[3], faded);
			}
		} else {
			MatchaColor background = this.style.getBackgroundColor().get();

			if (background.alpha > 0f) {
				MatchaColor faded = background.scaleAlpha(opacity);

				if (radii == null) {
					Draw.roundedRect(box.getX(), box.getY(),
							box.getWidth(), box.getHeight(), radius, faded);
				} else {
					Draw.roundedRect(box.getX(), box.getY(), box.getWidth(), box.getHeight(),
							radii[0], radii[1], radii[2], radii[3], faded);
				}
			}
		}

		float borderWidth = this.style.getBorderWidth().get();

		if (borderWidth > 0f) {
			Draw.outlineRoundedRect(box.getX(), box.getY(),
					box.getWidth(), box.getHeight(), radius, borderWidth,
					this.style.getBorderColor().get().scaleAlpha(opacity));
		}
	}

	/** Element-specific painting, drawn beneath the children. */
	protected void renderContent(float mouseX, float mouseY, float partialTicks, float opacity) {
	}

	/** Painting that must sit above the children, such as a scrollbar. */
	protected void renderForeground(float mouseX, float mouseY, float partialTicks, float opacity) {
	}

	/** Children sorted by z-index, stable within equal values. */
	private List<Element> paintOrder() {
		boolean needsSort = false;

		for (Element child : this.children) {
			if (child.getStyle().getZIndex() != 0) {
				needsSort = true;
				break;
			}
		}

		if (!needsSort) return this.children;

		List<Element> sorted = new ArrayList<>(this.children);
		sorted.sort(Comparator.comparingInt(child -> child.getStyle().getZIndex()));

		return sorted;
	}

	// --- Input -----------------------------------------------------------------------

	/**
	 * Offers a click to this subtree. Children are tried first, topmost first, so an element
	 * never steals input from something drawn over it.
	 *
	 * @return true when the event was consumed
	 */
	public boolean mouseClicked(float mouseX, float mouseY, int button) {
		if (!this.style.isVisible() || !this.enabled) return false;
		if (!getBounds().contains(mouseX, mouseY)) return false;

		List<Element> reversed = new ArrayList<>(paintOrder());
		Collections.reverse(reversed);

		for (Element child : reversed) {
			if (child.mouseClicked(mouseX, mouseY, button)) return true;
		}

		boolean consumed = handleClick(mouseX, mouseY, button);

		if (consumed) {
			this.pressed = true;

			// Clicking a control focuses it, so the keyboard picks up where the mouse left off.
			if (this.focusable) {
				requestFocus();
			}
		}

		return consumed;
	}

	protected boolean handleClick(float mouseX, float mouseY, int button) {
		if (this.clickHandler != null && button == 0) {
			this.clickHandler.accept(this);
			return true;
		}

		return false;
	}

	public void mouseReleased(float mouseX, float mouseY, int button) {
		this.pressed = false;

		for (Element child : this.children) {
			child.mouseReleased(mouseX, mouseY, button);
		}
	}

	public void mouseDragged(float mouseX, float mouseY, int button) {
		for (Element child : this.children) {
			child.mouseDragged(mouseX, mouseY, button);
		}
	}

	/**
	 * Offers a scroll notch to this subtree.
	 *
	 * @param delta positive when scrolling up
	 * @return true when the event was consumed
	 */
	public boolean mouseScrolled(float mouseX, float mouseY, int delta) {
		if (!this.style.isVisible()) return false;
		if (!getBounds().contains(mouseX, mouseY)) return false;

		List<Element> reversed = new ArrayList<>(paintOrder());
		Collections.reverse(reversed);

		for (Element child : reversed) {
			if (child.mouseScrolled(mouseX, mouseY, delta)) return true;
		}

		return handleScroll(delta);
	}

	protected boolean handleScroll(int delta) {
		return false;
	}

	/**
	 * Offers a key to this subtree.
	 *
	 * <p>The focused element gets it first and in isolation; only when nothing is focused does
	 * the key walk the tree. Without that, an unfocused widget could swallow keys meant for the
	 * focused one purely because it sits earlier in the child list.
	 */
	public boolean keyTyped(char typedChar, int keyCode) {
		FocusManager manager = getFocusManager();

		if (manager != null && manager.getFocused() != null) {
			return manager.getFocused().handleKey(typedChar, keyCode);
		}

		for (Element child : this.children) {
			if (child.keyTyped(typedChar, keyCode)) return true;
		}

		return false;
	}

	/** Key handling for the focused element. Interactive widgets override this. */
	protected boolean handleKey(char typedChar, int keyCode) {
		return false;
	}

	/** Per-frame hook for elements that need to advance their own state. */
	public void tick() {
		for (Element child : this.children) {
			child.tick();
		}
	}

	/** True when this element or anything below it is mid-animation. */
	public boolean isAnimating() {
		if (this.style.isAnimating() || isBoundsAnimating()) return true;

		for (Element child : this.children) {
			if (child.isAnimating()) return true;
		}

		return false;
	}
}
