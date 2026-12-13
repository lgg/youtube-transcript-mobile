#!/usr/bin/env python3
"""Hash tracked build inputs, not commit metadata or unrelated documentation."""
import hashlib
import subprocess
import sys

def fingerprint(platform, ref):
    paths = {
        "ios": ["ios/App", "ios/Core", "ios/Tests", "ios/Package.swift", "ios/Package.resolved", "scripts/ios-ci.sh"],
        "android": ["android", "scripts/android-ci.ps1"],
    }[platform]
    paths += ["scripts/build-inputs.py", "scripts/find-build.py", f".github/workflows/{platform}-release.yml"]
    entries = subprocess.check_output(["git", "ls-tree", "-r", "-z", ref, "--", *paths])
    selected = []
    for entry in entries.split(b"\0"):
        if not entry:
            continue
        path = entry.split(b"\t", 1)[1]
        if path.lower().endswith((b".md", b".markdown")):
            continue
        selected.append(entry)
    if not selected:
        raise ValueError("No build inputs")
    return hashlib.sha256(b"\0".join(selected)).hexdigest()

if __name__ == "__main__":
    print(fingerprint(sys.argv[1], sys.argv[2]))
