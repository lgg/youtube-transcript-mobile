import importlib.util
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parent

def load(name):
    spec = importlib.util.spec_from_file_location(name, ROOT / (name + ".py"))
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod

identity = load("build-inputs")
finder = load("find-build")
catalog = load("update-ios-source")
metadata = load("verify-mobile-metadata")

class PrivacyPolicy(unittest.TestCase):
    def test_native_privacy_policy_matches_canonical(self):
        for name in ("privacy.md", "privacy.ru.md"):
            expected = (ROOT.parent / "docs" / name).read_bytes()
            for directory in ("android/app/src/main/assets", "ios/App/Privacy"):
                self.assertEqual((ROOT.parent / directory / name).read_bytes(), expected)

    def test_packaging_policy_validation_rejects_missing_or_stale_text(self):
        import io
        import zipfile
        for prefix in ("assets/", "Payload/YouTubeTranscript.app/Privacy/"):
            for valid in (True, False):
                data = io.BytesIO()
                with zipfile.ZipFile(data, "w") as archive:
                    for name in ("privacy.md", "privacy.ru.md"):
                        expected = (ROOT.parent / "docs" / name).read_bytes()
                        archive.writestr(prefix + name, expected if valid else b"stale")
                with zipfile.ZipFile(data) as archive:
                    if valid:
                        metadata.verify_privacy(archive, prefix)
                    else:
                        with self.assertRaises(ValueError):
                            metadata.verify_privacy(archive, prefix)
            with zipfile.ZipFile(io.BytesIO(), "w") as archive:
                with self.assertRaises(ValueError):
                    metadata.verify_privacy(archive, prefix)

class Fingerprints(unittest.TestCase):
    def test_build_inputs_only(self):
        old = os.getcwd()
        with tempfile.TemporaryDirectory() as tmp:
            try:
                os.chdir(tmp)
                def git(*args):
                    subprocess.run(["git", *args], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                git("init")
                git("config", "user.email", "test@example.invalid")
                git("config", "user.name", "CI test")
                def write(path, value):
                    p = Path(path)
                    p.parent.mkdir(parents=True, exist_ok=True)
                    p.write_text(value)
                def commit():
                    git("add", ".")
                    git("commit", "--allow-empty", "-m", "fixture")
                    return tuple(identity.fingerprint(p, "HEAD") for p in ("ios", "android"))
                write("ios/Core/Transcript.swift", "v1")
                write("ios/App/Info.plist", "v1")
                write("android/app/src/main/App.kt", "v1")
                write("android/gradle.properties", "v1")
                write("scripts/ios-ci.sh", "build")
                write("scripts/android-build.ps1", "build")
                initial = commit()
                self.assertEqual(commit(), initial)
                write("README.md", "docs")
                write("ios/README.md", "docs")
                write("android/README.md", "docs")
                write("docs/altstore.json", "catalog")
                write("scripts/android-ci.ps1", "signing")
                write(".github/workflows/ios-release.yml", "publish")
                self.assertEqual(commit(), initial)
                write("ios/App/Info.plist", "v2")
                ios_changed = commit()
                self.assertNotEqual(ios_changed[0], initial[0])
                self.assertEqual(ios_changed[1], initial[1])
                write("android/app/src/main/assets/readme.md", "packaged resource")
                android_changed = commit()
                self.assertEqual(android_changed[0], ios_changed[0])
                self.assertNotEqual(android_changed[1], ios_changed[1])
                write("scripts/android-build.ps1", "new recipe")
                self.assertNotEqual(commit()[1], android_changed[1])
                write("ios/Core/Transcript.swift", "v2")
                self.assertNotEqual(commit()[0], ios_changed[0])
            finally:
                os.chdir(old)

class ArtifactLookup(unittest.TestCase):
    def test_trust_and_pagination(self):
        repo = "owner/project"
        key = "a" * 64
        name = finder.artifact_name("ios", key)
        def artifact(n, expired=False):
            return {"name": name, "expired": expired, "created_at": "2026-01-01T01:00:00Z",
                    "workflow_run": {"id": n}}
        def api(path, paginate=False):
            if "/artifacts?" in path:
                self.assertTrue(paginate)
                return [{"artifacts": [artifact(1, True), artifact(2), artifact(3), artifact(4)]},
                        {"artifacts": [artifact(5)]}]
            n = int(path.split("/runs/")[1].split("/")[0])
            if "/jobs?" in path:
                self.assertTrue(paginate)
                return [{"jobs": [{"name": "Build verified artifact",
                    "conclusion": "failure" if n == 4 else "success",
                    "started_at": "2026-01-01T00:00:00Z", "completed_at": "2026-01-01T02:00:00Z",
                    "steps": [{"name": "Upload verified artifact", "conclusion": "success"}]}]}]
            return {"path": ".github/workflows/other.yml" if n == 2 else ".github/workflows/ios-release.yml",
                    "head_repository": {"full_name": "fork/project" if n == 3 else repo}, "event": "pull_request"}
        with patch.object(finder, "api", side_effect=api):
            self.assertEqual(finder.find("ios", key, repo), "5")
        with patch.object(finder, "api", return_value=[{"artifacts": []}]):
            self.assertEqual(finder.find("ios", key, repo), "")
        with patch.object(finder, "api", side_effect=RuntimeError("API error")):
            with self.assertRaises(RuntimeError):
                finder.find("ios", key, repo)

class CatalogReuse(unittest.TestCase):
    def test_unchanged_ipa_not_downloaded_again(self):
        name = "YouTubeTranscript-iOS-1.0.1.ipa"
        url = f"https://github.com/{catalog.REPO}/releases/download/ios-v1.0.1/"
        digest = "a" * 64
        release = {"tag_name": "ios-v1.0.1", "published_at": "2026-01-01T00:00:00Z",
                   "body": "notes", "name": "iOS 1.0.1", "prerelease": False, "draft": False,
                   "assets": [{"id": 1, "name": name, "size": 3, "digest": "sha256:" + digest, "browser_download_url": url + name},
                              {"id": 2, "name": name + ".sha256", "size": 100, "digest": "sha256:" + "b" * 64, "browser_download_url": url + name + ".sha256"}]}
        cache = {}
        info = {"CFBundleShortVersionString": "1.0.1", "CFBundleVersion": "2", "MinimumOSVersion": "16.0"}
        with patch.object(catalog, "fetch", side_effect=[(b"ipa", digest), ((digest + "  " + name).encode(), "b" * 64)]):
            with patch.object(catalog, "inspect_ipa", return_value=(info, {"entitlement"}, {"privacy": "reason"}, b"\x89PNG\r\n\x1a\n")):
                first = catalog.release_entry(release, {}, cache)
        with patch.object(catalog, "fetch", side_effect=AssertionError("Unnecessary download")):
            self.assertEqual(catalog.release_entry(release, cache, {}), first)
            release["body"] = "updated notes"
            self.assertEqual(catalog.release_entry(release, cache, {})[0]["localizedDescription"], "updated notes")
            release["assets"][0]["id"] = 3
            with self.assertRaises(AssertionError):
                catalog.release_entry(release, cache, {})

class StableReleasePolicy(unittest.TestCase):
    def test_only_stable_ios_releases_are_discoverable(self):
        def release(tag, prerelease=False, draft=False):
            return {"tag_name": tag, "prerelease": prerelease, "draft": draft}
        stable = release("ios-v1.7.0")
        self.assertEqual(catalog.stable_releases([[release("android-v1.7.0"),
            release("ios-v1.6.0-preview.1", True), release("ios-v1.8.0-beta.1"),
            release("ios-v1.9.0", True), release("ios-v2.0.0", draft=True)],
            [stable]]), [stable])
        self.assertEqual(catalog.stable_releases([[]]), [])

    def test_publication_and_site_stable_policy(self):
        repo = ROOT.parent
        workflow = (repo / ".github/workflows/ios-release.yml").read_text()
        self.assertIn('tag="ios-v$version"', workflow)
        self.assertNotIn("--prerelease", workflow)
        self.assertNotIn("-preview.", workflow)
        site = (repo / "docs/install.js").read_text()
        self.assertNotIn("marketingVersion", site)
        self.assertNotIn("ios-channel", site)
        self.assertIn('!r.draft&&!r.prerelease&&/^ios-v', site)
        self.assertIn('v.downloadURL!==repo+"/releases/download/ios-v"+v.version+', site)

class DistributionMetadata(unittest.TestCase):
    def test_existing_catalogs_and_obtainium(self):
        import json
        import plistlib
        import re
        repo = ROOT.parent
        source = json.loads((repo / "altstore.json").read_text())
        pages = json.loads((repo / "docs/altstore.json").read_text())
        a, b = source["apps"][0], pages["apps"][0]
        self.assertEqual(a["versions"], b["versions"])
        self.assertEqual(a["bundleIdentifier"], b["bundleIdentifier"])
        self.assertEqual(a["bundleIdentifier"], metadata.IOS)
        config = json.loads((repo / "docs/obtainium.json").read_text())
        self.assertEqual(config["id"], metadata.ANDROID)
        settings = json.loads(config["additionalSettings"])
        p = metadata.properties()
        self.assertRegex("Android " + p["appVersion"], settings["filterReleaseTitlesByRegEx"])
        self.assertNotRegex("iOS " + p["appVersion"], settings["filterReleaseTitlesByRegEx"])
        name = "YouTubeTranscript-Android-" + p["appVersion"] + ".apk"
        self.assertIsNotNone(re.fullmatch(settings["apkFilterRegEx"], name))
        self.assertIsNone(re.fullmatch(settings["apkFilterRegEx"], name + ".sha256"))
        expected = plistlib.loads((repo / "ios/App/Info.plist").read_bytes())
        # Android and iOS releases advance independently. Validate each version format.
        self.assertRegex(p["appVersion"], r"^\d+\.\d+\.\d+$")
        self.assertRegex(expected["CFBundleShortVersionString"], r"^\d+\.\d+\.\d+$")
        self.assertEqual(expected["CFBundleDisplayName"], metadata.NAME)

class AndroidSigningPolicy(unittest.TestCase):
    def test_release_uses_only_permanent_protected_signing(self):
        repo = ROOT.parent
        script = (repo / "scripts/android-ci.ps1").read_text()
        init = (repo / "scripts/initialize-android-signing.py").read_text()
        workflow = (repo / ".github/workflows/android-release.yml").read_text()
        self.assertNotIn("-genkeypair", script)
        self.assertNotIn("self-hosted", workflow)
        self.assertNotIn("youtube-transcript-mobile-runner-win-ci", workflow)
        self.assertNotIn("ANDROID_SIGNING_BACKEND", workflow)
        self.assertIn("pinned permanent identity", script)
        self.assertIn("Confirm-HostedSigning", script)
        self.assertIn("GitHub signing secret is missing", script)
        self.assertIn("secrets.ANDROID_SIGNING_BUNDLE", workflow)
        self.assertIn("check-hosted-signing", workflow)
        self.assertIn("Refusing to overwrite", init)
        self.assertIn("environment: android-signing-cloud", workflow)
        self.assertIn("vars.ANDROID_SIGNING_CERT_SHA256", workflow)
        for job in ("verify", "tools-or-debug", "hosted-signing-check", "release"):
            section = workflow.split("  " + job + ":\n", 1)[1]
            self.assertIn("runs-on: windows-2022", section.split("\n    steps:", 1)[0])
        self.assertNotIn("secrets.ANDROID_SIGNING_BUNDLE", workflow.split("  hosted-signing-check:", 1)[0])

    def test_publication_uses_master_ref_not_pr_merge_ref(self):
        workflow = (ROOT.parent / ".github/workflows/android-release.yml").read_text()
        self.assertIn("  push:\n    branches: [master]", workflow)
        self.assertIn("types: [opened, synchronize, reopened]", workflow)
        planner = workflow.split("  release-plan:\n", 1)[1].split("\n  release:\n", 1)[0]
        self.assertIn("github.event_name == 'push' && github.ref == 'refs/heads/master'", planner)
        self.assertNotIn("github.event_name == 'pull_request'", planner)
        self.assertNotIn("github.event.pull_request.merge_commit_sha", workflow)
        self.assertIn("github.ref == 'refs/heads/master' && needs.release-plan.outputs.run != ''", workflow)
        self.assertIn("Version already published; no rebuild.", planner)
        self.assertIn("No retained verified APK", planner)


if __name__ == "__main__":
    unittest.main()
