use serde::{Deserialize, Serialize};

const REPO: &str = "lllincoln/matcha-client";

#[derive(Debug, Deserialize)]
struct GithubAsset {
    name: String,
    browser_download_url: String,
}

#[derive(Debug, Deserialize)]
struct GithubRelease {
    tag_name: String,
    draft: bool,
    prerelease: bool,
    assets: Vec<GithubAsset>,
}

#[derive(Debug, Serialize, Deserialize, Clone, Copy, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum Channel {
    Release,
    PreRelease,
}

#[derive(Debug, Serialize, Deserialize, Clone)]
pub struct ReleaseInfo {
    pub version: String,
    pub channel: Channel,
    pub client_jar_url: String,
    pub manifest_url: String,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ChannelAvailability {
    pub has_release: bool,
    pub has_prerelease: bool,
}

/// Lists which channels currently have an installable release, so the UI can default to "Release"
/// only when one actually exists (falling back to "Pre-release" otherwise) and grey out the option
/// that has nothing to install.
pub fn fetch_channel_availability() -> Result<ChannelAvailability, String> {
    let releases = list_installable_releases()?;

    Ok(ChannelAvailability {
        has_release: releases.iter().any(|r| !r.prerelease),
        has_prerelease: releases.iter().any(|r| r.prerelease),
    })
}

pub fn fetch_release(channel: Channel) -> Result<ReleaseInfo, String> {
    let releases = list_installable_releases()?;

    let release = releases
        .iter()
        .find(|r| match channel {
            Channel::Release => !r.prerelease,
            Channel::PreRelease => r.prerelease,
        })
        .ok_or_else(|| {
            match channel {
                Channel::Release => "No release build is available yet.",
                Channel::PreRelease => "No pre-release build is available.",
            }
            .to_string()
        })?;

    let client_jar_url = release
        .assets
        .iter()
        .find(|a| a.name == "client.jar")
        .map(|a| a.browser_download_url.clone())
        .expect("checked in list_installable_releases");

    let manifest_url = release
        .assets
        .iter()
        .find(|a| a.name == "manifest.json")
        .map(|a| a.browser_download_url.clone())
        .expect("checked in list_installable_releases");

    // Client releases are tagged client-vX.Y.Z (see .github/workflows/client-release.yml);
    // installer-vX.Y.Z tags belong to the installer's own releases and are never reached here
    // since list_installable_releases already filters to releases carrying client.jar/manifest.json.
    let version = release
        .tag_name
        .strip_prefix("client-v")
        .unwrap_or(&release.tag_name)
        .to_string();

    Ok(ReleaseInfo {
        version,
        channel,
        client_jar_url,
        manifest_url,
    })
}

/// GitHub returns releases newest-first, so the first match per channel is the latest one.
fn list_installable_releases() -> Result<Vec<GithubRelease>, String> {
    let url = format!("https://api.github.com/repos/{REPO}/releases?per_page=20");

    let releases: Vec<GithubRelease> = ureq::get(&url)
        .set("User-Agent", "matcha-installer")
        .set("Accept", "application/vnd.github+json")
        .call()
        .map_err(|e| format!("Failed to reach GitHub: {e}"))?
        .into_json()
        .map_err(|e| format!("Failed to parse GitHub response: {e}"))?;

    Ok(releases
        .into_iter()
        .filter(|r| {
            !r.draft
                && r.tag_name.starts_with("client-v")
                && r.assets.iter().any(|a| a.name == "client.jar")
                && r.assets.iter().any(|a| a.name == "manifest.json")
        })
        .collect())
}

/// Downloads `url`, calling `on_progress(bytes_read, total_bytes)` as chunks arrive so the caller
/// can render a determinate percentage. `total_bytes` is 0 when the server didn't send a
/// Content-Length -- callers should treat that as "unknown" rather than "0% forever".
pub fn download_with_progress(
    url: &str,
    mut on_progress: impl FnMut(u64, u64),
) -> Result<Vec<u8>, String> {
    let response = ureq::get(url)
        .set("User-Agent", "matcha-installer")
        .call()
        .map_err(|e| format!("Failed to download {url}: {e}"))?;

    let total: u64 = response
        .header("Content-Length")
        .and_then(|v| v.parse().ok())
        .unwrap_or(0);

    let mut buf = Vec::new();
    let mut reader = response.into_reader();
    let mut chunk = [0u8; 64 * 1024];
    let mut read_total: u64 = 0;

    loop {
        let n = std::io::Read::read(&mut reader, &mut chunk)
            .map_err(|e| format!("Failed to read download body: {e}"))?;

        if n == 0 {
            break;
        }

        buf.extend_from_slice(&chunk[..n]);
        read_total += n as u64;
        on_progress(read_total, total);
    }

    Ok(buf)
}
