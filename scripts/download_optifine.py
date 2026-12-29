#!/usr/bin/env python3
"""
Downloads an OptiFine jar from optifine.net.

The direct /downloadx URL requires an `x` signature that the server generates per-request, so it
cannot be hardcoded: fetch /adloadx?f=<jar>, scrape the rendered <a href="downloadx?f=...&x=...">,
then download that. Uses only the standard library so it runs on a bare CI runner.
"""

import argparse
import html
import re
import sys
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path

BASE_URL = "https://optifine.net"
DEFAULT_JAR = "OptiFine_1.8.9_HD_U_M5.jar"

# optifine.net serves a plain "download" page to unknown clients, so identify as a browser.
USER_AGENT = (
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "
    "Chrome/126.0.0.0 Safari/537.36"
)

# Matches the download link in the adloadx page, capturing the whole query so the server-generated
# `x` signature is carried through verbatim rather than reconstructed.
DOWNLOAD_LINK = re.compile(
    r"""href=["'](?P<url>(?:https?://optifine\.net/)?downloadx\?[^"']+)["']""",
    re.IGNORECASE,
)


class OptiFineError(RuntimeError):
    pass


def _get(url: str, referer: str = None, timeout: int = 60) -> bytes:
    headers = {"User-Agent": USER_AGENT}

    if referer:
        # /downloadx rejects requests that did not come from the ad page.
        headers["Referer"] = referer

    request = urllib.request.Request(url, headers=headers)

    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            return response.read()
    except urllib.error.HTTPError as error:
        raise OptiFineError("HTTP {} fetching {}".format(error.code, url)) from error
    except urllib.error.URLError as error:
        raise OptiFineError("Could not reach {}: {}".format(url, error.reason)) from error


def resolve_download_url(jar_name: str) -> str:
    """Scrapes the signed /downloadx URL out of the /adloadx page for the given jar."""
    ad_url = "{}/adloadx?f={}".format(BASE_URL, urllib.parse.quote(jar_name))
    page = _get(ad_url).decode("utf-8", errors="replace")

    match = DOWNLOAD_LINK.search(page)

    if not match:
        # Almost always a bad/nonexistent jar filename: the page renders, just without a link.
        raise OptiFineError(
            "No download link found on {}. Check that '{}' is an exact OptiFine filename.".format(
                ad_url, jar_name
            )
        )

    # The href is HTML-escaped in the page (&amp;), which must be unescaped or the signature breaks.
    url = html.unescape(match.group("url"))

    if not url.lower().startswith("http"):
        url = "{}/{}".format(BASE_URL, url.lstrip("/"))

    if "x=" not in url:
        raise OptiFineError("Download link {} is missing the required 'x' signature.".format(url))

    return url


def download(jar_name: str, destination: Path, verify: bool = True) -> Path:
    download_url = resolve_download_url(jar_name)
    print("Resolved signed URL: {}".format(download_url))

    referer = "{}/adloadx?f={}".format(BASE_URL, urllib.parse.quote(jar_name))
    payload = _get(download_url, referer=referer)

    if not payload:
        raise OptiFineError("Downloaded 0 bytes from {}".format(download_url))

    # A bad filename, expired signature, or bot check all return 200 with a non-jar body, so check
    # the magic bytes before writing anything to the destination.
    if not payload.startswith(b"PK"):
        # The server answers an unknown filename with a short plaintext body rather than a 404.
        snippet = payload[:200].decode("utf-8", errors="replace").strip()

        if "not found" in snippet.lower():
            raise OptiFineError(
                "optifine.net has no file named '{}'. Check the exact filename at "
                "https://optifine.net/downloads".format(jar_name)
            )

        raise OptiFineError(
            "Response from {} is not a jar (got {} bytes starting with {!r}). The signature may "
            "have expired -- try again.".format(download_url, len(payload), snippet[:60])
        )

    destination.parent.mkdir(parents=True, exist_ok=True)

    # Write via a temp file so an interrupted run cannot leave a truncated jar in place.
    temporary = destination.with_suffix(destination.suffix + ".part")
    temporary.write_bytes(payload)

    if verify:
        try:
            with zipfile.ZipFile(temporary) as archive:
                if archive.testzip() is not None:
                    raise OptiFineError("Downloaded jar failed its CRC check.")
        except zipfile.BadZipFile as error:
            temporary.unlink(missing_ok=True)
            raise OptiFineError("Downloaded file is not a valid zip/jar: {}".format(error)) from error

    temporary.replace(destination)
    print("Downloaded {} ({:,} bytes) -> {}".format(jar_name, len(payload), destination))

    return destination


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description="Download an OptiFine jar from optifine.net.")
    parser.add_argument(
        "jar",
        nargs="?",
        default=DEFAULT_JAR,
        help="OptiFine jar filename (default: {})".format(DEFAULT_JAR),
    )
    parser.add_argument(
        "-o",
        "--output",
        type=Path,
        help="Output file or directory (default: the jar name in the current directory)",
    )
    parser.add_argument(
        "--skip-existing",
        action="store_true",
        help="Do nothing if the destination file already exists",
    )
    parser.add_argument(
        "--no-verify",
        action="store_true",
        help="Skip the zip integrity check",
    )
    args = parser.parse_args(argv)

    destination = args.output or Path(args.jar)

    # Accepting a directory keeps callers from having to repeat the filename.
    if destination.is_dir():
        destination = destination / args.jar

    if args.skip_existing and destination.exists():
        print("{} already exists; skipping download.".format(destination))
        return 0

    try:
        download(args.jar, destination, verify=not args.no_verify)
    except OptiFineError as error:
        print("error: {}".format(error), file=sys.stderr)
        return 1

    return 0


if __name__ == "__main__":
    sys.exit(main())
