package matchaclient.pistonapi;

import com.google.gson.JsonArray;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import matchaclient.pistonapi.model.Argument;
import matchaclient.pistonapi.model.Rule;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

public class ArgumentDeserializer implements JsonDeserializer<Argument> {
	@Override
	public Argument deserialize(JsonElement json, Type typeOfT, JsonDeserializationContext context) throws JsonParseException {
		if (json.isJsonPrimitive()) {
			return Argument.unconditional(json.getAsString());
		}

		JsonObject object = json.getAsJsonObject();

		List<Rule> rules = new ArrayList<>();
		if (object.has("rules")) {
			for (JsonElement ruleElement : object.getAsJsonArray("rules")) {
				rules.add(context.deserialize(ruleElement, Rule.class));
			}
		}

		JsonElement valueElement = object.get("value");
		List<String> values = new ArrayList<>();

		if (valueElement.isJsonArray()) {
			for (JsonElement element : (JsonArray) valueElement) {
				values.add(element.getAsString());
			}
		} else {
			values.add(valueElement.getAsString());
		}

		return new Argument(rules, values);
	}
}
