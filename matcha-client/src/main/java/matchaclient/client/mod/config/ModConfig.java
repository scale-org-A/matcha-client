package matchaclient.client.mod.config;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import lombok.Getter;

/**
 * The persisted configuration of a single mod: its enabled flag plus every
 * {@link Setting}-annotated field.
 *
 * <p>Discovery walks the class hierarchy, so settings inherited from a shared base (the HUD
 * text template, for instance) are picked up alongside the mod's own. Any write through a
 * {@link SettingHandle} queues a debounced save, so dragging a slider does not thrash the disk.
 */
public final class ModConfig {
	@Getter private final String modId;
	@Getter private final File file;

	private final Map<String, SettingHandle> handles = new LinkedHashMap<>();

	/** Group holders whose settings persist but are not shown in the settings menu. */
	private final Set<Object> hiddenGroupOwners = Collections.newSetFromMap(new IdentityHashMap<>());

	/** Called whenever a setting changes, after the value has been written. */
	private Runnable changeCallback;

	public ModConfig(String modId, File directory, Object owner) {
		this.modId = modId;
		this.file = new File(directory, modId + ".json");

		discover(owner);
	}

	/**
	 * Collects annotated fields from the whole hierarchy. Superclass fields are gathered
	 * first so a subclass redeclaring an id wins.
	 */
	private void discover(Object owner) {
		List<SettingHandle> collected = new ArrayList<>();

		collectFrom(owner, collected, true);
		collected.sort(Comparator.comparingInt(SettingHandle::getOrder));

		for (SettingHandle handle : collected) {
			this.handles.put(handle.getId(), handle);
		}
	}

	/**
	 * Gathers annotated fields from an object's whole hierarchy, descending one level into
	 * any {@link SettingGroup} holder. Superclass fields come first so a subclass redeclaring
	 * an id wins.
	 */
	private void collectFrom(Object owner, List<SettingHandle> collected, boolean descend) {
		List<Class<?>> hierarchy = new ArrayList<>();

		for (Class<?> type = owner.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
			hierarchy.add(type);
		}

		Collections.reverse(hierarchy);

		for (Class<?> type : hierarchy) {
			for (Field field : type.getDeclaredFields()) {
				if (field.isAnnotationPresent(Setting.class)) {
					SettingHandle handle = SettingHandle.create(owner, field);
					handle.setChangeListener(this::onSettingChanged);

					collected.add(handle);

					continue;
				}

				if (descend && field.isAnnotationPresent(SettingGroup.class)) {
					field.setAccessible(true);

					Object group;

					try {
						group = field.get(owner);
					} catch (IllegalAccessException e) {
						throw new IllegalStateException("could not read setting group " + field.getName(), e);
					}

					if (group != null) {
						// One level only: groups holding groups would make ids ambiguous.
						collectFrom(group, collected, false);

						if (!field.getAnnotation(SettingGroup.class).visible()) {
							this.hiddenGroupOwners.add(group);
						}
					}
				}
			}
		}
	}

	private void onSettingChanged() {
		if (this.changeCallback != null) {
			this.changeCallback.run();
		}

		ConfigSaver.queue(this);
	}

	public void setChangeCallback(Runnable callback) {
		this.changeCallback = callback;
	}

	public List<SettingHandle> getHandles() {
		return new ArrayList<>(this.handles.values());
	}

	public SettingHandle getHandle(String id) {
		return this.handles.get(id);
	}

	public boolean isEmpty() {
		return this.handles.isEmpty();
	}

	/**
	 * Whether a setting should be shown, honouring {@link Setting#visibleIf()}. A condition
	 * naming an unknown setting is treated as satisfied rather than hiding the control
	 * outright.
	 *
	 * <p>A bare setting id requires that setting to be on. {@code id=VALUE} requires an enum
	 * setting to hold a particular constant, and {@code id!=VALUE} requires that it does not;
	 * both accept several constants separated by {@code |}.
	 */
	public boolean isVisible(SettingHandle handle) {
		// Settings belonging to a hidden group persist but are edited elsewhere -- HUD
		// placement, for instance, is adjusted by dragging rather than through the menu.
		if (this.hiddenGroupOwners.contains(handle.getOwner())) return false;

		String condition = handle.getVisibleIf();

		if (condition == null || condition.isEmpty()) return true;

		boolean negated = condition.contains("!=");
		int separator = condition.indexOf(negated ? "!=" : "=");

		if (separator < 0) {
			SettingHandle dependency = this.handles.get(condition);

			return dependency == null || dependency.getBoolean();
		}

		SettingHandle dependency = this.handles.get(condition.substring(0, separator).trim());

		if (dependency == null) return true;

		String current = dependency.getString();
		boolean matched = false;

		for (String expected : condition.substring(separator + (negated ? 2 : 1)).split("\\|")) {
			if (expected.trim().equals(current)) {
				matched = true;
				break;
			}
		}

		return negated != matched;
	}

	// --- Persistence ------------------------------------------------------------------

	public JsonObject serialize(boolean enabled) {
		JsonObject root = new JsonObject();
		root.addProperty("enabled", enabled);

		JsonObject settings = new JsonObject();

		for (SettingHandle handle : this.handles.values()) {
			settings.add(handle.getId(), handle.serialize());
		}

		root.add("settings", settings);

		return root;
	}

	/**
	 * Restores from disk.
	 *
	 * @return the saved enabled flag, or {@code fallback} when there is no saved state
	 */
	public boolean load(boolean fallback) {
		if (!this.file.isFile()) return fallback;

		try (Reader reader = Files.newBufferedReader(this.file.toPath(), StandardCharsets.UTF_8)) {
			JsonElement parsed = new JsonParser().parse(reader);

			if (!parsed.isJsonObject()) return fallback;

			JsonObject root = parsed.getAsJsonObject();

			if (root.has("settings") && root.get("settings").isJsonObject()) {
				JsonObject settings = root.getAsJsonObject("settings");

				for (SettingHandle handle : this.handles.values()) {
					if (!settings.has(handle.getId())) continue;

					try {
						handle.deserialize(settings.get(handle.getId()));
					} catch (RuntimeException e) {
						// One malformed entry should not discard the rest of the file; the
						// field keeps its default.
						System.err.println("matcha: bad value for " + this.modId + "." + handle.getId()
								+ ": " + e.getMessage());
					}
				}
			}

			return root.has("enabled") ? root.get("enabled").getAsBoolean() : fallback;
		} catch (IOException | RuntimeException e) {
			System.err.println("matcha: could not read config " + this.file + ": " + e.getMessage());

			return fallback;
		}
	}

	/** Writes immediately. Callers normally let {@link ConfigSaver} debounce instead. */
	public void saveNow(boolean enabled) {
		try {
			File directory = this.file.getParentFile();

			if (directory != null && !directory.isDirectory() && !directory.mkdirs()) {
				System.err.println("matcha: could not create config directory " + directory);
				return;
			}

			try (Writer writer = Files.newBufferedWriter(this.file.toPath(), StandardCharsets.UTF_8)) {
				ConfigSaver.GSON.toJson(serialize(enabled), writer);
			}
		} catch (IOException e) {
			System.err.println("matcha: could not write config " + this.file + ": " + e.getMessage());
		}
	}
}
