use serde_json::{json, Map, Value};
use std::fs;
use std::path::{Path, PathBuf};
use std::time::{SystemTime, UNIX_EPOCH};

const PROFILE_NAME: &str = "Matcha Client";
const PROFILE_ICON: &str = "Furnace";
const LIBRARY_GROUP: &str = "matchaclient";
const LIBRARY_ARTIFACT: &str = "client";

// Matches matcha-client/build.gradle.kts's extraLibrary("optifine:OptiFine:1.8.9_HD_U_M5"): this
// jar is expected to already be in the launcher's libraries directory, not merged into client.jar.
const OPTIFINE_COORDINATE: &str = "optifine:OptiFine:1.8.9_HD_U_M5";

const PROFILE_FILE_NAMES: [&str; 2] = [
    "launcher_profiles.json",
    "launcher_profiles_microsoft_store.json",
];

/// Mirrors ClientConfiguration#defaultLauncherDirectory: the official launcher's per-OS install location.
pub fn default_minecraft_dir() -> Result<PathBuf, String> {
    if cfg!(target_os = "windows") {
        let appdata = std::env::var("APPDATA").map_err(|_| "APPDATA is not set".to_string())?;
        Ok(PathBuf::from(appdata).join(".minecraft"))
    } else if cfg!(target_os = "macos") {
        let home = dirs::home_dir().ok_or("Could not determine home directory")?;
        Ok(home.join("Library/Application Support/minecraft"))
    } else {
        let home = dirs::home_dir().ok_or("Could not determine home directory")?;
        Ok(home.join(".minecraft"))
    }
}

fn version_id_of(manifest: &Value) -> Result<String, String> {
    manifest
        .get("id")
        .and_then(Value::as_str)
        .filter(|s| !s.is_empty())
        .map(str::to_string)
        .ok_or_else(|| "Version manifest has no \"id\"".to_string())
}

/// Mirrors InstallToLauncherTask#libraryPathOf: group:name:version[:classifier] ->
/// group/name/version/name-version[-classifier].jar
fn library_path_of(coordinate: &str) -> Result<PathBuf, String> {
    let parts: Vec<&str> = coordinate.split(':').collect();

    if parts.len() < 3 {
        return Err(format!(
            "Library coordinate '{coordinate}' is not of the form group:name:version[:classifier]"
        ));
    }

    let group = parts[0];
    let name = parts[1];
    let version = parts[2];
    let classifier = parts.get(3);

    let file_name = match classifier {
        Some(c) => format!("{name}-{version}-{c}.jar"),
        None => format!("{name}-{version}.jar"),
    };

    let mut path = PathBuf::new();
    for segment in group.split('.') {
        path.push(segment);
    }
    path.push(name);
    path.push(version);
    path.push(file_name);

    Ok(path)
}

fn iso_8601_now() -> String {
    // launcher_profiles.json expects e.g. "2024-01-01T12:00:00.000Z"; format manually to avoid
    // pulling in a chrono dependency just for one timestamp.
    let now = SystemTime::now().duration_since(UNIX_EPOCH).unwrap();
    let secs = now.as_secs();
    let millis = now.subsec_millis();

    let days = secs / 86400;
    let time_of_day = secs % 86400;
    let hour = time_of_day / 3600;
    let minute = (time_of_day % 3600) / 60;
    let second = time_of_day % 60;

    // Civil-from-days (Howard Hinnant's algorithm) to turn a day count since epoch into y/m/d.
    let z = days as i64 + 719468;
    let era = if z >= 0 { z } else { z - 146096 } / 146097;
    let doe = (z - era * 146097) as u64;
    let yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
    let year_of_era = yoe as i64 + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let day = doy - (153 * mp + 2) / 5 + 1;
    let month = if mp < 10 { mp + 3 } else { mp - 9 };
    let year = if month <= 2 { year_of_era + 1 } else { year_of_era };

    format!("{year:04}-{month:02}-{day:02}T{hour:02}:{minute:02}:{second:02}.{millis:03}Z")
}

pub struct InstallProgress<'a> {
    pub on_percent: &'a dyn Fn(u8),
}

pub fn install(
    minecraft_dir: &Path,
    manifest_bytes: &[u8],
    client_jar_bytes: &[u8],
    library_version: &str,
    optifine_jar_bytes: Option<&[u8]>,
    progress: &InstallProgress,
) -> Result<(), String> {
    if !minecraft_dir.is_dir() {
        return Err(format!(
            "No Minecraft installation found at {}. Launch the official Minecraft launcher at least once first.",
            minecraft_dir.display()
        ));
    }

    let manifest: Value = serde_json::from_slice(manifest_bytes)
        .map_err(|e| format!("Failed to parse manifest.json: {e}"))?;
    let version_id = version_id_of(&manifest)?;

    // Local file I/O is fast enough that byte-level progress isn't meaningful; instead the
    // "installing" phase advances in fixed steps, one per unit of work, so the UI still animates.
    let steps: u8 = if optifine_jar_bytes.is_some() { 3 } else { 2 };
    let mut step = 0u8;
    let mut advance = |progress: &InstallProgress| {
        step += 1;
        (progress.on_percent)(((step as u16 * 100) / steps as u16) as u8);
    };

    install_version_json(minecraft_dir, &version_id, manifest_bytes)?;
    install_library(minecraft_dir, library_version, client_jar_bytes)?;
    advance(progress);

    if let Some(jar_bytes) = optifine_jar_bytes {
        install_optifine_library(minecraft_dir, jar_bytes)?;
        advance(progress);
    }

    install_profile(minecraft_dir, &version_id)?;
    advance(progress);

    Ok(())
}

fn install_version_json(minecraft_dir: &Path, version_id: &str, manifest_bytes: &[u8]) -> Result<(), String> {
    let dest_dir = minecraft_dir.join("versions").join(version_id);
    fs::create_dir_all(&dest_dir).map_err(|e| format!("Failed to create {}: {e}", dest_dir.display()))?;

    let dest = dest_dir.join(format!("{version_id}.json"));
    fs::write(&dest, manifest_bytes).map_err(|e| format!("Failed to write {}: {e}", dest.display()))?;

    Ok(())
}

fn install_library(minecraft_dir: &Path, library_version: &str, client_jar_bytes: &[u8]) -> Result<(), String> {
    let coordinate = format!("{LIBRARY_GROUP}:{LIBRARY_ARTIFACT}:{library_version}");
    write_library_jar(minecraft_dir, &coordinate, client_jar_bytes)
}

pub fn install_optifine_library(minecraft_dir: &Path, jar_bytes: &[u8]) -> Result<(), String> {
    write_library_jar(minecraft_dir, OPTIFINE_COORDINATE, jar_bytes)
}

fn write_library_jar(minecraft_dir: &Path, coordinate: &str, jar_bytes: &[u8]) -> Result<(), String> {
    let relative = library_path_of(coordinate)?;
    let dest = minecraft_dir.join("libraries").join(relative);

    if let Some(parent) = dest.parent() {
        fs::create_dir_all(parent).map_err(|e| format!("Failed to create {}: {e}", parent.display()))?;
    }

    fs::write(&dest, jar_bytes).map_err(|e| format!("Failed to write {}: {e}", dest.display()))?;

    Ok(())
}

/// Mirrors InstallToLauncherTask#installProfile: adds/updates a profile keyed by name, leaving every
/// other profile and launcher setting untouched, and keeps one backup of the pre-install file.
fn install_profile(minecraft_dir: &Path, version_id: &str) -> Result<(), String> {
    let mut profiles_file: Option<PathBuf> = None;

    for candidate in PROFILE_FILE_NAMES {
        let path = minecraft_dir.join(candidate);
        if path.exists() {
            profiles_file = Some(path);
            break;
        }
    }

    let profiles_file = match profiles_file {
        Some(p) => p,
        None => {
            // No launcher_profiles.json yet: the version is installed, but there's nothing to patch.
            // Launching the official launcher once will create the file.
            return Ok(());
        }
    };

    let backup = profiles_file.with_file_name(format!(
        "{}.matcha-backup",
        profiles_file.file_name().unwrap().to_string_lossy()
    ));

    if !backup.exists() {
        fs::copy(&profiles_file, &backup).map_err(|e| format!("Failed to back up profiles file: {e}"))?;
    }

    let json_text = fs::read_to_string(&profiles_file)
        .map_err(|e| format!("Failed to read {}: {e}", profiles_file.display()))?;
    let mut root: Value =
        serde_json::from_str(&json_text).map_err(|e| format!("Failed to parse launcher_profiles.json: {e}"))?;

    let root_obj = root.as_object_mut().ok_or("launcher_profiles.json root is not an object")?;

    if !matches!(root_obj.get("profiles"), Some(Value::Object(_))) {
        root_obj.insert("profiles".to_string(), Value::Object(Map::new()));
    }

    let profiles = root_obj
        .get_mut("profiles")
        .and_then(Value::as_object_mut)
        .expect("just ensured profiles is an object");

    let now = iso_8601_now();

    let profile = profiles
        .entry(PROFILE_NAME.to_string())
        .or_insert_with(|| {
            json!({
                "created": now,
                "name": PROFILE_NAME,
                "type": "custom",
            })
        });

    let profile_obj = profile.as_object_mut().ok_or("profile entry is not an object")?;
    profile_obj.insert("icon".to_string(), json!(PROFILE_ICON));
    profile_obj.insert("lastVersionId".to_string(), json!(version_id));
    profile_obj.insert("lastUsed".to_string(), json!(now));

    let pretty = serde_json::to_string_pretty(&root).map_err(|e| format!("Failed to serialize profiles: {e}"))?;
    fs::write(&profiles_file, pretty).map_err(|e| format!("Failed to write {}: {e}", profiles_file.display()))?;

    Ok(())
}
