"""Write a verified Android release snapshot for the public installation page."""
import json
import re
import sys
from pathlib import Path
pages = json.loads(Path(sys.argv[1]).read_text())
for page in pages:
    for release in page:
        match = re.fullmatch(r"android-v(\d+\.\d+\.\d+)", release["tag_name"])
        if release["draft"] or release["prerelease"] or not match:
            continue
        version = match[1]
        name = f"YouTubeTranscript-Android-{version}.apk"
        url = f"https://github.com/lgg/youtube-transcript-mobile/releases/download/android-v{version}/{name}"
        if any(a["name"] == name and a["browser_download_url"] == url for a in release["assets"]):
            Path(sys.argv[2]).write_text(json.dumps({"version": version, "downloadURL": url}, indent=2) + "\n")
            sys.exit(0)
raise SystemExit("No published stable Android APK found")
