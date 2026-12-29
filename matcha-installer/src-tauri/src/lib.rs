mod github;
mod install;
mod launcher;
mod optifine;

use github::{Channel, ChannelAvailability, ReleaseInfo};
use serde::Serialize;
use std::path::PathBuf;
use tauri::Emitter;

#[derive(Serialize, Clone, Copy)]
#[serde(rename_all = "lowercase")]
enum Phase {
    Downloading,
    Installing,
}

#[derive(Serialize, Clone)]
struct ProgressPayload {
    phase: Phase,
    percent: u8,
}

#[tauri::command]
async fn check_channel_availability() -> Result<ChannelAvailability, String> {
    tauri::async_runtime::spawn_blocking(github::fetch_channel_availability)
        .await
        .map_err(|e| format!("Task failed: {e}"))?
}

#[tauri::command]
async fn check_release(channel: Channel) -> Result<ReleaseInfo, String> {
    tauri::async_runtime::spawn_blocking(move || github::fetch_release(channel))
        .await
        .map_err(|e| format!("Task failed: {e}"))?
}

#[tauri::command]
fn default_minecraft_dir() -> Result<String, String> {
    install::default_minecraft_dir().map(|p| p.display().to_string())
}

#[tauri::command]
async fn choose_minecraft_dir(app: tauri::AppHandle, current: String) -> Option<String> {
    use tauri_plugin_dialog::DialogExt;

    let (tx, rx) = std::sync::mpsc::channel();

    app.dialog()
        .file()
        .set_directory(current)
        .set_title("Choose Minecraft installation folder")
        .pick_folder(move |folder| {
            let _ = tx.send(folder);
        });

    rx.recv().ok().flatten().map(|f| f.to_string())
}

/// Returns true once the launcher process is confirmed running, false if the OS accepted the
/// launch request but the process couldn't be confirmed within launcher's timeout (not an error --
/// the caller decides how to present "launched but unconfirmed" to the user).
#[tauri::command]
async fn launch_minecraft_launcher() -> Result<bool, String> {
    tauri::async_runtime::spawn_blocking(launcher::launch_minecraft_launcher)
        .await
        .map_err(|e| format!("Task failed: {e}"))?
}

#[tauri::command]
async fn install_client(
    app: tauri::AppHandle,
    minecraft_dir: String,
    release: ReleaseInfo,
    install_optifine: bool,
) -> Result<(), String> {
    tauri::async_runtime::spawn_blocking(move || {
        run_install(&app, minecraft_dir, release, install_optifine)
    })
    .await
    .map_err(|e| format!("Task failed: {e}"))?
}

// Downloading is the vast majority of the wall-clock time (network I/O over local disk writes),
// so it gets 90% of the overall bar; installing (fast local file I/O) gets the remaining 10%.
const DOWNLOAD_WEIGHT: u32 = 90;
const INSTALL_WEIGHT: u32 = 10;

/// The actual download-then-install work. Runs on a blocking thread (spawned by install_client)
/// rather than the async runtime's own worker threads, since it's a long chain of blocking
/// ureq/fs calls -- running it inline on a tauri::command would stall the event loop that also
/// delivers the progress events this function emits, freezing the whole UI until it returned.
fn run_install(
    app: &tauri::AppHandle,
    minecraft_dir: String,
    release: ReleaseInfo,
    install_optifine: bool,
) -> Result<(), String> {
    // percent_in_phase is 0-100 within whichever phase is currently running; it's rescaled here
    // into the phase's overall share (DOWNLOAD_WEIGHT or INSTALL_WEIGHT) so the single progress
    // bar the UI renders reflects real overall completion instead of resetting per phase.
    let emit = |phase: Phase, percent_in_phase: u8| {
        let overall = match phase {
            Phase::Downloading => (percent_in_phase as u32 * DOWNLOAD_WEIGHT) / 100,
            Phase::Installing => {
                DOWNLOAD_WEIGHT + (percent_in_phase as u32 * INSTALL_WEIGHT) / 100
            }
        };
        let _ = app.emit(
            "install-progress",
            ProgressPayload {
                phase,
                percent: overall.min(100) as u8,
            },
        );
    };

    // Each download task gets an equal slice of the 0-100% downloading phase; within a task, the
    // slice fills according to that download's own byte progress (or jumps to 100% of its slice
    // if the server didn't send a Content-Length, since there's nothing finer to report).
    let download_tasks = if install_optifine { 3 } else { 2 };
    let slice = 100 / download_tasks;

    let report_download = |task_index: u32, done: u64, total: u64| {
        let within_task = if total > 0 {
            ((done as f64 / total as f64) * slice as f64) as u32
        } else {
            slice as u32
        };
        emit(
            Phase::Downloading,
            (task_index * slice as u32 + within_task).min(100) as u8,
        );
    };

    let manifest_bytes =
        github::download_with_progress(&release.manifest_url, |done, total| report_download(0, done, total))?;

    let client_jar_bytes =
        github::download_with_progress(&release.client_jar_url, |done, total| report_download(1, done, total))?;

    let optifine_jar_bytes = if install_optifine {
        Some(optifine::download_optifine_jar(|done, total| {
            report_download(2, done, total)
        })?)
    } else {
        None
    };

    emit(Phase::Downloading, 100);

    let progress = install::InstallProgress {
        on_percent: &|percent| emit(Phase::Installing, percent),
    };

    install::install(
        &PathBuf::from(minecraft_dir),
        &manifest_bytes,
        &client_jar_bytes,
        &release.version,
        optifine_jar_bytes.as_deref(),
        &progress,
    )?;

    emit(Phase::Installing, 100);
    Ok(())
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .plugin(tauri_plugin_opener::init())
        .plugin(tauri_plugin_dialog::init())
        .invoke_handler(tauri::generate_handler![
            check_channel_availability,
            check_release,
            default_minecraft_dir,
            choose_minecraft_dir,
            install_client,
            launch_minecraft_launcher
        ])
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}
