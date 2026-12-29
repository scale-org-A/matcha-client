package matchaclient.gradle.dsl;

import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;

import java.util.Arrays;
import java.util.Collections;

public abstract class ServerConfiguration {
	public ServerConfiguration() {
		getId().convention("");
		getMainClass().convention("");
		getNogui().convention(true);
		getExtraArgs().convention(Collections.emptyList());
	}

	/**
	 * Overrides the server's version_name/id; defaults to the configured Minecraft version.
	 */
	public abstract Property<String> getId();

	/**
	 * Overrides the server's main class; defaults to the vanilla version's mainClass.
	 */
	public abstract Property<String> getMainClass();

	public abstract Property<Boolean> getNogui();

	public abstract ListProperty<String> getExtraArgs();

	public void id(String id) {
		getId().set(id);
	}

	public void mainClass(String mainClass) {
		getMainClass().set(mainClass);
	}

	public void nogui(boolean nogui) {
		getNogui().set(nogui);
	}

	public void extraArgs(String... args) {
		getExtraArgs().set(Arrays.asList(args));
	}
}
