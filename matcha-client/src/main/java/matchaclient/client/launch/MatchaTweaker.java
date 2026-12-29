package matchaclient.client.launch;

import net.minecraft.launchwrapper.ITweaker;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;
import optifine.OptiFineTweaker;
import optifine.Utils;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class MatchaTweaker implements ITweaker {
	private final List<String> args = new ArrayList<>();

	@Override
	public void acceptOptions(List<String> args, File gameDir, File assetsDir, String profile) {
		System.out.println(args.toString());

		this.args.addAll(args);

		if (gameDir != null) {
			this.args.add("--gameDir");
			this.args.add(gameDir.getAbsolutePath());
		}

		if (assetsDir != null) {
			this.args.add("--assetsDir");
			this.args.add(assetsDir.getAbsolutePath());
		}

		if (profile != null) {
			this.args.add("--version");
			this.args.add(profile);
		}

		LaunchEnvironment.gameDirectory = gameDir;
		LaunchEnvironment.assetsDirectory = assetsDir;

		try {
			Class.forName("optifine.OptiFineTweaker");
			LaunchEnvironment.optiFine = true;
		} catch (Exception e) {
			LaunchEnvironment.optiFine = false;
		}
	}

	@Override
	public void injectIntoClassLoader(LaunchClassLoader classLoader) {
		MixinBootstrap.init();
		Mixins.addConfiguration("mixins.matchaclient.json");
		MixinEnvironment environment = MixinEnvironment.getDefaultEnvironment();
		environment.setSide(MixinEnvironment.Side.CLIENT);
	}

	@Override
	public String getLaunchTarget() {
		return MixinBootstrap.getPlatform().getLaunchTarget();
	}

	@Override
	public String[] getLaunchArguments() {
		return LaunchEnvironment.optiFine ? new String[0] : this.args.toArray(new String[0]);
	}
}
