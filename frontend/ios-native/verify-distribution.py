#!/usr/bin/env python3
"""Check all App Store signatures and the shared container before saving a CI artifact."""
import datetime
import hashlib
import plistlib
import re
import subprocess
import sys
import tempfile
from pathlib import Path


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
    for entitlements in (profile["Entitlements"], signed):
        if bundle_id == "top.ihomy.app":
            formats = entitlements.get("com.apple.developer.nfc.readersession.formats", [])
            if not info.get("NFCReaderUsageDescription", "").strip() or not isinstance(formats, list) or "TAG" not in formats:
                raise ValueError("Check NFC Tag Reading in the main app signature and provisioning profile")
        if (
            entitlements.get("com.apple.developer.team-identifier") != team
            or entitlements.get("application-identifier") != f"{team}.{bundle_id}"
            or entitlements.get("get-task-allow")
            or "group.top.ihomy.app" not in entitlements.get("com.apple.security.application-groups", [])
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


def verify(export, team, version, build, expected_sha1=None):
    ipa, = export.glob("*.ipa")
    with tempfile.TemporaryDirectory() as handle:
        subprocess.run(["ditto", "-x", "-k", ipa, handle], check=True)
        app, = (Path(handle) / "Payload").glob("*.app")
        subprocess.run(["codesign", "--verify", "--deep", "--strict", app], check=True)
        bundles = [app, *(app / "PlugIns").glob("*.appex")]
        expected = {"top.ihomy.app", "top.ihomy.app.share", "top.ihomy.app.widgets"}
        for bundle in bundles:
            info = plistlib.loads((bundle / "Info.plist").read_bytes())
            bundle_id = info["CFBundleIdentifier"]
            if bundle_id not in expected or (bundle == app) != (bundle_id == "top.ihomy.app"):
                raise ValueError("Unexpected application or extension identifier")
            expected.remove(bundle_id)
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
        if expected:
            raise ValueError("Missing embedded extension")


if __name__ == "__main__":
    verify(Path(sys.argv[1]), *sys.argv[2:])
