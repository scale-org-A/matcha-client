package matchaclient.client.mod.config;

import java.awt.Color;
import java.lang.reflect.Field;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/**
 * Converts one setting field between its live Java value and JSON.
 *
 * <p>The concrete type is inferred from the field's declared type, so mods never name a
 * converter themselves.
 */
public enum SettingType {
	BOOLEAN {
		@Override
		public JsonElement serialize(Object value) {
			return new JsonPrimitive((Boolean) value);
		}

		@Override
		public Object deserialize(JsonElement element, Class<?> fieldType) {
			return element.getAsBoolean();
		}
	},

	STRING {
		@Override
		public JsonElement serialize(Object value) {
			return new JsonPrimitive(value == null ? "" : (String) value);
		}

		@Override
		public Object deserialize(JsonElement element, Class<?> fieldType) {
			return element.getAsString();
		}
	},

	NUMBER {
		@Override
		public JsonElement serialize(Object value) {
			return new JsonPrimitive((Number) value);
		}

		@Override
		public Object deserialize(JsonElement element, Class<?> fieldType) {
			// Widen or narrow to whatever the field actually declares, since JSON numbers
			// carry no type of their own.
			double raw = element.getAsDouble();

			if (fieldType == int.class || fieldType == Integer.class) return (int) Math.round(raw);
			if (fieldType == long.class || fieldType == Long.class) return Math.round(raw);
			if (fieldType == float.class || fieldType == Float.class) return (float) raw;
			if (fieldType == short.class || fieldType == Short.class) return (short) Math.round(raw);

			return raw;
		}
	},

	/** Stored by constant name, so reordering the enum cannot silently change saved values. */
	ENUM {
		@Override
		public JsonElement serialize(Object value) {
			return new JsonPrimitive(((Enum<?>) value).name());
		}

		@Override
		@SuppressWarnings({"unchecked", "rawtypes"})
		public Object deserialize(JsonElement element, Class<?> fieldType) {
			return Enum.valueOf((Class<? extends Enum>) fieldType, element.getAsString());
		}
	},

	COLOR {
		@Override
		public JsonElement serialize(Object value) {
			Color color = (Color) value;
			JsonObject object = new JsonObject();

			object.addProperty("r", color.getRed());
			object.addProperty("g", color.getGreen());
			object.addProperty("b", color.getBlue());
			object.addProperty("a", color.getAlpha());

			return object;
		}

		@Override
		public Object deserialize(JsonElement element, Class<?> fieldType) {
			JsonObject object = element.getAsJsonObject();

			return new Color(
					object.get("r").getAsInt(),
					object.get("g").getAsInt(),
					object.get("b").getAsInt(),
					object.has("a") ? object.get("a").getAsInt() : 255);
		}
	};

	public abstract JsonElement serialize(Object value);

	public abstract Object deserialize(JsonElement element, Class<?> fieldType);

	/**
	 * Picks the converter for a field, or {@code null} when the type is not supported --
	 * which {@link SettingHandle} treats as a programming error and reports.
	 */
	public static SettingType forField(Field field) {
		Class<?> type = field.getType();

		if (type == boolean.class || type == Boolean.class) return BOOLEAN;
		if (type == String.class) return STRING;
		if (type.isEnum()) return ENUM;
		if (Color.class.isAssignableFrom(type)) return COLOR;

		if (type == int.class || type == Integer.class
				|| type == long.class || type == Long.class
				|| type == float.class || type == Float.class
				|| type == double.class || type == Double.class
				|| type == short.class || type == Short.class) {
			return NUMBER;
		}

		return null;
	}
}
