use std::process::Command;
use std::thread;
use std::time::Duration;

/// How long to wait, and how the process is checked for on each OS, before treating "the launch
/// request was accepted" as "the launcher actually started" -- both `cmd /C start` and `open -a`
/// return success as soon as the OS hands the request off, before the target process necessarily
/// exists, so a short poll afterwards is the only way to catch it silently failing to start.
const LAUNCH_CONFIRM_TIMEOUT: Duration = Duration::from_secs(4);
const LAUNCH_CONFIRM_POLL_INTERVAL: Duration = Duration::from_millis(250);

/// Launches the official Minecraft Launcher app (not the raw client jar this installer sets up --
/// the launcher is what reads the version/profile files install.rs just wrote). There's no single
/// cross-platform way to do this, so each OS gets its own strategy, falling back through a few
/// candidates before giving up with an actionable error.
///
/// The returned bool is best-effort confirmation that the launcher process actually came up
/// afterwards -- Ok(false) means the OS accepted the launch request (so this isn't reported as an
/// error) but the launcher process couldn't be confirmed running within LAUNCH_CONFIRM_TIMEOUT.
pub fn launch_minecraft_launcher() -> Result<bool, String> {
    #[cfg(target_os = "windows")]
    {
        launch_windows()
    }

    #[cfg(target_os = "macos")]
    {
        launch_macos()
    }

    #[cfg(all(unix, not(target_os = "macos")))]
    {
        launch_linux()
    }
}

fn poll_until<F: Fn() -> bool>(is_running: F) -> bool {
    let deadline = std::time::Instant::now() + LAUNCH_CONFIRM_TIMEOUT;

    while std::time::Instant::now() < deadline {
        if is_running() {
            return true;
        }
        thread::sleep(LAUNCH_CONFIRM_POLL_INTERVAL);
    }

    false
}

#[cfg(target_os = "windows")]
fn is_process_running(image_name: &str) -> bool {
    Command::new("tasklist")
        .args(["/FI", &format!("IMAGENAME eq {image_name}"), "/NH"])
        .output()
        .is_ok_and(|output| {
            String::from_utf8_lossy(&output.stdout).to_lowercase().contains(&image_name.to_lowercase())
        })
}

#[cfg(target_os = "windows")]
fn launch_windows() -> Result<bool, String> {
    // The official launcher registers the minecraft: URI scheme, which works for both the
    // Microsoft Store build and a standalone install without needing to know its install path.
    let uri_accepted = Command::new("cmd")
        .args(["/C", "start", "", "minecraft:"])
        .status()
        .is_ok_and(|status| status.success());

    // Fall back to the Microsoft Store package's AppsFolder alias, then the standalone installer's
    // default location under Program Files.
    let store_accepted = !uri_accepted
        && Command::new("explorer.exe")
            .arg("shell:AppsFolder\\Microsoft.4297127D64EC9!Minecraft")
            .status()
            .is_ok_and(|status| status.success());

    if uri_accepted || store_accepted {
        // Both the URI handler and the Store alias hand off to explorer.exe, which doesn't block
        // until the target starts, so confirm by polling for either known launcher process name.
        return Ok(poll_until(|| {
            is_process_running("MinecraftLauncher.exe") || is_process_running("Minecraft.exe")
        }));
    }

    let program_files_paths = [
        std::env::var("ProgramFiles(x86)").ok(),
        std::env::var("ProgramFiles").ok(),
    ];

    for base in program_files_paths.into_iter().flatten() {
        let candidate = std::path::Path::new(&base)
            .join("Minecraft Launcher")
            .join("MinecraftLauncher.exe");

        if candidate.is_file() {
            match Command::new(&candidate).spawn() {
                // A direct spawn gives us a live child handle -- if it's still alive, that alone
                // confirms the process started successfully, no polling needed.
                Ok(mut child) => {
                    thread::sleep(Duration::from_millis(300));
                    return Ok(matches!(child.try_wait(), Ok(None)));
                }
                Err(_) => continue,
            }
        }
    }

    Err("Couldn't find the Minecraft Launcher. Install it from https://www.minecraft.net/download".to_string())
}

#[cfg(target_os = "macos")]
fn is_process_running(app_name: &str) -> bool {
    Command::new("pgrep")
        .args(["-x", app_name])
        .status()
        .is_ok_and(|status| status.success())
}

#[cfg(target_os = "macos")]
fn launch_macos() -> Result<bool, String> {
    let opened = Command::new("open")
        .args(["-a", "Minecraft"])
        .status()
        .is_ok_and(|status| status.success())
        || (std::path::Path::new("/Applications/Minecraft.app").exists()
            && Command::new("open")
                .arg("/Applications/Minecraft.app")
                .status()
                .is_ok_and(|status| status.success()));

    if opened {
        // `open` hands off to launchd and returns immediately, so confirm the app process itself
        // came up rather than trusting the handoff succeeded.
        return Ok(poll_until(|| is_process_running("Minecraft")));
    }

    Err("Couldn't find the Minecraft Launcher. Install it from https://www.minecraft.net/download".to_string())
}

#[cfg(all(unix, not(target_os = "macos")))]
fn launch_linux() -> Result<bool, String> {
    // No standard install location on Linux -- the launcher is whatever's on PATH, named either
    // by Mojang's own binary or the common package/AppImage names distros and users tend to use.
    for candidate in ["minecraft-launcher", "minecraft-launcher-v2", "minecraft"] {
        if let Ok(mut child) = Command::new(candidate).spawn() {
            // A direct spawn gives us a live child handle -- if it's still alive shortly after,
            // that's already confirmation, no separate process-name polling needed.
            thread::sleep(Duration::from_millis(300));
            return Ok(matches!(child.try_wait(), Ok(None)));
        }
    }

    Err(
        "Couldn't find the Minecraft Launcher on your PATH. Install it from https://www.minecraft.net/download"
            .to_string(),
    )
}
