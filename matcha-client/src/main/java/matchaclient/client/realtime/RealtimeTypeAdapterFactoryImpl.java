package matchaclient.client.realtime;

import com.google.gson.*;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;

import java.io.IOException;
import java.util.Map;

/**
 * Registers the flattened wire form for {@link RealtimeProtocol.RealtimeMessage}: the {@code type} tag lives
 * alongside the concrete subclass's own fields in a single JSON object, e.g.
 * {@code {"type":"AUTH_START","username":"...","uuid":"..."}}. Handles both the abstract base
 * type (dispatching to the concrete class named by {@code type}) and each concrete subclass
 * (injecting its {@code type} on serialization).
 *
 * <p>Register the singleton {@link #INSTANCE} with the {@link Gson} used to (de)serialize
 * realtime messages -- {@code getDelegateAdapter} below relies on identity to skip past this
 * factory and reach Gson's ordinary reflective adapter for the concrete subclass.
 */
public final class RealtimeTypeAdapterFactoryImpl implements TypeAdapterFactory {
	public static final RealtimeTypeAdapterFactoryImpl INSTANCE = new RealtimeTypeAdapterFactoryImpl();

	private static final String TYPE_FIELD = "type";

	private RealtimeTypeAdapterFactoryImpl() {
	}

	@Override
	@SuppressWarnings("unchecked")
	public <T> TypeAdapter<T> create(Gson gson, TypeToken<T> typeToken) {
		if (!RealtimeProtocol.RealtimeMessage.class.isAssignableFrom(typeToken.getRawType())) {
			return null;
		}

		return (TypeAdapter<T>) new Adapter(gson);
	}

	private static final class Adapter extends TypeAdapter<RealtimeProtocol.RealtimeMessage> {
		private final Gson gson;

		private Adapter(Gson gson) {
			this.gson = gson;
		}

		@Override
		public void write(JsonWriter out, RealtimeProtocol.RealtimeMessage value) throws IOException {
			if (value == null) {
				out.nullValue();
				return;
			}

			@SuppressWarnings("unchecked")
			TypeAdapter<RealtimeProtocol.RealtimeMessage> delegate = (TypeAdapter<RealtimeProtocol.RealtimeMessage>) gson.getDelegateAdapter(
				INSTANCE, TypeToken.get(value.getClass()));

			JsonObject json = delegate.toJsonTree(value).getAsJsonObject();
			JsonObject withType = new JsonObject();
			withType.addProperty(TYPE_FIELD, gson.toJsonTree(value.getType()).getAsString());

			for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
				withType.add(entry.getKey(), entry.getValue());
			}

			gson.toJson(withType, out);
		}

		@Override
		public RealtimeProtocol.RealtimeMessage read(JsonReader in) throws IOException {
			JsonElement element = gson.getAdapter(JsonElement.class).read(in);

			if (element == null || !element.isJsonObject()) {
				throw new JsonParseException("expected a JSON object for a RealtimeMessage");
			}

			JsonObject json = element.getAsJsonObject();

			if (!json.has(TYPE_FIELD)) {
				throw new JsonParseException("missing \"type\" field");
			}

			RealtimeProtocol.MessageType type = gson.fromJson(json.get(TYPE_FIELD), RealtimeProtocol.MessageType.class);

			if (type == null) {
				throw new JsonParseException("unrecognized \"type\": " + json.get(TYPE_FIELD));
			}

			@SuppressWarnings("unchecked")
			TypeAdapter<RealtimeProtocol.RealtimeMessage> delegate = (TypeAdapter<RealtimeProtocol.RealtimeMessage>) gson.getDelegateAdapter(
				INSTANCE, TypeToken.get(type.getMessageClass()));

			return delegate.fromJsonTree(json);
		}
	}
}
