package matchaclient.pistonapi;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import matchaclient.pistonapi.model.Argument;

public final class PistonJson {
	private static final Gson GSON = new GsonBuilder()
			.registerTypeAdapter(Argument.class, new ArgumentDeserializer())
			.registerTypeAdapter(Argument.class, new ArgumentSerializer())
			.setPrettyPrinting()
			.create();

	private PistonJson() {
	}

	public static Gson gson() {
		return GSON;
	}
}
