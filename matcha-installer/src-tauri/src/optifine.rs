use regex::Regex;

const BASE_URL: &str = "https://optifine.net";
const JAR_NAME: &str = "OptiFine_1.8.9_HD_U_M5.jar";

// optifine.net serves a plain "download" page to unknown clients, so identify as a browser --
// mirrors scripts/download_optifine.py's USER_AGENT.
const USER_AGENT: &str =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

/// Scrapes the signed /downloadx URL out of the /adloadx page for the configured jar, matching
/// download_optifine.py's resolve_download_url: the direct URL requires a server-generated `x`
/// signature that can't be hardcoded.
fn resolve_download_url() -> Result<String, String> {
    let ad_url = format!("{BASE_URL}/adloadx?f={JAR_NAME}");

    let page = ureq::get(&ad_url)
        .set("User-Agent", USER_AGENT)
        .call()
        .map_err(|e| format!("Failed to reach optifine.net: {e}"))?
        .into_string()
        .map_err(|e| format!("Failed to read optifine.net response: {e}"))?;

    let pattern = Regex::new(r#"href=["'](?P<url>(?:https?://optifine\.net/)?downloadx\?[^"']+)["']"#)
        .expect("valid regex");

    let captured = pattern
        .captures(&page)
        .and_then(|c| c.name("url"))
        .map(|m| m.as_str().to_string())
        .ok_or_else(|| {
            format!("No download link found on {ad_url}. optifine.net may have changed its page layout.")
        })?;

    let url = html_escape::decode_html_entities(&captured).into_owned();

    let url = if url.to_lowercase().starts_with("http") {
        url
    } else {
        format!("{BASE_URL}/{}", url.trim_start_matches('/'))
    };

    if !url.contains("x=") {
        return Err(format!("Download link {url} is missing the required 'x' signature."));
    }

    Ok(url)
}

/// Downloads the OptiFine jar bytes, mirroring download_optifine.py's download(): resolves the
/// signed URL, requests it with the adloadx page as Referer (required by /downloadx), and checks
/// the response actually looks like a jar before returning it. Reports byte progress as it reads.
pub fn download_optifine_jar(mut on_progress: impl FnMut(u64, u64)) -> Result<Vec<u8>, String> {
    let download_url = resolve_download_url()?;
    let referer = format!("{BASE_URL}/adloadx?f={JAR_NAME}");

    let response = ureq::get(&download_url)
        .set("User-Agent", USER_AGENT)
        .set("Referer", &referer)
        .call()
        .map_err(|e| format!("Failed to download OptiFine: {e}"))?;

    let total: u64 = response
        .header("Content-Length")
        .and_then(|v| v.parse().ok())
        .unwrap_or(0);

    let mut payload = Vec::new();
    let mut reader = response.into_reader();
    let mut chunk = [0u8; 64 * 1024];
    let mut read_total: u64 = 0;

    loop {
        let n = std::io::Read::read(&mut reader, &mut chunk)
            .map_err(|e| format!("Failed to read OptiFine download body: {e}"))?;

        if n == 0 {
            break;
        }

        payload.extend_from_slice(&chunk[..n]);
        read_total += n as u64;
        on_progress(read_total, total);
    }

    if payload.is_empty() {
        return Err(format!("Downloaded 0 bytes from {download_url}"));
    }

    if !payload.starts_with(b"PK") {
        let snippet_len = payload.len().min(200);
        let snippet = String::from_utf8_lossy(&payload[..snippet_len]);

        if snippet.to_lowercase().contains("not found") {
            return Err(format!(
                "optifine.net has no file named '{JAR_NAME}'. The pinned OptiFine version may need updating."
            ));
        }

        return Err(format!(
            "Response from {download_url} is not a jar ({} bytes). The signature may have expired -- try again.",
            payload.len()
        ));
    }

    Ok(payload)
}
