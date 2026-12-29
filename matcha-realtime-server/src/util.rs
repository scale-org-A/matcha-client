use rand::RngCore;

pub fn valid_username(s: &str) -> bool {
    if s.is_empty() || s.chars().count() > 16 {
        return false;
    }

    s.chars()
        .all(|c| c.is_ascii_alphanumeric() || c == '_')
}

pub fn normalize_uuid(s: &str) -> Result<String, &'static str> {
    let s: String = s.trim().chars().filter(|&c| c != '-').collect();
    let s = s.to_lowercase();

    if s.len() != 32 {
        return Err("uuid length");
    }

    if hex::decode(&s).is_err() {
        return Err("invalid uuid hex");
    }

    Ok(s)
}

pub fn normalize_identity(v: &str) -> Result<String, &'static str> {
    let v = v.trim();

    if valid_username(v) {
        return Ok(v.to_lowercase());
    }

    normalize_uuid(v)
}

pub fn valid_message(s: &str) -> bool {
    if s.is_empty() || s.as_bytes().len() > 4096 {
        return false;
    }

    s.chars().all(|r| r == '\n' || r == '\t' || !(r < '\u{20}' || r == '\u{7f}'))
}

pub fn random_id() -> String {
    let mut buf = [0u8; 24];
    rand::thread_rng().fill_bytes(&mut buf);
    base64::Engine::encode(&base64::engine::general_purpose::URL_SAFE_NO_PAD, buf)
}

/// Resolves the client's real IP, preferring proxy-supplied headers (e.g. Cloudflare's
/// `CF-Connecting-IP`) over the socket address, since the server is expected to run behind a
/// reverse proxy where `addr` is always the proxy's own address. Falls back to `X-Real-IP`
/// and `X-Forwarded-For` (its first, left-most hop) for other proxies, and finally to the raw
/// socket address if none of the headers are present or parse as a valid IP.
pub fn remote_ip(addr: std::net::SocketAddr, headers: &axum::http::HeaderMap) -> String {
    if let Some(ip) = header_ip(headers, "cf-connecting-ip") {
        return ip;
    }

    if let Some(ip) = header_ip(headers, "x-real-ip") {
        return ip;
    }

    if let Some(forwarded_for) = headers
        .get("x-forwarded-for")
        .and_then(|v| v.to_str().ok())
    {
        if let Some(first) = forwarded_for.split(',').next() {
            if let Ok(parsed) = first.trim().parse::<std::net::IpAddr>() {
                return parsed.to_string();
            }
        }
    }

    addr.ip().to_string()
}

fn header_ip(headers: &axum::http::HeaderMap, name: &str) -> Option<String> {
    headers
        .get(name)
        .and_then(|v| v.to_str().ok())
        .and_then(|v| v.trim().parse::<std::net::IpAddr>().ok())
        .map(|ip| ip.to_string())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn addr() -> std::net::SocketAddr {
        "10.0.0.1:1234".parse().unwrap()
    }

    #[test]
    fn remote_ip_prefers_cf_connecting_ip() {
        let mut headers = axum::http::HeaderMap::new();
        headers.insert("cf-connecting-ip", "1.2.3.4".parse().unwrap());
        headers.insert("x-forwarded-for", "5.6.7.8".parse().unwrap());

        assert_eq!(remote_ip(addr(), &headers), "1.2.3.4");
    }

    #[test]
    fn remote_ip_falls_back_to_x_forwarded_for_first_hop() {
        let mut headers = axum::http::HeaderMap::new();
        headers.insert("x-forwarded-for", "5.6.7.8, 9.9.9.9".parse().unwrap());

        assert_eq!(remote_ip(addr(), &headers), "5.6.7.8");
    }

    #[test]
    fn remote_ip_falls_back_to_socket_addr_without_headers() {
        let headers = axum::http::HeaderMap::new();

        assert_eq!(remote_ip(addr(), &headers), "10.0.0.1");
    }

    #[test]
    fn remote_ip_ignores_unparsable_header() {
        let mut headers = axum::http::HeaderMap::new();
        headers.insert("cf-connecting-ip", "not-an-ip".parse().unwrap());

        assert_eq!(remote_ip(addr(), &headers), "10.0.0.1");
    }

    #[test]
    fn username_validation() {
        assert!(valid_username("Notch_1"));
        assert!(!valid_username(""));
        assert!(!valid_username("this_username_is_way_too_long"));
        assert!(!valid_username("bad name"));
    }

    #[test]
    fn uuid_normalization() {
        assert_eq!(
            normalize_uuid("069a79f4-44e9-4726-a5be-fca90e38aaf5").unwrap(),
            "069a79f444e94726a5befca90e38aaf5"
        );
        assert!(normalize_uuid("not-a-uuid").is_err());
    }

    #[test]
    fn message_validation() {
        assert!(valid_message("hello\nworld"));
        assert!(!valid_message(""));
        assert!(!valid_message(&"x".repeat(4097)));
        assert!(!valid_message("bad\u{7f}char"));
    }
}
