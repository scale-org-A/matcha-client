package matchaclient.gradle.dsl;

import org.gradle.api.provider.Property;

public abstract class MixinConfiguration {
	public static final String DEFAULT_MIXIN_VERSION = "0.7.11-SNAPSHOT";

	public MixinConfiguration() {
		getEnabled().convention(false);
		getMixinVersion().convention(DEFAULT_MIXIN_VERSION);
	}

	public abstract Property<Boolean> getEnabled();

	public abstract Property<String> getMixinVersion();

	public void enable() {
		getEnabled().set(true);
	}

	public void mixinVersion(String version) {
		getMixinVersion().set(version);
	}
}
