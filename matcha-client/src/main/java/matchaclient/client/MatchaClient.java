package matchaclient.client;

import java.io.File;
import java.util.Collections;

import matchaclient.client.launch.LaunchEnvironment;
import matchaclient.client.mod.ModManager;
import matchaclient.client.realtime.*;
import matchaclient.client.realtime.RealtimeProtocol.AuthSuccess;
import matchaclient.client.realtime.RealtimeProtocol.DirectMessageEvent;
import matchaclient.client.render.splash.LoadingProgress;
import matchaclient.client.mod.mods.ArmorStatusMod;
import matchaclient.client.mod.mods.AutoGgMod;
import matchaclient.client.mod.mods.AutoTipMod;
import matchaclient.client.mod.mods.ClockMod;
import matchaclient.client.mod.mods.CpsMod;
import matchaclient.client.mod.mods.CurrentServerMod;
import matchaclient.client.mod.mods.FpsMod;
import matchaclient.client.mod.mods.FreelookMod;
import matchaclient.client.mod.mods.ItemPhysicsMod;
import matchaclient.client.mod.mods.KeystrokesMod;
import matchaclient.client.mod.mods.MatchaTagMod;
import matchaclient.client.mod.mods.OldAnimationsMod;
import matchaclient.client.mod.mods.PingMod;
import matchaclient.client.mod.mods.PositionMod;
import matchaclient.client.mod.mods.PotionStatusMod;
import matchaclient.client.mod.mods.ToggleSprintMod;
import lombok.Getter;
import matchaclient.client.server.ServerDetector;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.input.Keyboard;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.client.settings.GameSettings;
import org.apache.commons.lang3.ArrayUtils;
import org.lwjgl.opengl.Display;

/**
 * The client singleton: owns the mod manager and the mods themselves.
 *
 * <p>Initialization happens on the loading screen's background thread, so nothing here may
 * touch OpenGL. Fonts are loaded separately on the render thread.
 */
public final class MatchaClient {
	public static final String NAME = "Matcha Client";
	public static final String VERSION = "1.0.0";

	@Getter private static MatchaClient instance;

	@Getter private final ModManager modManager;

	/** Opens the mod menu. Held here because the HUD mixin polls it every frame. */
	@Getter private final KeyBinding openMenuKey = new KeyBinding("Open Mod Menu", Keyboard.KEY_RSHIFT, ModManager.KEY_CATEGORY);

	// Direct references for the mixins, which need a specific mod rather than a lookup.
	@Getter private final OldAnimationsMod oldAnimations;
	@Getter private final ItemPhysicsMod itemPhysics;
	@Getter private final AutoGgMod autoGg;
	@Getter private final FreelookMod freelook;
	@Getter private final MatchaTagMod matchaTag;
	@Getter @Nullable
	private RealtimeServerClient realtimeClient;

	private MatchaClient(File gameDirectory) {
		LoadingProgress.set("Reading configuration", 0.2f);

		this.modManager = new ModManager(gameDirectory);

		// HUD readouts.
		LoadingProgress.set("Loading HUD mods", 0.3f);

		this.modManager.register(new FpsMod(), true);
		this.modManager.register(new CpsMod(), false);
		this.modManager.register(new PositionMod(), false);
		this.modManager.register(new ClockMod(), false);
		this.modManager.register(new PingMod(), false);
		this.modManager.register(new KeystrokesMod(), false);
		this.modManager.register(new ArmorStatusMod(), false);
		this.modManager.register(new PotionStatusMod(), false);
		this.modManager.register(new ToggleSprintMod(), false);
		this.modManager.register(new CurrentServerMod(), false);

		// Behaviour.
		LoadingProgress.set("Loading mods", 0.45f);

		this.oldAnimations = this.modManager.register(new OldAnimationsMod(), true);
		this.itemPhysics = this.modManager.register(new ItemPhysicsMod(), false);
		this.autoGg = this.modManager.register(new AutoGgMod(), false);
		this.modManager.register(new AutoTipMod(), false);
		this.freelook = this.modManager.register(new FreelookMod(), true);
		this.matchaTag = this.modManager.register(new MatchaTagMod(), true);
	}

	/** Builds the client. Safe to call only once; later calls are ignored. */
	public static void initialize() {
		if (instance != null) return;

		File gameDirectory = LaunchEnvironment.gameDirectory != null
				? LaunchEnvironment.gameDirectory
				: new File(".");

		instance = new MatchaClient(gameDirectory);

		instance.finishInitializing();
	}

	private void finishInitializing() {
		ServerDetector.preload();

		Minecraft minecraft = Minecraft.getMinecraft();

		try {
			this.realtimeClient = new RealtimeServerClient(
				java.net.URI.create("wss://localhost:8443/"),

				// The realtime server runs on a self-signed development certificate, which the
				// JVM's default trust store has no reason to trust (it isn't a public CA). This
				// trusts exactly that bundled certificate instead of disabling validation.
				RealtimeServerTrust.build(),

				// Called after the realtime server sends its authentication challenge.
				serverId -> minecraft.getSessionService().joinServer(
					minecraft.getSession().getProfile(),
					minecraft.getSession().getToken(),
					serverId
				),

				new RealtimeServerListener() {
					@Override
					public void onAuthenticated(AuthSuccess authenticated) {
						System.out.println(
							"Realtime authenticated as " + authenticated.getUsername()
						);
					}

					@Override
					public void onAuthWarning(Exception cause) {

					}

					@Override
					public void onDirectMessage(DirectMessageEvent message) {
						// This callback runs on a networking thread.
						// Schedule Minecraft state or GUI changes onto its main thread.
						minecraft.addScheduledTask(() -> System.out.println(message.getFromUsername() + ": " + message.getMessage()));
					}

					@Override
					public void onServerError(RealtimeServerException error) {
						System.err.println(
							"Realtime server error " + error.getCode() + ": " + error.getMessage()
						);
					}

					@Override
					public void onDisconnected(Throwable cause) {
						if (cause != null) {
							cause.printStackTrace();
						}
					}
				}
			);

			System.out.println("Connecting to realtime backend...");

			this.realtimeClient.connect(
				minecraft.getSession().getUsername(),
				minecraft.getSession().getProfile().getId().toString()
			).whenComplete((authenticated, throwable) -> {
				if (throwable != null) {
					System.err.println("Failed to connect to realtime server");
					throwable.printStackTrace();
				}
			});
		} catch (Exception exception) {
			this.realtimeClient = null;

			exception.printStackTrace();
		}
	}

	/**
	 * Registers key bindings with the vanilla controls screen. Must run on the render thread
	 * after {@code GameSettings} exists.
	 */
	public void registerKeyBindings() {
		GameSettings settings = Minecraft.getMinecraft().gameSettings;

		if (settings == null) return;

		settings.keyBindings = ArrayUtils.add(settings.keyBindings, this.openMenuKey);

		for (KeyBinding binding : this.modManager.getKeyBindings()) {
			settings.keyBindings = ArrayUtils.add(settings.keyBindings, binding);
		}
	}

	public void tick() {
		this.modManager.tick();
	}

	public void shutdown() {
		this.modManager.shutdown();
	}
}
