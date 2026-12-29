package matchaclient.client.ui.layout;

import java.util.ArrayList;
import java.util.List;

import matchaclient.client.ui.core.Element;
import matchaclient.client.ui.core.Insets;
import matchaclient.client.ui.core.Layout;
import matchaclient.client.ui.core.Rect;
import lombok.Getter;
import lombok.Setter;

/**
 * A two-dimensional grid with sized tracks.
 *
 * <p>Tracks are fixed pixels, {@code fr} fractions of the leftover space, or {@code auto}
 * (sized to the largest item in the track). Children fill the grid in order, honouring
 * {@link Element#getColumnSpan()} and {@link Element#getRowSpan()}.
 */
public final class GridLayout implements Layout {
	/** One row or column track. */
	public static final class Track {
		public enum Type {
			PIXELS,
			FRACTION,
			AUTO
		}

		@Getter private final Type type;
		@Getter private final float value;

		private Track(Type type, float value) {
			this.type = type;
			this.value = value;
		}

		public static Track pixels(float pixels) {
			return new Track(Type.PIXELS, pixels);
		}

		public static Track fraction(float fractions) {
			return new Track(Type.FRACTION, fractions);
		}

		public static Track auto() {
			return new Track(Type.AUTO, 0f);
		}
	}

	@Getter private final List<Track> columns = new ArrayList<>();
	@Getter private final List<Track> rows = new ArrayList<>();

	@Getter @Setter private float columnGap;
	@Getter @Setter private float rowGap;

	/** A grid of {@code count} equal columns, rows added implicitly as needed. */
	public static GridLayout columns(int count) {
		GridLayout grid = new GridLayout();

		for (int i = 0; i < count; i++) {
			grid.columns.add(Track.fraction(1f));
		}

		return grid;
	}

	public GridLayout column(Track track) {
		this.columns.add(track);
		return this;
	}

	public GridLayout row(Track track) {
		this.rows.add(track);
		return this;
	}

	public GridLayout gap(float value) {
		this.columnGap = value;
		this.rowGap = value;

		return this;
	}

	public GridLayout gap(float columns, float rows) {
		this.columnGap = columns;
		this.rowGap = rows;

		return this;
	}

	private int columnCount() {
		return Math.max(1, this.columns.size());
	}

	/** Rows needed to hold every child, accounting for spans. */
	private int rowCount(List<Element> children) {
		int columnCount = columnCount();
		int cursor = 0;

		for (Element child : children) {
			cursor += Math.max(1, Math.min(child.getColumnSpan(), columnCount));
		}

		int needed = (int) Math.ceil((double) cursor / columnCount);

		return Math.max(needed, this.rows.size());
	}

	@Override
	public float[] measure(List<Element> children, float availableWidth, float availableHeight) {
		int columnCount = columnCount();
		int rows = rowCount(children);

		float[] columnSizes = resolveTracks(this.columns, columnCount, availableWidth, this.columnGap,
				children, true);
		float[] rowSizes = resolveTracks(this.rows, rows, availableHeight, this.rowGap, children, false);

		float width = sum(columnSizes) + this.columnGap * Math.max(0, columnCount - 1);
		float height = sum(rowSizes) + this.rowGap * Math.max(0, rows - 1);

		return new float[] {width, height};
	}

	@Override
	public void arrange(List<Element> children, Rect contentBox) {
		int columnCount = columnCount();
		int rowTotal = rowCount(children);

		float[] columnSizes = resolveTracks(this.columns, columnCount, contentBox.getWidth(),
				this.columnGap, children, true);
		float[] rowSizes = resolveTracks(this.rows, rowTotal, contentBox.getHeight(),
				this.rowGap, children, false);

		int column = 0;
		int row = 0;

		for (Element child : children) {
			int spanColumns = Math.max(1, Math.min(child.getColumnSpan(), columnCount));
			int spanRows = Math.max(1, child.getRowSpan());

			// Wrap to the next row when the child cannot fit in what remains of this one.
			if (column + spanColumns > columnCount) {
				column = 0;
				row++;
			}

			float x = contentBox.getX() + offsetOf(columnSizes, column, this.columnGap);
			float y = contentBox.getY() + offsetOf(rowSizes, row, this.rowGap);

			float width = spanOf(columnSizes, column, spanColumns, this.columnGap);
			float height = spanOf(rowSizes, row, spanRows, this.rowGap);

			Insets margin = child.getStyle().currentMargin();

			child.layout(new Rect(
					x + margin.getLeft(),
					y + margin.getTop(),
					Math.max(0f, width - margin.getHorizontal()),
					Math.max(0f, height - margin.getVertical())));

			column += spanColumns;

			if (column >= columnCount) {
				column = 0;
				row++;
			}
		}
	}

	/**
	 * Sizes each track: fixed tracks take their length, auto tracks take their largest child,
	 * and whatever remains is split between the fractional tracks by weight.
	 */
	private float[] resolveTracks(List<Track> declared, int count, float available, float gap,
								  List<Element> children, boolean horizontal) {
		float[] sizes = new float[count];
		float totalFractions = 0f;
		float consumed = gap * Math.max(0, count - 1);

		for (int i = 0; i < count; i++) {
			Track track = i < declared.size() ? declared.get(i) : Track.fraction(1f);

			switch (track.getType()) {
				case PIXELS:
					sizes[i] = track.getValue();
					consumed += sizes[i];
					break;
				case AUTO:
					sizes[i] = autoTrackSize(children, i, count, horizontal);
					consumed += sizes[i];
					break;
				default:
					totalFractions += track.getValue();
					break;
			}
		}

		if (totalFractions > 0f) {
			float remaining = Math.max(0f, (available < 0f ? 0f : available) - consumed);

			for (int i = 0; i < count; i++) {
				Track track = i < declared.size() ? declared.get(i) : Track.fraction(1f);

				if (track.getType() == Track.Type.FRACTION) {
					sizes[i] = remaining * (track.getValue() / totalFractions);
				}
			}
		}

		return sizes;
	}

	/** Largest measured child sitting in the given track index. */
	private float autoTrackSize(List<Element> children, int trackIndex, int count, boolean horizontal) {
		float largest = 0f;
		int cursor = 0;

		for (Element child : children) {
			int index = horizontal ? cursor % count : cursor / Math.max(1, count);

			if (index == trackIndex) {
				float[] measured = child.measure(-1f, -1f);
				Insets margin = child.getStyle().currentMargin();

				largest = Math.max(largest, horizontal
						? measured[0] + margin.getHorizontal()
						: measured[1] + margin.getVertical());
			}

			cursor += Math.max(1, child.getColumnSpan());
		}

		return largest;
	}

	private float offsetOf(float[] sizes, int index, float gap) {
		float offset = 0f;

		for (int i = 0; i < index && i < sizes.length; i++) {
			offset += sizes[i] + gap;
		}

		return offset;
	}

	private float spanOf(float[] sizes, int start, int span, float gap) {
		float total = 0f;
		int counted = 0;

		for (int i = start; i < start + span && i < sizes.length; i++) {
			total += sizes[i];
			counted++;
		}

		if (counted > 1) {
			total += gap * (counted - 1);
		}

		return total;
	}

	private float sum(float[] values) {
		float total = 0f;

		for (float value : values) {
			total += value;
		}

		return total;
	}
}
