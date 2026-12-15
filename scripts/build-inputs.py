#!/usr/bin/env python3
"""Content identity of the build/test inputs, not a commit or whole tree."""
import hashlib
import subprocess
import sys

# Bump the relevant recipe ID if the hosted toolchain policy changes.
RECIPES = {
    "ios": ("macos-15/xcode-app-intents-ios16-arm64/v2", ["ios/App", "ios/Core", "ios/Tests", "ios/Package.swift", "ios/Package.resolved", "scripts/ios-ci.sh", "scripts/verify-mobile-metadata.py"]),
    "android": ("youtube-transcript-mobile-runner-win-ci/temurin21/sdk36/build-tools36.0.0/v2", ["android", "scripts/android-build.ps1", "scripts/android-sdk.ps1", "scripts/verify-mobile-metadata.py"]),
}

def fingerprint(platform, ref):
    recipe, paths = RECIPES[platform]
    entries = subprocess.check_output(["git", "ls-tree", "-r", "-z", ref, "--", *paths])
    selected = []
    for entry in entries.split(b"\0"):
        if not entry:
            continue
        path = entry.split(b"\t", 1)[1]
        # Only known non-build documentation; resources/fixtures may be Markdown.
        if path in (b"android/README.md", b"android/README.ru.md"):
            continue
        selected.append(entry)
    if not selected:
        raise ValueError("No build inputs")
    return hashlib.sha256(recipe.encode() + b"\0" + b"\0".join(selected)).hexdigest()

if __name__ == "__main__":
    print(fingerprint(sys.argv[1], sys.argv[2]))
