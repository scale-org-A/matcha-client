package matchaclient.client.ui.layout;

import java.util.ArrayList;
import java.util.List;

import matchaclient.client.ui.core.Element;
import matchaclient.client.ui.core.Insets;
import matchaclient.client.ui.core.Layout;
import matchaclient.client.ui.core.Rect;
import matchaclient.client.ui.core.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * A single-axis flexbox, following the CSS model closely enough to be predictable.
 *
 * <p>Children are measured along the main axis, then any leftover space is handed to those
 * with a grow factor (or taken back from those that can shrink). The cross axis is sized by
 * {@link #alignItems}. Wrapping splits children into lines that are then stacked.
 */
public final class FlexLayout implements Layout {
	public enum Direction {
		ROW,
		COLUMN
	}

	public enum Justify {
		START,
		CENTER,
		END,
		/** First child at the start, last at the end, equal gaps between. */
		SPACE_BETWEEN,
		/** Equal space around each child, so edge gaps are half the inter-child gaps. */
		SPACE_AROUND,
		/** Equal space between and around every child. */
		SPACE_EVENLY
	}

	public enum Align {
		START,
		CENTER,
		END,
		/** Fill the cross axis of the line. */
		STRETCH
	}

	@Getter @Setter private Direction direction = Direction.ROW;
	@Getter @Setter private Justify justifyContent = Justify.START;
	@Getter @Setter private Align alignItems = Align.START;
	@Getter @Setter private float gap;
	@Getter @Setter private boolean wrap;

	public static FlexLayout row() {
		return new FlexLayout();
	}

	public static FlexLayout column() {
		FlexLayout layout = new FlexLayout();
		layout.direction = Direction.COLUMN;

		return layout;
	}

	public FlexLayout gap(float value) {
		this.gap = value;
		return this;
	}

	public FlexLayout justify(Justify value) {
		this.justifyContent = value;
		return this;
	}

	public FlexLayout align(Align value) {
		this.alignItems = value;
		return this;
	}

	public FlexLayout wrap(boolean value) {
		this.wrap = value;
		return this;
	}

	private boolean isRow() {
		return this.direction == Direction.ROW;
	}

	@Override
	public float[] measure(List<Element> children, float availableWidth, float availableHeight) {
		float mainTotal = 0f;
		float crossMax = 0f;
		int counted = 0;

		for (Element child : children) {
			float[] childSize = measureChild(child, availableWidth, availableHeight);

			Insets margin = child.getStyle().currentMargin();
			float childMain = mainOf(childSize[0], childSize[1]) + mainOf(margin.getHorizontal(), margin.getVertical());
			float childCross = crossOf(childSize[0], childSize[1]) + crossOf(margin.getHorizontal(), margin.getVertical());

			mainTotal += childMain;
			crossMax = Math.max(crossMax, childCross);
			counted++;
		}

		if (counted > 1) {
			mainTotal += this.gap * (counted - 1);
		}

		return isRow() ? new float[] {mainTotal, crossMax} : new float[] {crossMax, mainTotal};
	}

	/**
	 * Measures a child for flex purposes. A grow child contributes only its basis to the
	 * initial total, since its final size comes out of the free-space distribution.
	 */
	private float[] measureChild(Element child, float availableWidth, float availableHeight) {
		float[] measured = child.measure(availableWidth, availableHeight);

		Size basis = child.getFlexBasis();

		if (basis != null && basis.isDefinite()) {
			float basisLength = basis.resolve(isRow() ? availableWidth : availableHeight, 0f);

			if (isRow()) {
				return new float[] {basisLength, measured[1]};
			}

			return new float[] {measured[0], basisLength};
		}

		// A GROW main size has no intrinsic contribution of its own.
		Size mainSize = isRow() ? child.getStyle().getWidth() : child.getStyle().getHeight();

		if (mainSize != null && mainSize.getMode() == Size.Mode.GROW) {
			if (isRow()) {
				return new float[] {0f, measured[1]};
			}

			return new float[] {measured[0], 0f};
		}

		return measured;
	}

	@Override
	public void arrange(List<Element> children, Rect contentBox) {
		float mainExtent = isRow() ? contentBox.getWidth() : contentBox.getHeight();
		float crossExtent = isRow() ? contentBox.getHeight() : contentBox.getWidth();

		List<List<Element>> lines = this.wrap
				? splitIntoLines(children, contentBox, mainExtent)
				: java.util.Collections.singletonList(children);

		float crossCursor = 0f;

		for (List<Element> line : lines) {
			float lineCross = arrangeLine(line, contentBox, mainExtent, crossExtent, crossCursor);
			crossCursor += lineCross + this.gap;
		}
	}

	private List<List<Element>> splitIntoLines(List<Element> children, Rect contentBox, float mainExtent) {
		List<List<Element>> lines = new ArrayList<>();
		List<Element> currentLine = new ArrayList<>();
		float lineMain = 0f;

		for (Element child : children) {
			float[] childSize = measureChild(child, contentBox.getWidth(), contentBox.getHeight());
			Insets margin = child.getStyle().currentMargin();
			float childMain = mainOf(childSize[0], childSize[1]) + mainOf(margin.getHorizontal(), margin.getVertical());

			float projected = currentLine.isEmpty() ? childMain : lineMain + this.gap + childMain;

			if (!currentLine.isEmpty() && projected > mainExtent) {
				lines.add(currentLine);
				currentLine = new ArrayList<>();
				lineMain = childMain;
			} else {
				lineMain = projected;
			}

			currentLine.add(child);
		}

		if (!currentLine.isEmpty()) {
			lines.add(currentLine);
		}

		return lines;
	}

	/**
	 * Places one line of children and returns the cross-axis extent it occupied.
	 */
	private float arrangeLine(List<Element> line, Rect contentBox, float mainExtent, float crossExtent,
							  float crossOffset) {
		int count = line.size();
		if (count == 0) return 0f;

		float[] mainSizes = new float[count];
		float[] crossSizes = new float[count];
		float totalMain = 0f;
		float totalGrow = 0f;
		float totalShrinkWeight = 0f;
		float lineCross = 0f;

		for (int i = 0; i < count; i++) {
			Element child = line.get(i);
			float[] measured = measureChild(child, contentBox.getWidth(), contentBox.getHeight());

			mainSizes[i] = mainOf(measured[0], measured[1]);
			crossSizes[i] = crossOf(measured[0], measured[1]);

			Insets margin = child.getStyle().currentMargin();
			totalMain += mainSizes[i] + mainOf(margin.getHorizontal(), margin.getVertical());

			totalGrow += growFactorOf(child);
			totalShrinkWeight += child.getFlexShrink() * mainSizes[i];
			lineCross = Math.max(lineCross, crossSizes[i] + crossOf(margin.getHorizontal(), margin.getVertical()));
		}

		if (count > 1) {
			totalMain += this.gap * (count - 1);
		}

		float freeSpace = mainExtent - totalMain;

		if (freeSpace > 0f && totalGrow > 0f) {
			for (int i = 0; i < count; i++) {
				float factor = growFactorOf(line.get(i));

				if (factor > 0f) {
					mainSizes[i] += freeSpace * (factor / totalGrow);
				}
			}

			freeSpace = 0f;
		} else if (freeSpace < 0f && totalShrinkWeight > 0f) {
			// Shrink proportionally to each child's size times its shrink factor, so larger
			// items give up more, and clamp at zero rather than going negative.
			float deficit = -freeSpace;

			for (int i = 0; i < count; i++) {
				Element child = line.get(i);
				float weight = child.getFlexShrink() * mainSizes[i];

				if (weight > 0f) {
					mainSizes[i] = Math.max(0f, mainSizes[i] - deficit * (weight / totalShrinkWeight));
				}
			}

			freeSpace = 0f;
		}

		if (this.alignItems == Align.STRETCH) {
			for (int i = 0; i < count; i++) {
				Insets margin = line.get(i).getStyle().currentMargin();
				float marginCross = crossOf(margin.getHorizontal(), margin.getVertical());

				// When wrapping, stretch to the line rather than the whole container.
				float target = this.wrap ? lineCross : crossExtent;
				crossSizes[i] = Math.max(0f, target - marginCross);
			}

			lineCross = this.wrap ? lineCross : crossExtent;
		}

		float mainCursor = startOffset(freeSpace, count);
		float betweenGap = this.gap + extraGap(freeSpace, count);

		for (int i = 0; i < count; i++) {
			Element child = line.get(i);
			Insets margin = child.getStyle().currentMargin();

			float marginMainStart = isRow() ? margin.getLeft() : margin.getTop();
			float marginCrossStart = isRow() ? margin.getTop() : margin.getLeft();
			float marginCross = crossOf(margin.getHorizontal(), margin.getVertical());

			float childCrossOffset = crossOffset + alignOffset(crossSizes[i] + marginCross,
					this.wrap ? lineCross : crossExtent) + marginCrossStart;

			float mainPosition = mainCursor + marginMainStart;

			float x = isRow()
					? contentBox.getX() + mainPosition
					: contentBox.getX() + childCrossOffset;
			float y = isRow()
					? contentBox.getY() + childCrossOffset
					: contentBox.getY() + mainPosition;

			float width = isRow() ? mainSizes[i] : crossSizes[i];
			float height = isRow() ? crossSizes[i] : mainSizes[i];

			child.layout(new Rect(x, y, width, height));

			mainCursor += mainSizes[i] + mainOf(margin.getHorizontal(), margin.getVertical()) + betweenGap;
		}

		return lineCross;
	}

	private float growFactorOf(Element child) {
		if (child.getFlexGrow() > 0f) return child.getFlexGrow();

		// Size.GROW on the main axis is shorthand for a grow factor of that weight.
		Size mainSize = isRow() ? child.getStyle().getWidth() : child.getStyle().getHeight();

		if (mainSize != null && mainSize.getMode() == Size.Mode.GROW) {
			return mainSize.getValue();
		}

		return 0f;
	}

	private float startOffset(float freeSpace, int count) {
		if (freeSpace <= 0f) return 0f;

		switch (this.justifyContent) {
			case CENTER:
				return freeSpace / 2f;
			case END:
				return freeSpace;
			case SPACE_AROUND:
				return freeSpace / (count * 2f);
			case SPACE_EVENLY:
				return freeSpace / (count + 1f);
			default:
				return 0f;
		}
	}

	/** Additional per-child gap contributed by the space-distributing justify modes. */
	private float extraGap(float freeSpace, int count) {
		if (freeSpace <= 0f || count < 1) return 0f;

		switch (this.justifyContent) {
			case SPACE_BETWEEN:
				return count > 1 ? freeSpace / (count - 1) : 0f;
			case SPACE_AROUND:
				return freeSpace / count;
			case SPACE_EVENLY:
				return freeSpace / (count + 1f);
			default:
				return 0f;
		}
	}

	private float alignOffset(float childCross, float lineCross) {
		switch (this.alignItems) {
			case CENTER:
				return Math.max(0f, (lineCross - childCross) / 2f);
			case END:
				return Math.max(0f, lineCross - childCross);
			default:
				return 0f;
		}
	}

	private float mainOf(float horizontal, float vertical) {
		return isRow() ? horizontal : vertical;
	}

	private float crossOf(float horizontal, float vertical) {
		return isRow() ? vertical : horizontal;
	}
}
