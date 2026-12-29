#!/usr/bin/env python3
"""Check all App Store signatures and the shared container before saving a CI artifact."""
import argparse
import datetime
import hashlib
import plistlib
import re
import subprocess
import sys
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


def check_metadata(info, bundle_id, version, build):
    if (info["CFBundleIdentifier"], info["CFBundleShortVersionString"], info["CFBundleVersion"]) != (
        bundle_id, version, build
    ):
        raise ValueError(f"{bundle_id} has unexpected bundle metadata")
    if bundle_id == WATCH and (
        info.get("WKApplication") is not True or info.get("WKCompanionAppBundleIdentifier") != PHONE
        or info.get("WKRunsIndependentlyOfCompanionApp") is not False
    ):
        raise ValueError("Unexpected watch companion metadata")
    points = {GLANCE: "com.apple.widgetkit-extension", PHONE + ".widgets": "com.apple.widgetkit-extension",
              PHONE + ".share": "com.apple.share-services"}
    if bundle_id in points and info.get("NSExtension", {}).get("NSExtensionPointIdentifier") != points[bundle_id]:
        raise ValueError(f"{bundle_id} unexpected extension point")


def check_app(app, version, build=None, *, with_watch=False):
    """Check unsigned products or an archive before export. Does not verify signatures."""
    for bundle, info in embedded_bundles(app, with_watch):
        bundle_id = info["CFBundleIdentifier"]
        if build is None:
            build = info["CFBundleVersion"]
        check_metadata(info, bundle_id, version, build)
        executable = info.get("CFBundleExecutable", "")
        if not executable or Path(executable).name != executable or not (bundle / executable).is_file():
            raise ValueError(f"{bundle_id} missing executable")
        if not (bundle / "PrivacyInfo.xcprivacy").is_file():
            raise ValueError(f"{bundle_id} missing privacy manifest")


def check_bundle(info, signed, profile, team, bundle_id, version, build, *, apns=False, app_prefix=None):
    check_metadata(info, bundle_id, version, build)
    if profile["ExpirationDate"].replace(tzinfo=datetime.timezone.utc) <= datetime.datetime.now(datetime.timezone.utc):
        raise ValueError(f"{bundle_id} distribution profile expired")
    if profile.get("ProvisionedDevices") or profile.get("ProvisionsAllDevices"):
        raise ValueError(f"{bundle_id} does not have an App Store profile")
    if not profile["Entitlements"].get("beta-reports-active"):
        raise ValueError(f"{bundle_id} missing App Store distribution entitlement")
    # Legacy App ID prefixes can differ from the team. Never derive them from the unchecked app.
    prefixes = profile.get("ApplicationIdentifierPrefix", [team])
    if not isinstance(prefixes, list) or len(prefixes) != 1 or not isinstance(prefixes[0], str):
        raise ValueError(f"{bundle_id} unexpected App ID prefix")
    prefix = prefixes[0]
    if not re.fullmatch(r"[A-Z0-9]{10}", prefix):
        raise ValueError(f"{bundle_id} invalid App ID prefix")
    if bundle_id == PHONE and app_prefix is not None and prefix != app_prefix:
        raise ValueError("The AASA prefix must match the phone App ID prefix")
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
            if (entitlements.get("com.apple.developer.healthkit") is not True
                    or not info.get("NSHealthShareUsageDescription", "").strip()
                    or not info.get("NSHealthUpdateUsageDescription", "").strip()):
                raise ValueError("Check HealthKit and both usage descriptions")
            if apns and entitlements.get("aps-environment") != "production":
                raise ValueError("Check the production APNs entitlement")
            if app_prefix is not None:
                hosts = entitlements.get("com.apple.developer.associated-domains", [])
                allowed = entitlements is not signed and (hosts == "*" or (isinstance(hosts, list) and "*" in hosts))
                if not allowed and (not isinstance(hosts, list) or "applinks:ihomy.top" not in hosts):
                    raise ValueError("Check Associated Domains for ihomy.top")
        if (
            entitlements.get("com.apple.developer.team-identifier") != team
            or entitlements.get("application-identifier") != f"{prefix}.{bundle_id}"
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


def verify(export, team, version, build, expected_sha1=None, *, with_watch=False, apns=False, app_prefix=None):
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
            check_bundle(info, signed, profile, team, bundle_id, version, build, apns=apns, app_prefix=app_prefix)
            if expected_sha1 is not None:
                with tempfile.TemporaryDirectory() as output:
                    subprocess.run(["codesign", "--display", "--extract-certificates", bundle.resolve()],
                                   cwd=output, check=True)
                    check_signer((Path(output) / "codesign0").read_bytes(), profile, expected_sha1)
            print(f"{bundle_id} {version} ({build}) distribution signature and app group verified")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    if sys.argv[1:2] == ["--check-app"]:
        parser.description = "Check assembled application metadata and resources without signing or exporting."
        parser.add_argument("--check-app", type=Path, required=True)
        parser.add_argument("--with-watch", action="store_true")
        parser.add_argument("--build")
        args = parser.parse_args()
        version = (Path(__file__).resolve().parents[2] / "VERSION").read_text(encoding="utf-8-sig").strip()
        check_app(args.check_app, version.removeprefix("V"), args.build, with_watch=args.with_watch)
        print(f"{version} layout verified ({5 if args.with_watch else 3} bundles). Signatures not checked.")
        sys.exit(0)
    parser.add_argument("export", type=Path)
    parser.add_argument("team")
    parser.add_argument("version")
    parser.add_argument("build")
    parser.add_argument("expected_sha1", nargs="?")
    parser.add_argument("--with-watch", action="store_true")
    parser.add_argument("--apns", action="store_true", help="Require a production APNs entitlement")
    parser.add_argument("--app-prefix", help="Require the supplied AASA prefix and applinks:ihomy.top")
    verify(**vars(parser.parse_args()))
