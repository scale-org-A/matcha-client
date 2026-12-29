package matchaclient.client.mod.config;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/**
 * Debounces config writes onto a single background thread.
 *
 * <p>Settings save on every change, but a slider drag produces a change per frame. Each
 * config's pending write is coalesced so only the final value reaches the disk, and the work
 * happens off the render thread.
 */
public final class ConfigSaver {
	static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static final long DEBOUNCE_MILLIS = 250L;

	private static final ScheduledExecutorService EXECUTOR = Executors.newSingleThreadScheduledExecutor(runnable -> {
		Thread thread = new Thread(runnable, "matcha-config-saver");
		// Daemon so a pending write can never hold the game open; shutdown() flushes properly.
		thread.setDaemon(true);

		return thread;
	});

	/** How to read each config's enabled flag at write time. */
	private static final Map<ModConfig, BooleanSupplier> ENABLED_SUPPLIERS = new HashMap<>();
	private static final Map<ModConfig, ScheduledFuture<?>> PENDING = new HashMap<>();

	private ConfigSaver() {
	}

	/**
	 * Registers how to read a config's enabled state. Must be called before the config can be
	 * queued, which {@code AbstractMod} does at construction.
	 */
	public static synchronized void register(ModConfig config, BooleanSupplier enabledSupplier) {
		ENABLED_SUPPLIERS.put(config, enabledSupplier);
	}

	/** Schedules a write, replacing any write already pending for this config. */
	public static synchronized void queue(ModConfig config) {
		ScheduledFuture<?> existing = PENDING.get(config);

		if (existing != null) {
			existing.cancel(false);
		}

		PENDING.put(config, EXECUTOR.schedule(() -> write(config), DEBOUNCE_MILLIS, TimeUnit.MILLISECONDS));
	}

	private static void write(ModConfig config) {
		BooleanSupplier enabled;

		synchronized (ConfigSaver.class) {
			PENDING.remove(config);
			enabled = ENABLED_SUPPLIERS.get(config);
		}

		config.saveNow(enabled != null && enabled.getAsBoolean());
	}

	/**
	 * Flushes every pending write and stops the thread. Called during shutdown so nothing
	 * queued in the last moments is lost.
	 */
	public static void shutdown() {
		Map<ModConfig, ScheduledFuture<?>> outstanding;

		synchronized (ConfigSaver.class) {
			outstanding = new HashMap<>(PENDING);
			PENDING.clear();
		}

		for (Map.Entry<ModConfig, ScheduledFuture<?>> entry : outstanding.entrySet()) {
			entry.getValue().cancel(false);

			BooleanSupplier enabled;

			synchronized (ConfigSaver.class) {
				enabled = ENABLED_SUPPLIERS.get(entry.getKey());
			}

			entry.getKey().saveNow(enabled != null && enabled.getAsBoolean());
		}

		EXECUTOR.shutdown();

		try {
			EXECUTOR.awaitTermination(2L, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
