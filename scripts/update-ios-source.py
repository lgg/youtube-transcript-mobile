#!/usr/bin/env python3
"""Publish a shared, non-notarized AltSource from existing GitHub Releases.

No build or signing occurs here. The published IPA is the source of truth.
Only official assets from this repository are accepted.
"""
import base64
import hashlib
import io
import json
import os
from pathlib import Path
import plistlib
import re
import struct
import subprocess
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[1]
REPO = "lgg/youtube-transcript-mobile"
RAW = f"https://raw.githubusercontent.com/{REPO}/master"
BUNDLE = "io.github.lgg.youtubetranscript.ios"
ICON = "docs/ios-source-icon.png"
SOURCE = f"{RAW}/altstore.json"
MAX_IPA = 128 * 1024 * 1024
CACHE = ROOT / "docs/ios-source-verified.json"
CACHE_SCHEMA = 1


def require(condition, message):
    if not condition:
        raise ValueError(message)


def gh_json(*args):
    return json.loads(subprocess.check_output(["gh", "api", *args]))


def fetch(asset, limit):
    url = asset["browser_download_url"]
    require(url.startswith(f"https://github.com/{REPO}/releases/download/"), "Unexpected asset URL")
    require(0 < asset["size"] <= limit, "Unexpected asset size")
    request = urllib.request.Request(url, headers={"User-Agent": "YouTubeTranscript-AltSource"})
    with urllib.request.urlopen(request, timeout=90) as response:
        payload = response.read(limit + 1)
    require(len(payload) == asset["size"], f"Wrong size: {asset['name']}")
    digest = hashlib.sha256(payload).hexdigest()
    if asset.get("digest"):
        require(asset["digest"] == "sha256:" + digest, f"GitHub digest mismatch: {asset['name']}")
    return payload, digest


def entitlements(macho):
    """Read XML entitlements from a thin, little-endian 64-bit Mach-O.
    Refuse unknown signing layouts rather than declaring incorrect permissions.
    """
    require(macho[:4] == b"\xcf\xfa\xed\xfe", "Expected thin 64-bit Mach-O")
    cpu, _, _, commands, command_size = struct.unpack_from("<5I", macho, 4)
    require(cpu == 0x0100000C and 32 + command_size <= len(macho), "Expected ARM64 executable")
    pos = 32
    result = set()
    for _ in range(commands):
        cmd, size = struct.unpack_from("<II", macho, pos)
        require(size >= 8 and pos + size <= 32 + command_size, "Invalid load command")
        if cmd == 0x1D:
            require(size >= 16, "Invalid code signature command")
            offset, length = struct.unpack_from("<II", macho, pos + 8)
            require(offset + length <= len(macho) and length >= 12, "Invalid signature bounds")
            sig = macho[offset:offset + length]
            magic, total, count = struct.unpack_from(">III", sig)
            require(magic == 0xFADE0CC0 and total <= length and 12 + count * 8 <= total, "Invalid signature superblob")
            xml = None
            der = False
            for i in range(count):
                slot, start = struct.unpack_from(">II", sig, 12 + i * 8)
                if slot not in (5, 7):
                    continue
                require(start + 8 <= total, "Invalid entitlement bounds")
                kind, n = struct.unpack_from(">II", sig, start)
                require(n >= 8 and start + n <= total, "Invalid entitlement length")
                if slot == 5:
                    require(kind == 0xFADE7171, "Invalid XML entitlement magic")
                    xml = plistlib.loads(sig[start + 8:start + n])
                else:
                    der = True
            require(not der or xml is not None, "DER-only entitlements need explicit review")
            if xml is not None:
                require(isinstance(xml, dict), "Invalid entitlements plist")
                result.update(xml)
        pos += size
    return result - {"application-identifier", "com.apple.developer.team-identifier"}


def inspect_ipa(payload):
    with zipfile.ZipFile(io.BytesIO(payload)) as archive:
        require(archive.testzip() is None, "IPA CRC check failed")
        names = archive.namelist()
        require(len(names) == len(set(names)), "Duplicate ZIP entries")
        roots = [n for n in names if re.fullmatch(r"Payload/[^/]+\.app/Info\.plist", n)]
        require(len(roots) == 1, "Expected exactly one application")
        root = roots[0].removesuffix("Info.plist")
        info = plistlib.loads(archive.read(roots[0]))
        require(info["CFBundleIdentifier"] == BUNDLE, "Unexpected bundle identifier")
        require(info["CFBundlePackageType"] == "APPL", "Expected an app")
        permissions = set()
        privacy = {}
        # Inspect the main app and any future embedded app extensions.
        plist_paths = [roots[0]] + [n for n in names if n.startswith(root) and re.search(r"\.appex/Info\.plist$", n)]
        for path in plist_paths:
            metadata = plistlib.loads(archive.read(path))
            executable = metadata["CFBundleExecutable"]
            require("/" not in executable, "Invalid executable name")
            permissions |= entitlements(archive.read(path.removesuffix("Info.plist") + executable))
            for key, value in metadata.items():
                if key.endswith("UsageDescription"):
                    require(isinstance(value, str), "Invalid privacy description")
                    require(key not in privacy or privacy[key] == value, "Conflicting privacy descriptions")
                    privacy[key] = value
        candidates = [root + "AppIcon60x60@3x.png", root + "AppIcon60x60@2x.png"]
        icon = next((archive.read(n) for n in candidates if n in names), None)
        require(icon is not None and icon.startswith(b"\x89PNG\r\n\x1a\n"), "No PNG app icon")
        return info, permissions, privacy, icon


def version_key(entry):
    def parts(value):
        require(bool(re.fullmatch(r"\d+(?:\.\d+){0,2}", value)), f"Invalid version {value}")
        return tuple((list(map(int, value.split("."))) + [0, 0])[:3])
    return parts(entry["version"]), parts(entry["buildVersion"])


def release_entry(release, cache=None, next_cache=None):
    assets = {a["name"]: a for a in release["assets"]}
    ipas = [a for n, a in assets.items() if re.fullmatch(r"YouTubeTranscript-iOS-\d+\.\d+\.\d+\.ipa", n)]
    require(len(ipas) == 1, f"Expected exactly one iOS IPA: {release['tag_name']}")
    asset = ipas[0]
    checksum_asset = assets[asset["name"] + ".sha256"]
    # Reuse prior verified metadata only when GitHub attests both immutable asset digests.
    identities = [dict(id=x["id"], size=x["size"], digest=x.get("digest"),
                       url=x["browser_download_url"]) for x in (asset, checksum_asset)]
    cacheable = all(re.fullmatch(r"sha256:[0-9a-f]{64}", x["digest"] or "") for x in identities)
    prior = (cache or {}).get(release["tag_name"])
    if cacheable and prior and prior["assets"] == identities:
        info = prior["info"]
        entitlements_set = set(prior["entitlements"])
        privacy = prior["privacy"]
        icon = base64.b64decode(prior["icon"], validate=True)
        digest = identities[0]["digest"].split(":", 1)[1]
        require(icon.startswith(b"\x89PNG\r\n\x1a\n"), "Invalid cached icon")
        print(f"Reusing previously verified IPA metadata: {release['tag_name']}")
    else:
        payload, digest = fetch(asset, MAX_IPA)
        checksum, _ = fetch(checksum_asset, 4096)
        match = re.fullmatch(r"([0-9a-fA-F]{64})[ \t]+\*?([^\r\n]+)\r?\n?", checksum.decode("ascii"))
        require(match and match[1].lower() == digest and match[2] == asset["name"], "Published SHA-256 mismatch")
        info, entitlements_set, privacy, icon = inspect_ipa(payload)
    if cacheable and next_cache is not None:
        next_cache[release["tag_name"]] = {
            "assets": identities,
            "info": {k: info[k] for k in ("CFBundleShortVersionString", "CFBundleVersion", "MinimumOSVersion")},
            "entitlements": sorted(entitlements_set), "privacy": privacy,
            "icon": base64.b64encode(icon).decode("ascii"),
        }
    version = info["CFBundleShortVersionString"]
    build = info["CFBundleVersion"]
    require(asset["name"] == f"YouTubeTranscript-iOS-{version}.ipa", "Filename/IPA version mismatch")
    require(release["tag_name"] == f"ios-v{version}" and not release["prerelease"] and not release.get("draft", False), "Expected a stable iOS release with matching tag")
    require(release["published_at"], "Release is not published")
    entry = {
        "version": version,
        "buildVersion": build,
        "date": release["published_at"][:10],
        "localizedDescription": release["body"] or release["name"] or "iOS release",
        "downloadURL": asset["browser_download_url"],
        "size": asset["size"],
        "sha256": digest,
        "minOSVersion": info["MinimumOSVersion"],
    }
    return entry, entitlements_set, privacy, icon


def stable_releases(pages):
    return [r for page in pages for r in page if not r["draft"] and not r["prerelease"]
            and re.fullmatch(r"ios-v\d+\.\d+\.\d+", r["tag_name"])]


def main():
    require(os.environ.get("GITHUB_REPOSITORY", REPO) == REPO, "Unexpected repository")
    pages = gh_json(f"repos/{REPO}/releases?per_page=100", "--paginate", "--slurp")
    releases = stable_releases(pages)
    if not releases:
        # During migration the first stable publication calls this workflow again.
        # Do not publish an empty catalog or relabel historical artifacts.
        print("No stable iOS release published yet; leaving existing catalog intact.")
        return
    previous = json.loads(CACHE.read_text(encoding="utf-8")) if CACHE.exists() else {}
    cache = previous.get("releases", {}) if previous.get("schema") == CACHE_SCHEMA else {}
    next_cache = {}
    records = sorted((release_entry(r, cache, next_cache) for r in releases), key=lambda x: version_key(x[0]), reverse=True)
    versions = [x[0] for x in records]
    require(len({v["version"] for v in versions}) == len(versions), "Every release must bump CFBundleShortVersionString for cross-store updates")
    require(all(version_key(a)[1] > version_key(b)[1] for a, b in zip(versions, versions[1:])), "iOS build versions must increase")
    # Permissions are app-wide. Retain all permissions used by any listed version.
    all_permissions = set()
    all_privacy = {}
    for _, ent, privacy, _ in reversed(records):
        all_permissions |= ent
        all_privacy.update(privacy)
    current = versions[0]
    description = ("Retrieve existing YouTube captions using configurable provider fallback, read plain or "
                   "timestamped text, copy the full transcript, export TXT, and revisit local history. "
                   "English and Russian; light and dark appearance. Provider availability varies. "
                   "Stable iOS releases are distributed for personal signing.")
    if version_key(current)[0] >= (1, 6, 0):
        description += (" Includes opt-in deep-link automation, native Shortcuts actions and a Share Extension "
                        "for compatible direct signing, with LiveContainer forwarding and completion shortcut options. "
                        "See the automation guide for device and installer limitations.")
    description += " Support and instructions: https://lgg.github.io/youtube-transcript-mobile/"
    legacy_permissions = []
    if "NSLocalNetworkUsageDescription" in all_privacy:
        legacy_permissions.append({"type": "network", "usageDescription": all_privacy["NSLocalNetworkUsageDescription"]})
    app = {
        "name": "YouTube Transcript Mobile",
        "bundleIdentifier": BUNDLE,
        "developerName": "lgg",
        "subtitle": "Turn YouTube captions into text",
        "localizedDescription": description,
        "description": description,
        "permissions": legacy_permissions,
        "iconURL": f"{RAW}/{ICON}",
        "tintColor": "#242424",
        "category": "utilities",
        "screenshots": [],
        "screenshotURLs": [],
        "versions": versions,
        "appPermissions": {"entitlements": sorted(all_permissions), "privacy": all_privacy},
        # Compatibility fields for older AltSource readers.
        "version": current["version"],
        "versionDate": current["date"],
        "versionDescription": current["localizedDescription"],
        "downloadURL": current["downloadURL"],
        "size": current["size"],
    }
    source = {
        "name": "YouTube Transcript Mobile",
        "identifier": "io.github.lgg.youtubetranscript.source",
        "subtitle": "Turn YouTube captions into text",
        "description": "Turn YouTube captions into text in a few taps with YouTube Transcript Mobile, a native app for iPhone and iPad. Paste a YouTube video URL or ID, retrieve existing captions using configurable provider fallback, and read the transcript as plain text or with timestamps when available. Copy the full text, export it as a TXT file, or revisit results in local history. Choose light, dark or system appearance. Provider availability and language coverage depend on the video and third-party services. This official source tracks only YouTube Transcript Mobile and its iOS releases from GitHub, so you can install the app and discover updates in AltStore Classic, SideStore and other compatible clients.",
        "localizedDescription": "Turn YouTube captions into text in a few taps with YouTube Transcript Mobile, a native app for iPhone and iPad. Paste a YouTube video URL or ID, retrieve existing captions using configurable provider fallback, and read the transcript as plain text or with timestamps when available. Copy the full text, export it as a TXT file, or revisit results in local history. Choose light, dark or system appearance. Provider availability and language coverage depend on the video and third-party services. This official source tracks only YouTube Transcript Mobile and its iOS releases from GitHub, so you can install the app and discover updates in AltStore Classic, SideStore and other compatible clients.",
        "sourceURL": SOURCE,
        "website": "https://lgg.github.io/youtube-transcript-mobile/",
        "nsfw": False,
        "featuredApps": [BUNDLE],
        "iconURL": app["iconURL"],
        "tintColor": "#242424",
        "apps": [app],
        "news": [],
    }
    (ROOT / ICON).write_bytes(records[0][3])
    (ROOT / "altstore.json").write_text(json.dumps(source, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    site = "https://lgg.github.io/youtube-transcript-mobile/"
    source["sourceURL"] = site + "altstore.json"
    source["iconURL"] = app["iconURL"] = site + "ios-source-icon.png"
    (ROOT / "docs/altstore.json").write_text(json.dumps(source, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    CACHE.write_text(json.dumps({"schema": CACHE_SCHEMA, "releases": next_cache}, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(f"Validated {len(versions)} published IPA(s). Latest: {current['version']} ({current['buildVersion']}), {current['size']} bytes, SHA-256 {current['sha256']}")


if __name__ == "__main__":
    main()
