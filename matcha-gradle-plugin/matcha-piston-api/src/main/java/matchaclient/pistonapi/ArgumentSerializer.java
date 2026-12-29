package matchaclient.pistonapi;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import matchaclient.pistonapi.model.Argument;

import java.lang.reflect.Type;

public class ArgumentSerializer implements JsonSerializer<Argument> {
	@Override
	public JsonElement serialize(Argument src, Type typeOfSrc, JsonSerializationContext context) {
		if (!src.isConditional() && src.values.size() == 1) {
			return new JsonPrimitive(src.values.get(0));
		}

		JsonObject object = new JsonObject();
		object.add("rules", context.serialize(src.rules));

		if (src.values.size() == 1) {
			object.addProperty("value", src.values.get(0));
		} else {
			object.add("value", context.serialize(src.values));
		}

		return object;
	}
}
