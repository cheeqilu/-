"""Sign the single-target DawnLab iPhone build on a disposable macOS runner."""
import hashlib
import os
from pathlib import Path
import plistlib
import re
import secrets
import subprocess
import sys
import tempfile
import zipfile
from base64 import b64decode
from datetime import datetime, timezone, timedelta

BUNDLE = "com.cheeqilu.dawnlab"
APP = "Payload/DawnLab.app"
SOURCE = Path("dist/DawnLab-0.2-unsigned.ipa").resolve()
TARGET = SOURCE.with_name("DawnLab-0.2-development.ipa")


def require(valid, message):
    if not valid:
        raise ValueError(message)


def run(*args, cwd=None):
    # Do not log identities, device IDs, keychain data or subprocess arguments.
    result = subprocess.run(args, cwd=cwd, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    require(result.returncode == 0, f"{args[0]} {args[1]} failed")
    return result.stdout


def profile_info(profile, identities, udid=""):
    ent = profile["Entitlements"]
    teams = profile["TeamIdentifier"]
    require(len(teams) == 1 and "iOS" in profile["Platform"], "Expected iOS profile")
    team = teams[0]
    require(ent.get("get-task-allow") is True and profile.get("ProvisionedDevices"),
            "Expected a development profile with registered devices")
    require(not udid or udid.lower() in {d.lower() for d in profile["ProvisionedDevices"]},
            "The profile does not include the requested iPhone")
    now = datetime.now(timezone.utc).replace(tzinfo=None)
    require(profile["CreationDate"] <= now < profile["ExpirationDate"], "Profile is not current")
    require(ent.get("com.apple.developer.team-identifier") == team, "Wrong team")
    prefix, pattern = ent["application-identifier"].split(".", 1)
    require(prefix in profile["ApplicationIdentifierPrefix"], "Wrong App ID prefix")
    require(pattern == BUNDLE or (pattern.endswith("*") and BUNDLE.startswith(pattern[:-1])),
            "Profile does not authorize com.cheeqilu.dawnlab")
    # macOS security find-identity lists certificate identifiers as SHA-1 fingerprints.
    matches = [hashlib.sha1(der).hexdigest().upper() for der in profile["DeveloperCertificates"]]
    identity = next((fp for fp in matches if fp in identities), None)
    require(identity, "No valid private signing identity matches the profile")
    app_id = prefix + "." + BUNDLE
    return identity, {"application-identifier": app_id, "com.apple.developer.team-identifier": team,
                      "get-task-allow": True}


def package(root, identity="-", entitlements=None, profile=None, keychain=None):
    run("ditto", "-x", "-k", SOURCE, root)
    app = root / APP
    info = plistlib.loads((app / "Info.plist").read_bytes())
    require(info["CFBundleIdentifier"] == BUNDLE and info["CFBundleSupportedPlatforms"] == ["iPhoneOS"],
            "Wrong target")
    require(not any(p.is_symlink() or p.suffix in (".framework", ".appex", ".dylib", ".app")
                    for p in app.rglob("*")), "Unexpected nested code, use Xcode to sign nested targets")
    embedded = app / "embedded.mobileprovision"
    require(not embedded.exists(), "Expected an unsigned input")
    extra = []
    if profile is not None:
        embedded.write_bytes(profile)
        ent = root / "entitlements.plist"
        ent.write_bytes(plistlib.dumps(entitlements))
        extra = ["--keychain", keychain, "--entitlements", ent, "--generate-entitlement-der"]
    run("codesign", "--force", "--sign", identity, "--timestamp=none", *extra, app)
    out = root / "output.ipa"
    run("/usr/bin/zip", "-qry", "-X", out, "Payload", cwd=root)
    with zipfile.ZipFile(out) as ipa:
        require(ipa.testzip() is None and all(p.startswith("Payload/") for p in ipa.namelist()),
                "Invalid output archive")
    verify = root / "unpacked"
    run("ditto", "-x", "-k", out, verify)
    signed = verify / APP
    run("codesign", "--verify", "--strict", signed)
    if profile is not None:
        require((signed / "embedded.mobileprovision").read_bytes() == profile, "Profile mismatch")
        actual = plistlib.loads(run("codesign", "-d", "--entitlements", "-", signed))
        require(actual == entitlements, "Entitlements mismatch")
        run("codesign", "-d", "--extract-certificates", signed, cwd=verify)
        require(hashlib.sha1((verify / "codesign0").read_bytes()).hexdigest().upper() == identity,
                "Signature certificate mismatch")
        TARGET.write_bytes(out.read_bytes())
        print("PASS verified development IPA", hashlib.sha256(TARGET.read_bytes()).hexdigest())
    else:
        print("PASS ad-hoc signing and repack check only. No installable IPA produced.")


def sign(root):
    p12 = os.environ.pop("P12_DATA", "")
    password = os.environ.pop("P12_PASSWORD", "")
    profile = os.environ.pop("PROFILE_DATA", "")
    device = os.environ.pop("DEVICE_UDID", "").strip()
    require(p12 and password and profile, "Missing IOS_P12_BASE64, IOS_P12_PASSWORD or IOS_PROFILE_BASE64")
    cert = root / "key.p12"
    cert.write_bytes(b64decode("".join(p12.split()), validate=True))
    raw = b64decode("".join(profile.split()), validate=True)
    path = root / "profile.mobileprovision"
    path.write_bytes(raw)
    parsed = plistlib.loads(run("security", "cms", "-D", "-i", path))
    key = root / "build.keychain-db"
    pin = secrets.token_hex(32)
    run("security", "create-keychain", "-p", pin, key)
    try:
        run("security", "unlock-keychain", "-p", pin, key)
        run("security", "import", cert, "-k", key, "-P", password, "-T", "/usr/bin/codesign")
        run("security", "set-key-partition-list", "-S", "apple-tool:,apple:,codesign:",
            "-s", "-k", pin, key)
        listing = run("security", "find-identity", "-v", "-p", "codesigning", key).decode()
        identity, ent = profile_info(parsed, set(re.findall(r"\b[0-9A-F]{40}\b", listing)), device)
        package(root, identity, ent, raw, key)
    finally:
        run("security", "delete-keychain", key)


def test():
    now = datetime.now(timezone.utc).replace(tzinfo=None)
    data = dict(TeamIdentifier=["TEAM"], Platform=["iOS"], ProvisionedDevices=["phone"],
                ApplicationIdentifierPrefix=["TEAM"], CreationDate=now-timedelta(hours=2),
                ExpirationDate=now+timedelta(days=1), DeveloperCertificates=[b"test"],
                Entitlements={"get-task-allow": True, "application-identifier": "TEAM."+BUNDLE,
                              "com.apple.developer.team-identifier": "TEAM"})
    ids = {hashlib.sha1(b"test").hexdigest().upper()}
    require(profile_info(data, ids, "PHONE")[1]["application-identifier"] == "TEAM."+BUNDLE, "App ID")
    for changes, phone in [({"ExpirationDate": now}, ""), ({"DeveloperCertificates": []}, ""),
                           ({}, "another"), ({"ProvisionedDevices": []}, ""),
                           ({"Entitlements": dict(data["Entitlements"], **{"application-identifier": "TEAM.wrong"})}, "")]:
        try:
            profile_info(dict(data, **changes), ids, phone)
        except ValueError:
            continue
        raise ValueError("Invalid test profile was accepted")
    print("PASS development profile checks")


if __name__ == "__main__":
    try:
        os.umask(0o077)
        test()
        mode = sys.argv[1]
        require(mode in ("test", "smoke", "sign"), "Choose test, smoke or sign")
        if mode != "test":
            with tempfile.TemporaryDirectory(dir=os.getenv("RUNNER_TEMP")) as tmp:
                (sign if mode == "sign" else package)(Path(tmp).resolve())
    except ValueError as error:
        sys.exit(str(error))
    except Exception as error:
        sys.exit("Signing failed: " + type(error).__name__)
