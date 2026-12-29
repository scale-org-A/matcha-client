package matchaclient.client.mod.config;

import java.awt.Color;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.google.gson.JsonElement;
import lombok.Getter;

/**
 * Reflective access to one {@link Setting}-annotated field on a mod instance.
 *
 * <p>The handle never stores the value: reads and writes go straight to the field, so the
 * owning mod always sees the live value and pays no indirection cost when rendering.
 */
public final class SettingHandle {
	@Getter private final Object owner;
	@Getter private final Field field;
	@Getter private final Setting annotation;
	@Getter private final SettingType type;

	/** The value the field was initialized with, captured before any config is applied. */
	@Getter private final Object defaultValue;

	private Runnable changeListener;

	private SettingHandle(Object owner, Field field, Setting annotation, SettingType type, Object defaultValue) {
		this.owner = owner;
		this.field = field;
		this.annotation = annotation;
		this.type = type;
		this.defaultValue = defaultValue;
	}

	/**
	 * Builds a handle, or throws when the field's type has no converter -- that is a mistake
	 * in the mod rather than a recoverable runtime condition.
	 */
	public static SettingHandle create(Object owner, Field field) {
		Setting annotation = field.getAnnotation(Setting.class);
		SettingType type = SettingType.forField(field);

		if (type == null) {
			throw new IllegalArgumentException(
					"@Setting on unsupported field type " + field.getType().getName()
							+ " (" + field.getDeclaringClass().getSimpleName() + "." + field.getName() + ")");
		}

		field.setAccessible(true);

		Object initial;

		try {
			initial = field.get(owner);
		} catch (IllegalAccessException e) {
			throw new IllegalStateException("could not read default for " + field.getName(), e);
		}

		return new SettingHandle(owner, field, annotation, type, initial);
	}

	public String getId() {
		return this.annotation.id();
	}

	public String getName() {
		return this.annotation.name();
	}

	public String getDescription() {
		return this.annotation.description();
	}

	public String getVisibleIf() {
		return this.annotation.visibleIf();
	}

	public String getUnit() {
		return this.annotation.unit();
	}

	public int getOrder() {
		return this.annotation.order();
	}

	public Object get() {
		try {
			return this.field.get(this.owner);
		} catch (IllegalAccessException e) {
			throw new IllegalStateException("could not read setting " + getId(), e);
		}
	}

	public boolean getBoolean() {
		Object value = get();

		return value instanceof Boolean && (Boolean) value;
	}

	public double getNumber() {
		Object value = get();

		return value instanceof Number ? ((Number) value).doubleValue() : 0d;
	}

	public String getString() {
		Object value = get();

		return value == null ? "" : String.valueOf(value);
	}

	/** The constants of an enum setting, in declaration order. Empty for other types. */
	public Object[] getEnumConstants() {
		Object[] constants = this.field.getType().getEnumConstants();

		return constants == null ? new Object[0] : constants;
	}

	/** Labels for an enum setting's constants, title-cased from their names. */
	public List<String> getEnumLabels() {
		List<String> labels = new ArrayList<>();

		for (Object constant : getEnumConstants()) {
			labels.add(toLabel(((Enum<?>) constant).name()));
		}

		return labels;
	}

	/** Position of the current value among the constants, or 0 when it cannot be found. */
	public int getEnumIndex() {
		Object value = get();

		return value instanceof Enum ? ((Enum<?>) value).ordinal() : 0;
	}

	/** Selects an enum setting's value by position, as the dropdown reports it. */
	public void setEnumIndex(int index) {
		Object[] constants = getEnumConstants();

		if (index < 0 || index >= constants.length) return;

		set(constants[index]);
	}

	/** Turns {@code NAME_AND_ADDRESS} into {@code Name And Address}. */
	private static String toLabel(String constantName) {
		StringBuilder label = new StringBuilder(constantName.length());

		for (String word : constantName.split("_")) {
			if (word.isEmpty()) continue;

			if (label.length() > 0) {
				label.append(' ');
			}

			label.append(word.charAt(0))
					.append(word.substring(1).toLowerCase(Locale.ROOT));
		}

		return label.length() == 0 ? constantName : label.toString();
	}

	public Color getColor() {
		Object value = get();

		return value instanceof Color ? (Color) value : Color.WHITE;
	}

	/**
	 * Writes the field and notifies the listener, which is what drives save-on-change.
	 * A write that does not alter the value is ignored so idle UI does not queue saves.
	 */
	public void set(Object value) {
		Object coerced = coerce(value);
		Object existing = get();

		if (existing == null ? coerced == null : existing.equals(coerced)) return;

		try {
			this.field.set(this.owner, coerced);
		} catch (IllegalAccessException e) {
			throw new IllegalStateException("could not write setting " + getId(), e);
		}

		if (this.changeListener != null) {
			this.changeListener.run();
		}
	}

	/** Narrows a boxed number to the field's declared primitive so reflection accepts it. */
	private Object coerce(Object value) {
		if (!(value instanceof Number)) return value;

		Class<?> target = this.field.getType();
		Number number = (Number) value;

		if (target == int.class || target == Integer.class) return number.intValue();
		if (target == long.class || target == Long.class) return number.longValue();
		if (target == float.class || target == Float.class) return number.floatValue();
		if (target == double.class || target == Double.class) return number.doubleValue();
		if (target == short.class || target == Short.class) return number.shortValue();

		return value;
	}

	public void setChangeListener(Runnable listener) {
		this.changeListener = listener;
	}

	public void resetToDefault() {
		set(this.defaultValue);
	}

	/** Whether the setting still holds the value it was declared with. */
	public boolean isDefault() {
		Object current = get();

		return current == null ? this.defaultValue == null : current.equals(this.defaultValue);
	}

	// --- Numeric bounds ---------------------------------------------------------------

	public boolean hasRange() {
		return this.annotation.max() > this.annotation.min();
	}

	public double getMin() {
		return this.annotation.min();
	}

	public double getMax() {
		return this.annotation.max();
	}

	/**
	 * Slider step. Defaults to whole numbers for integral fields and a hundredth of the range
	 * for fractional ones, which reads naturally on a drag.
	 */
	public double getStep() {
		if (this.annotation.step() > 0d) return this.annotation.step();

		Class<?> target = this.field.getType();

		if (target == int.class || target == Integer.class
				|| target == long.class || target == Long.class
				|| target == short.class || target == Short.class) {
			return 1d;
		}

		return hasRange() ? (getMax() - getMin()) / 100d : 0.01d;
	}

	public boolean isIntegral() {
		Class<?> target = this.field.getType();

		return target == int.class || target == Integer.class
				|| target == long.class || target == Long.class
				|| target == short.class || target == Short.class;
	}

	// --- Serialization ----------------------------------------------------------------

	public JsonElement serialize() {
		return this.type.serialize(get());
	}

	/** Applies a saved value without firing the change listener, to avoid saving on load. */
	public void deserialize(JsonElement element) {
		Object value = this.type.deserialize(element, this.field.getType());

		try {
			this.field.set(this.owner, coerce(value));
		} catch (IllegalAccessException e) {
			throw new IllegalStateException("could not restore setting " + getId(), e);
		}
	}
}
