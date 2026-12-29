package matchaclient.client.ui.screen;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

import matchaclient.client.mod.config.ModConfig;
import matchaclient.client.mod.config.SettingHandle;
import matchaclient.client.mod.config.SettingType;
import matchaclient.client.render.font.Fonts;
import matchaclient.client.mod.Mod;
import matchaclient.client.ui.Theme;
import matchaclient.client.ui.anim.Transition;
import matchaclient.client.ui.core.Element;
import matchaclient.client.ui.core.Insets;
import matchaclient.client.ui.core.Size;
import matchaclient.client.ui.layout.FlexLayout;
import matchaclient.client.ui.widget.ColorPicker;
import matchaclient.client.ui.widget.Dropdown;
import matchaclient.client.ui.widget.Panel;
import matchaclient.client.ui.widget.ScrollBox;
import matchaclient.client.ui.widget.Slider;
import matchaclient.client.ui.widget.Text;
import matchaclient.client.ui.widget.TextField;
import matchaclient.client.ui.widget.Toggle;

/**
 * Builds the settings editor for one mod.
 *
 * <p>Each {@link SettingHandle} becomes a row with a control chosen from the field's type.
 * Rows whose {@code visibleIf} condition is unmet hide themselves, and the pane is rebuilt
 * when a condition changes so dependents appear and disappear as they are toggled.
 */
final class ModSettingsPane {
	private static final float RESET_SIZE = 12f;

	private final Mod mod;

	/**
	 * Re-runs layout without rebuilding. Expanding a colour picker changes its measured height
	 * but must not discard the widget, which a rebuild would do -- collapsing it again on the
	 * very click that opened it.
	 */
	private final Runnable onRelayout;

	/**
	 * The scrolling container, kept across repopulations.
	 *
	 * <p>This is what fixes settings jumping back to the top when a control is changed: a fresh
	 * {@code ScrollBox} would start at offset zero, so the box itself has to survive and only
	 * its children get replaced.
	 */
	private ScrollBox container;

	/** Settings already on screen, so only genuinely new rows animate in. */
	private final java.util.Set<String> knownSettingIds = new java.util.HashSet<>();

	/** The master enable switch, exposed so the mod list can be kept in step with it. */
	private Toggle enableToggle;

	/** Notified when the master switch is flipped here, so the mod list can match it. */
	private final Runnable onEnabledChanged;

	ModSettingsPane(Mod mod, Runnable onRelayout, Runnable onEnabledChanged) {
		this.mod = mod;
		this.onRelayout = onRelayout;
		this.onEnabledChanged = onEnabledChanged;
	}

	/** Updates the master switch without firing its listener, for external state changes. */
	void syncEnabledToggle() {
		if (this.enableToggle != null) {
			this.enableToggle.setValueSilently(this.mod.isEnabled());
		}
	}

	Element build() {
		this.container = new ScrollBox(Theme.GAP);
		this.container.getStyle()
				.width(Size.FULL)
				.height(Size.GROW)
				.padding(Insets.of(0f, Theme.GAP, Theme.PADDING, 0f));

		populate();

		return this.container;
	}

	/** The ids of settings currently shown, used to detect when the row set actually changes. */
	private List<String> visibleSettingIds() {
		ModConfig config = this.mod.getConfig();
		List<String> ids = new ArrayList<>();

		for (SettingHandle handle : config.getHandles()) {
			if (config.isVisible(handle)) {
				ids.add(handle.getId());
			}
		}

		return ids;
	}

	/**
	 * Rebuilds the rows only when the set of visible settings has changed.
	 *
	 * <p>Most changes -- dragging a slider, flipping a toggle nothing depends on -- leave the
	 * row set identical, so there is nothing to rebuild and the pane is left completely alone.
	 */
	private void refreshRowsIfNeeded(List<String> before) {
		if (visibleSettingIds().equals(before)) return;

		populate();

		this.onRelayout.run();
	}

	private void populate() {
		this.container.clearChildren();
		this.container.add(header());

		ModConfig config = this.mod.getConfig();

		boolean anyVisible = false;

		for (SettingHandle handle : config.getHandles()) {
			if (!config.isVisible(handle)) continue;

			this.container.add(row(handle));
			anyVisible = true;
		}

		if (!anyVisible) {
			Text empty = Text.of("This mod has no settings.", Fonts.regular);
			empty.getStyle().textColor(Theme.TEXT_FAINT).margin(Insets.of(Theme.GAP, 0f, 0f, 0f));

			this.container.add(empty);
		}

		// Everything drawn this pass counts as seen, so it will not animate again.
		this.knownSettingIds.clear();
		this.knownSettingIds.addAll(visibleSettingIds());
	}

	/** Mod name, description and the master enable toggle. */
	private Element header() {
		Panel panel = Panel.row(Theme.GAP);
		panel.getStyle()
				.width(Size.FULL)
				.padding(Theme.PADDING)
				.cornerRadius(Theme.RADIUS)
				.background(Theme.SURFACE_RAISED);

		panel.setLayout(FlexLayout.row().gap(Theme.GAP).align(FlexLayout.Align.CENTER));

		Panel labels = Panel.column(2f);
		labels.getStyle().width(Size.GROW);

		Text title = Text.of(this.mod.getName(), Fonts.heading);
		title.getStyle().textColor(Theme.TEXT).width(Size.FULL);

		Text description = Text.of(this.mod.getDescription(), Fonts.small);
		description.getStyle().textColor(Theme.TEXT_MUTED).width(Size.FULL);
		description.setWrap(true);

		labels.addAll(title, description);

		this.enableToggle = new Toggle(this.mod.isEnabled(), value -> {
			this.mod.setEnabled(value);

			// The mod list shows the same switch; tell the screen so it can follow.
			this.onEnabledChanged.run();
		});

		Toggle toggle = this.enableToggle;

		panel.add(labels);

		if (anySettingChanged()) {
			panel.add(buildResetAllButton());
		}

		panel.add(toggle);

		return panel;
	}

	private boolean anySettingChanged() {
		for (SettingHandle handle : this.mod.getConfig().getHandles()) {
			if (!handle.isDefault()) return true;
		}

		return false;
	}

	/** Restores every setting on this mod at once. */
	private Element buildResetAllButton() {
		Panel button = Panel.row(0f);
		button.getStyle()
				.padding(3f, Theme.GAP)
				.cornerRadius(Theme.RADIUS_SMALL)
				.background(Theme.SURFACE_HOVER)
				.hoverBackground(Theme.SURFACE_ACTIVE)
				.pressedBackground(Theme.MATCHA_DEEP)
				.border(1f, Theme.BORDER)
				.hoverBorder(Theme.BORDER_STRONG)
				.transitionBackground(Theme.HOVER);

		button.getStyle().getBorderColor().setTransition(Theme.HOVER);

		button.setLayout(FlexLayout.row().align(FlexLayout.Align.CENTER)
				.justify(FlexLayout.Justify.CENTER));

		Text glyph = Text.of("Reset", Fonts.small);
		glyph.getStyle().textColor(Theme.TEXT);

		button.add(glyph);

		button.setFocusable(true);
		button.onClick(element -> {
			for (SettingHandle handle : this.mod.getConfig().getHandles()) {
				handle.resetToDefault();
			}

			populate();
			this.onRelayout.run();
		});

		return button;
	}

	private Element row(SettingHandle handle) {
		Panel panel = Panel.column(Theme.GAP_TIGHT);
		panel.getStyle()
				.width(Size.FULL)
				.padding(Theme.GAP, Theme.PADDING)
				.cornerRadius(Theme.RADIUS)
				.background(Theme.SURFACE);

		// Newly revealed rows fade in, but their bounds are deliberately never animated: rows
		// live inside a scroll box, and easing their position means every scrolled frame
		// retargets the animation, so they lag behind the scroll and appear to stretch. Opacity
		// has no such interaction with scrolling, so it is the one property safe to animate.
		//
		// Only rows that were not already on screen animate; re-fading every row whenever one
		// setting reveals another would turn a small change into a full flicker.
		if (!this.knownSettingIds.contains(handle.getId())) {
			panel.getStyle().transitionOpacity(Transition.NONE).opacity(0f);
			panel.getStyle().transitionOpacity(Theme.FADE).opacity(1f);
		}

		Panel labelRow = Panel.row(Theme.GAP);
		labelRow.getStyle().width(Size.FULL);
		labelRow.setLayout(FlexLayout.row().gap(Theme.GAP).align(FlexLayout.Align.CENTER));

		Panel labels = Panel.column(1f);
		labels.getStyle().width(Size.GROW);

		Text name = Text.of(handle.getName(), Fonts.medium);
		name.getStyle().textColor(Theme.TEXT);
		labels.add(name);

		if (!handle.getDescription().isEmpty()) {
			Text description = Text.of(handle.getDescription(), Fonts.small);
			description.getStyle().textColor(Theme.TEXT_MUTED).width(Size.FULL);

			// Wrapped rather than truncated: cutting a description mid-sentence loses the very
			// thing it was there to explain.
			description.setWrap(true);

			labels.add(description);
		}

		labelRow.add(labels);

		// Only offered once the value has actually been changed, so untouched rows stay clean.
		if (!handle.isDefault()) {
			labelRow.add(buildResetButton(handle));
		}

		// Booleans put their control inline with the label; wider controls sit beneath it.
		Element inlineControl = buildInlineControl(handle);

		if (inlineControl != null) {
			labelRow.add(inlineControl);
			panel.add(labelRow);
		} else {
			panel.add(labelRow);
			panel.add(buildBlockControl(handle));
		}

		return panel;
	}

	/**
	 * Restores one setting to the value it was declared with.
	 *
	 * <p>The default was captured by {@code SettingHandle} before any saved config was applied,
	 * so this needs no extra bookkeeping of its own.
	 */
	private Element buildResetButton(SettingHandle handle) {
		Panel button = Panel.row(0f);

		// Given a filled surface and a border: as bare text it read as a label rather than
		// something you could click.
		button.getStyle()
				.size(RESET_SIZE, RESET_SIZE)
				.cornerRadius(Theme.RADIUS_SMALL)
				.background(Theme.SURFACE_HOVER)
				.hoverBackground(Theme.SURFACE_ACTIVE)
				.pressedBackground(Theme.MATCHA_DEEP)
				.border(1f, Theme.BORDER)
				.hoverBorder(Theme.BORDER_STRONG)
				.transitionBackground(Theme.HOVER);

		button.getStyle().getBorderColor().setTransition(Theme.HOVER);

		button.setLayout(FlexLayout.row().align(FlexLayout.Align.CENTER)
				.justify(FlexLayout.Justify.CENTER));

		Text glyph = Text.of("↺", Fonts.small);
		glyph.getStyle().textColor(Theme.TEXT);

		button.add(glyph);

		button.setFocusable(true);
		button.onClick(element -> {
			handle.resetToDefault();

			// Always repopulates, since this button must disappear once the value is back to
			// its default -- and the reset may have changed which other rows are visible.
			populate();
			this.onRelayout.run();
		});

		return button;
	}

	/** Controls compact enough to sit beside the label, or null when one is not suitable. */
	private Element buildInlineControl(SettingHandle handle) {
		if (handle.getType() == SettingType.BOOLEAN) {
			return new Toggle(handle.getBoolean(), value -> {
				List<String> before = visibleSettingIds();

				handle.set(value);

				// Only rebuild when this actually revealed or hid a dependent setting, so the
				// scroll position and in-flight animations survive an ordinary toggle.
				refreshRowsIfNeeded(before);
			});
		}

		return null;
	}

	private Element buildBlockControl(SettingHandle handle) {
		switch (handle.getType()) {
			case NUMBER:
				return buildSlider(handle);
			case COLOR:
				return buildColorPicker(handle);
			case ENUM:
				return buildDropdown(handle);
			default:
				return buildTextField(handle);
		}
	}

	private Element buildDropdown(SettingHandle handle) {
		Dropdown dropdown = new Dropdown(handle.getEnumLabels(), handle.getEnumIndex(), index -> {
			List<String> before = visibleSettingIds();

			handle.setEnumIndex(index);

			// Enum settings commonly gate others, but only rebuild when the row set really
			// changed so the scroll position is preserved otherwise.
			refreshRowsIfNeeded(before);
		});

		dropdown.getStyle().width(Size.FULL);
		dropdown.setExpansionListener(this.onRelayout);

		return dropdown;
	}

	private Element buildSlider(SettingHandle handle) {
		double min = handle.hasRange() ? handle.getMin() : 0d;
		// Without a declared range, allow up to twice the current value so the slider is
		// still usable rather than pinned at one end.
		double max = handle.hasRange() ? handle.getMax() : Math.max(1d, handle.getNumber() * 2d);

		Slider slider = new Slider(handle.getNumber(), min, max, handle.getStep(), handle::set);
		slider.setIntegral(handle.isIntegral());
		slider.setUnit(handle.getUnit());
		slider.getStyle().width(Size.FULL);

		return slider;
	}

	private Element buildColorPicker(SettingHandle handle) {
		ColorPicker picker = new ColorPicker(handle.getColor(), (Color value) -> handle.set(value));
		picker.getStyle().width(Size.FULL);
		picker.setExpansionListener(this.onRelayout);

		return picker;
	}

	private Element buildTextField(SettingHandle handle) {
		TextField field = new TextField(handle.getString(), handle::set);
		field.getStyle().width(Size.FULL);

		return field;
	}
}
