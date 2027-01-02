#!/usr/bin/env python3
"""Verify product identity and discoverability in the built packages."""
import argparse
import plistlib
import re
import subprocess
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
NAME = "YouTube Transcript Mobile"
ANDROID = "io.github.lgg.youtubetranscript.preview"
IOS = "io.github.lgg.youtubetranscript.ios"

def require(condition, message):
    if not condition:
        raise ValueError(message)

def properties():
    return dict(line.split("=", 1) for line in (ROOT / "android/gradle.properties").read_text().splitlines() if "=" in line and not line.startswith("#"))

def verify_android(badging, manifest, version, code):
    require(f"name='{ANDROID}' versionCode='{code}' versionName='{version}'" in badging, "APK package/version mismatch")
    require(f"application-label:'{NAME}'" in badging, "APK canonical label missing")
    require(f"application-label-ru:'{NAME}'" in badging, "APK Russian label missing")
    require("application-icon-" in badging, "APK icon missing")
    require("application-debuggable" not in badging, "Debuggable release APK")
    for marker in ("youtubetranscript", "transcript", "launch", "android.intent.action.SEND",
                   "android.intent.action.VIEW", "AutomationService", "AutomationResultActivity",
                   "AutomationPluginConfig", "AutomationPluginReceiver", "AutomationPluginService",
                   "com.twofortyfouram.locale.intent.action.FIRE_SETTING", "TranscriptWidget", "TranscriptTile",
                   "android.permission.FOREGROUND_SERVICE_DATA_SYNC", "android.permission.BIND_QUICK_SETTINGS_TILE"):
        require(marker in manifest, "Missing compiled Android declaration: " + marker)

def verify_privacy(archive, prefix):
    for name in ("privacy.md", "privacy.ru.md"):
        expected = (ROOT / "docs" / name).read_bytes()
        require(prefix + name in archive.namelist(), "Missing bundled privacy policy: " + name)
        require(archive.read(prefix + name) == expected, "Bundled privacy policy differs: " + name)

def verify_ios(archive, expected):
    names = archive.namelist()
    require(len(names) == len(set(names)), "Duplicate IPA entries")
    roots = [n for n in names if re.fullmatch(r"Payload/[^/]+\.app/Info\.plist", n)]
    require(len(roots) == 1, "Expected one containing app")
    path = roots[0].removesuffix("Info.plist")
    info = plistlib.loads(archive.read(roots[0]))
    for key in ("CFBundleIdentifier", "CFBundleDisplayName", "CFBundleShortVersionString", "CFBundleVersion", "MinimumOSVersion"):
        require(info.get(key) == expected[key], "IPA mismatch: " + key)
    require(info["CFBundleIdentifier"] == IOS and info["CFBundleDisplayName"] == NAME, "IPA identity mismatch")
    require(any("youtubetranscript" in x.get("CFBundleURLSchemes", []) for x in info.get("CFBundleURLTypes", [])), "Missing URL registration")
    require(path + info["CFBundleExecutable"] in names, "Missing app executable")
    verify_privacy(archive, path + "Privacy/")
    for resource in ("AppIcon60x60@2x.png", "AppIcon60x60@3x.png", "ShortcutIcon.png", "ru.lproj/InfoPlist.strings", "ru.lproj/Localizable.strings", "ru.lproj/AppShortcuts.strings"):
        require(path + resource in names, "Missing app resource: " + resource)
    require(any(n.startswith(path + "Metadata.appintents/") and not n.endswith("/") and archive.getinfo(n).file_size > 0 for n in names), "App Intents metadata missing")
    extension = path + "PlugIns/TranscriptShare.appex/"
    ext = plistlib.loads(archive.read(extension + "Info.plist"))
    require(ext["CFBundleIdentifier"] == IOS + ".share", "Extension identifier mismatch")
    for key in ("CFBundleShortVersionString", "CFBundleVersion"):
        require(ext[key] == info[key], "Extension version mismatch")
    require(extension + ext["CFBundleExecutable"] in names, "Missing extension executable")
    require(ext["NSExtension"]["NSExtensionPointIdentifier"] == "com.apple.share-services", "Missing share extension registration")
    rule = ext["NSExtension"]["NSExtensionAttributes"]["NSExtensionActivationRule"]
    require(rule.get("NSExtensionActivationSupportsText") is True and rule.get("NSExtensionActivationSupportsWebURLWithMaxCount") == 1, "Unexpected share activation rule")
    require(extension + "ru.lproj/Localizable.strings" in names, "Missing extension localization")

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("platform", choices=("android", "ios"))
    parser.add_argument("artifact", type=Path)
    parser.add_argument("--aapt")
    args = parser.parse_args()
    if args.platform == "android":
        require(args.aapt, "aapt required")
        p = properties()
        def dump(*command):
            return subprocess.check_output([args.aapt, "dump", *command], text=True, encoding="utf-8", errors="replace")
        verify_android(dump("badging", str(args.artifact)), dump("xmltree", str(args.artifact), "AndroidManifest.xml"), p["appVersion"], p["appVersionCode"])
        with zipfile.ZipFile(args.artifact) as archive:
            verify_privacy(archive, "assets/")
    else:
        expected = plistlib.loads((ROOT / "ios/App/Info.plist").read_bytes())
        with zipfile.ZipFile(args.artifact) as archive:
            verify_ios(archive, expected)
    print("Compiled metadata verified:", args.artifact)

if __name__ == "__main__":
    main()
