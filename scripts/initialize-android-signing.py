"""One-time owner bootstrap, run outside GitHub Actions. Never run concurrently."""
import base64
import hashlib
import json
import os
from pathlib import Path
import secrets
import subprocess
import tempfile

REPO = "lgg/youtube-transcript-mobile"
ENVIRONMENT = "android-signing-cloud"
SECRET = "ANDROID_SIGNING_BUNDLE"
PIN = "ANDROID_SIGNING_CERT_SHA256"


def gh(*args, value=None):
    result = subprocess.run(
        ["gh", *args], input=value, text=True, capture_output=True, check=False
    )
    if result.returncode:
        # Never echo command input or raw output that might include sensitive values.
        raise RuntimeError("GitHub CLI command failed: " + " ".join(args[:2]))
    return result.stdout.strip()


def main():
    if os.environ.get("GITHUB_ACTIONS"):
        raise RuntimeError("Run from an owner-authenticated shell, not Actions.")
    if gh("api", "user", "--jq", ".login") != REPO.split("/")[0]:
        raise RuntimeError("The authenticated GitHub account is not the repository owner.")
    if gh("api", f"repos/{REPO}", "--jq", ".permissions.admin") != "true":
        raise RuntimeError("Repository admin access is required.")
    names = json.loads(gh("secret", "list", "-R", REPO, "--env", ENVIRONMENT, "--json", "name"))
    pins = json.loads(gh("variable", "list", "-R", REPO, "--env", ENVIRONMENT, "--json", "name"))
    if names or pins:
        raise RuntimeError("Refusing to overwrite an existing signing identity or partial initialization. Verify the existing cloud store.")
    # Keep a recovery bundle outside the repository. The containing folder is
    # private on POSIX; on Windows it is under the current user profile.
    base = Path(os.environ.get("LOCALAPPDATA") or Path.home() / ".local" / "share")
    recovery = base / "LGG" / "AndroidSigningCloud" / "youtube-transcript-mobile"
    recovery.mkdir(parents=True, mode=0o700, exist_ok=False)
    if os.name == "nt":
        account = subprocess.check_output(["whoami"], text=True).strip()
        subprocess.run(["icacls", str(recovery), "/inheritance:r", "/grant:r",
                        account + ":(OI)(CI)F", "*S-1-5-18:(OI)(CI)F"],
                       check=True, stdout=subprocess.DEVNULL)
    password = base64.b64encode(secrets.token_bytes(32)).decode("ascii")
    child_env = dict(os.environ, YT_SIGNING_PASSWORD=password)
    key = recovery / "release.p12"
    cert = recovery / "certificate.der"
    subprocess.run(["keytool", "-genkeypair", "-storetype", "PKCS12",
                    "-keystore", str(key), "-alias", "release", "-keyalg", "RSA",
                    "-keysize", "3072", "-sigalg", "SHA256withRSA",
                    "-validity", "12000", "-dname", "CN=YouTube Transcript Mobile Release",
                    "-storepass:env", "YT_SIGNING_PASSWORD", "-keypass:env",
                    "YT_SIGNING_PASSWORD", "-noprompt"], env=child_env, check=True)
    subprocess.run(["keytool", "-exportcert", "-storetype", "PKCS12", "-keystore",
                    str(key), "-alias", "release", "-storepass:env",
                    "YT_SIGNING_PASSWORD", "-file", str(cert)], env=child_env, check=True)
    pin = hashlib.sha256(cert.read_bytes()).hexdigest()
    bundle = json.dumps({"version": 1, "password": password,
                         "keystore": base64.b64encode(key.read_bytes()).decode("ascii")},
                        separators=(",", ":"))
    if len(bundle.encode("utf-8")) >= 48 * 1024:
        raise RuntimeError("Signing bundle exceeds GitHub secret size limit.")
    # This file is sensitive and never goes into the checkout or CI artifacts.
    # User profile ACL / POSIX mode protect it; keep an encrypted offline backup.
    backup = recovery / "recovery-bundle.json"
    with os.fdopen(os.open(backup, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600), "w") as out:
        out.write(bundle)
    (recovery / "certificate.sha256").write_text(pin + "\n", encoding="ascii")
    gh("secret", "set", SECRET, "-R", REPO, "--env", ENVIRONMENT, value=bundle)
    gh("variable", "set", PIN, "-R", REPO, "--env", ENVIRONMENT, "--body", pin)
    print("Signing identity created. Public certificate SHA-256:", pin)
    print("Sensitive recovery copy is in:", recovery)
    print("Next: run Android / check-hosted-signing on master with confirm=true.")


if __name__ == "__main__":
    main()
