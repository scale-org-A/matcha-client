package matchaclient.gradle.dsl;

import org.gradle.api.Action;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;

import javax.inject.Inject;
import java.io.File;
import java.util.Arrays;
import java.util.Collections;

public abstract class MinecraftExtension {
	private Mappings mappings = Mappings.official();
	private final ClientConfiguration client;
	private final ServerConfiguration server;
	private final MixinConfiguration mixin;
	private boolean clientConfigured;
	private boolean serverConfigured;

	@Inject
	public MinecraftExtension(ObjectFactory objects) {
		getVersion().convention("");
		getJvmArgs().convention(Collections.emptyList());
		getMinecraftLibraries().convention(Collections.emptyList());

		this.client = objects.newInstance(ClientConfiguration.class);
		this.server = objects.newInstance(ServerConfiguration.class);
		this.mixin = objects.newInstance(MixinConfiguration.class);
	}

	public abstract Property<String> getVersion();

	public abstract DirectoryProperty getGameDirectory();

	public abstract ListProperty<String> getJvmArgs();

	/**
	 * Maven coordinates of libraries that are obfuscated against this version's official Minecraft
	 * mappings (obf names). Each is resolved normally through Gradle, then remapped obf -> the
	 * project's configured mappings before being added as a runtime/compile dependency.
	 */
	public abstract ListProperty<String> getMinecraftLibraries();

	public void version(String version) {
		getVersion().set(version);
	}

	public void gameDirectory(Object directory) {
		getGameDirectory().set(new File(directory.toString()));
	}

	public void jvmArgs(String... args) {
		getJvmArgs().set(Arrays.asList(args));
	}

	public void minecraftLibrary(String mavenCoordinate) {
		getMinecraftLibraries().add(mavenCoordinate);
	}

	public void mappings(Mappings spec) {
		this.mappings = spec;
	}

	public Mappings mappingsSpec() {
		return mappings;
	}

	/**
	 * A project may configure client{} or server{} but not both -- the client jar and server jar both
	 * contain a same-named class (e.g. net.minecraft.server.MinecraftServer ships in both), so having
	 * both on the same run's classpath at once causes the wrong copy of a shadowed class to be loaded.
	 * Split a project that needs both into two subprojects instead.
	 */
	public void client(Action<? super ClientConfiguration> action) {
		if (serverConfigured) {
			throw new IllegalStateException("minecraft { } cannot configure both client{} and server{} in the same project -- split into separate subprojects (the client and server jars both contain some same-named classes, e.g. MinecraftServer, which would conflict on a shared classpath)");
		}

		clientConfigured = true;
		action.execute(client);
	}

	public void server(Action<? super ServerConfiguration> action) {
		if (clientConfigured) {
			throw new IllegalStateException("minecraft { } cannot configure both client{} and server{} in the same project -- split into separate subprojects (the client and server jars both contain some same-named classes, e.g. MinecraftServer, which would conflict on a shared classpath)");
		}

		serverConfigured = true;
		action.execute(server);
	}

	public ClientConfiguration getClient() {
		return client;
	}

	public ServerConfiguration getServer() {
		return server;
	}

	public boolean isClientConfigured() {
		return clientConfigured;
	}

	public boolean isServerConfigured() {
		return serverConfigured;
	}

	public void mixin(Action<? super MixinConfiguration> action) {
		action.execute(mixin);
	}

	public MixinConfiguration getMixin() {
		return mixin;
	}

}
