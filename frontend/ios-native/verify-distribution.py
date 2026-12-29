#!/usr/bin/env python3
"""Check all App Store signatures and the shared container before saving a CI artifact."""
import argparse
import datetime
import hashlib
import plistlib
import re
import subprocess
import tempfile
from pathlib import Path


PHONE = "top.ihomy.app"
WATCH = PHONE + ".watchkitapp"
GLANCE = WATCH + ".glance"


def embedded_bundles(app, with_watch=False):
    """Match both the exact identifiers and the containing bundle, before checking signatures."""
    phones = list((app / "PlugIns").glob("*.appex"))
    watches = list((app / "Watch").glob("*.app"))
    if len(phones) != 2 or len(watches) != int(with_watch) or any((app / "PlugIns").glob("*.app")):
        raise ValueError("Unexpected embedded applications or extensions")
    expected = {app: {PHONE}}
    phone_ids = {PHONE + ".share", PHONE + ".widgets"}
    for extension in phones:
        expected[extension] = phone_ids
    if with_watch:
        watch = watches[0]
        complications = list((watch / "PlugIns").glob("*.appex"))
        if len(complications) != 1:
            raise ValueError("Expected one embedded watch complication")
        expected[watch] = {WATCH}
        expected[complications[0]] = {GLANCE}
    seen = set()
    for path, accepted in expected.items():
        info = plistlib.loads((path / "Info.plist").read_bytes())
        identifier = info["CFBundleIdentifier"]
        if identifier in seen or identifier not in accepted:
            raise ValueError("Unexpected application or extension identifier")
        seen.add(identifier)
        yield path, info


def check_bundle(info, signed, profile, team, bundle_id, version, build):
    if (info["CFBundleIdentifier"], info["CFBundleShortVersionString"], info["CFBundleVersion"]) != (
        bundle_id, version, build
    ):
        raise ValueError(f"{bundle_id} has unexpected bundle metadata")
    if profile["ExpirationDate"].replace(tzinfo=datetime.timezone.utc) <= datetime.datetime.now(datetime.timezone.utc):
        raise ValueError(f"{bundle_id} distribution profile expired")
    if profile.get("ProvisionedDevices") or profile.get("ProvisionsAllDevices"):
        raise ValueError(f"{bundle_id} does not have an App Store profile")
    if not profile["Entitlements"].get("beta-reports-active"):
        raise ValueError(f"{bundle_id} missing App Store distribution entitlement")
    if bundle_id == WATCH and (
        info.get("WKApplication") is not True or info.get("WKCompanionAppBundleIdentifier") != PHONE
        or info.get("WKRunsIndependentlyOfCompanionApp") is not False
    ):
        raise ValueError("Unexpected watch companion metadata")
    if bundle_id == GLANCE and (
        info.get("NSExtension", {}).get("NSExtensionPointIdentifier") != "com.apple.widgetkit-extension"
    ):
        raise ValueError("Unexpected complication metadata")
    watch = bundle_id in (WATCH, GLANCE)
    expected_group = "group.top.ihomy.app.watch" if watch else "group.top.ihomy.app"
    for entitlements in (profile["Entitlements"], signed):
        groups = entitlements.get("com.apple.security.application-groups", [])
        if not isinstance(groups, list) or expected_group not in groups:
            raise ValueError(f"{bundle_id} missing application group")
        if (watch and set(groups) != {expected_group}) or (not watch and "group.top.ihomy.app.watch" in groups):
            raise ValueError("The watch and the phone cannot share an application group")
        if bundle_id == "top.ihomy.app":
            formats = entitlements.get("com.apple.developer.nfc.readersession.formats", [])
            if not info.get("NFCReaderUsageDescription", "").strip() or not isinstance(formats, list) or "TAG" not in formats:
                raise ValueError("Check NFC Tag Reading in the main app signature and provisioning profile")
        if (
            entitlements.get("com.apple.developer.team-identifier") != team
            or entitlements.get("application-identifier") != f"{team}.{bundle_id}"
            or entitlements.get("get-task-allow")
        ):
            raise ValueError(f"{bundle_id} unexpected signing entitlements")


def check_signer(leaf, profile, expected_sha1):
    # SHA-1 is the filing identifier. codesign verifies the actual signature.
    fingerprint = re.sub(r"[:\s]", "", expected_sha1).lower()
    if not re.fullmatch("[0-9a-f]{40}", fingerprint):
        raise ValueError("Invalid filing certificate SHA-1")
    if leaf not in profile.get("DeveloperCertificates", []):
        raise ValueError("Signing certificate missing from profile")
    if hashlib.sha1(leaf, usedforsecurity=False).hexdigest() != fingerprint:
        raise ValueError("Signing certificate differs from filing")


def verify(export, team, version, build, expected_sha1=None, *, with_watch=False):
    ipa, = export.glob("*.ipa")
    with tempfile.TemporaryDirectory() as handle:
        subprocess.run(["ditto", "-x", "-k", ipa, handle], check=True)
        app, = (Path(handle) / "Payload").glob("*.app")
        subprocess.run(["codesign", "--verify", "--deep", "--strict", app], check=True)
        for bundle, info in embedded_bundles(app, with_watch):
            bundle_id = info["CFBundleIdentifier"]
            profile = plistlib.loads(subprocess.check_output(
                ["security", "cms", "-D", "-i", bundle / "embedded.mobileprovision"]
            ))
            signed = plistlib.loads(subprocess.check_output(["codesign", "--display", "--entitlements", "-", "--xml", bundle]))
            check_bundle(info, signed, profile, team, bundle_id, version, build)
            if expected_sha1 is not None:
                with tempfile.TemporaryDirectory() as output:
                    subprocess.run(["codesign", "--display", "--extract-certificates", bundle.resolve()],
                                   cwd=output, check=True)
                    check_signer((Path(output) / "codesign0").read_bytes(), profile, expected_sha1)
            print(f"{bundle_id} {version} ({build}) distribution signature and app group verified")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("export", type=Path)
    parser.add_argument("team")
    parser.add_argument("version")
    parser.add_argument("build")
    parser.add_argument("expected_sha1", nargs="?")
    parser.add_argument("--with-watch", action="store_true")
    verify(**vars(parser.parse_args()))
