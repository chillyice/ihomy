#!/usr/bin/env python3
"""Check all App Store signatures and the shared container before saving a CI artifact."""
import datetime
import plistlib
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
        if (
            entitlements.get("com.apple.developer.team-identifier") != team
            or entitlements.get("application-identifier") != f"{team}.{bundle_id}"
            or entitlements.get("get-task-allow")
            or "group.top.ihomy.app" not in entitlements.get("com.apple.security.application-groups", [])
        ):
            raise ValueError(f"{bundle_id} unexpected signing entitlements")


def verify(export, team, version, build):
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
            print(f"{bundle_id} {version} ({build}) distribution signature and app group verified")
        if expected:
            raise ValueError("Missing embedded extension")


if __name__ == "__main__":
    verify(Path(sys.argv[1]), *sys.argv[2:])
