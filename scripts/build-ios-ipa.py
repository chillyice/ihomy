"""Build the main ihomy app for local signing on a personal iPhone."""

import argparse
import hashlib
import json
from pathlib import Path
import plistlib
import re
import shutil
import struct
import subprocess
import tempfile
import zipfile


ROOT = Path(__file__).resolve().parents[1]
IOS = ROOT / "frontend/ios/App"
PROJECT = IOS / "App.xcodeproj/project.pbxproj"
ALTERNATE_ICONS = {"window-light", "leaf-dark", "leaf-light"}


def verify_icon_sets(project):
    settings = re.findall(r"ASSETCATALOG_COMPILER_ALTERNATE_APPICON_NAMES\s*=\s*([^;]+);", project)
    if len(settings) != 2 or any(set(re.findall(r"[\w-]+", value)) != ALTERNATE_ICONS for value in settings):
        raise ValueError("Check alternate app icons for Debug and Release")
    for name in {"AppIcon"} | ALTERNATE_ICONS:
        folder = IOS / "App/Assets.xcassets" / f"{name}.appiconset"
        catalog = json.loads((folder / "Contents.json").read_text(encoding="utf-8"))
        images = catalog["images"]
        if len(images) != 1 or images[0].get("appearances"):
            raise ValueError(f"Expected a single icon independent of system appearance: {name}")
        with (folder / images[0]["filename"]).open("rb") as source:
            header = source.read(26)
        if (not header.startswith(b"\x89PNG\r\n\x1a\n")
                or struct.unpack(">IIBB", header[16:26]) != (1024, 1024, 8, 2)):
            raise ValueError(f"Expected a 1024x1024 RGB PNG: {name}")


def personal_project():
    # Keep the full project untouched. Only remove the App target's extension
    # copy phase and its two extension dependencies in a temporary sibling.
    project = PROJECT.read_text(encoding="utf-8")
    start = project.index("504EC3031FED79650016851F /* App */ = {")
    end = project.index("productName = App;", start)
    target = project[start:end]
    for ref, label in (
        ("D1000009", "Embed App Extensions"),
        ("F1000001", "PBXTargetDependency"),
        ("F1000003", "PBXTargetDependency"),
    ):
        entry = f"{ref * 3} /* {label} */,"
        if target.count(entry) != 1:
            raise ValueError(f"Check App target extension references: {entry}")
        target = target.replace(entry, "")
    if not re.search(r"dependencies = \(\s*\);", target):
        raise ValueError("Unexpected App target dependency. Review personal build settings.")
    return project[:start] + target + project[end:]


def verify_package(ipa, version):
    prefix = "Payload/App.app/"
    with zipfile.ZipFile(ipa) as archive:
        corrupt = archive.testzip()
        if corrupt:
            raise ValueError(f"Bad CRC: {corrupt}")
        info = plistlib.loads(archive.read(prefix + "Info.plist"))
        if (info["CFBundleIdentifier"] != "top.ihomy.app"
                or info["CFBundleShortVersionString"] != version
                or info["CFBundleSupportedPlatforms"] != ["iPhoneOS"]):
            raise ValueError("Incorrect application, version or platform")
        for key in ("CFBundleIcons", "CFBundleIcons~ipad"):
            if key == "CFBundleIcons~ipad" and key not in info:
                continue
            icons = info.get(key, {})
            missing = ALTERNATE_ICONS.difference(icons.get("CFBundleAlternateIcons", {}))
            if missing:
                raise ValueError(f"Missing alternate app icons in {key}: {sorted(missing)}")
        executable = archive.getinfo(prefix + info["CFBundleExecutable"])
        if not (executable.external_attr >> 16) & 0o111:
            raise ValueError("App executable permissions lost")
        for resource in ("public/index.html", "capacitor.config.json"):
            if not archive.getinfo(prefix + resource).file_size:
                raise ValueError(f"Empty resource: {resource}")
        if any(".appex/" in path or path.endswith("embedded.mobileprovision") for path in archive.namelist()):
            raise ValueError("Unexpected extension or provisioning profile")
        if not info.get("NSHealthShareUsageDescription") or info.get("NSHealthUpdateUsageDescription"):
            raise ValueError("Expected read-only HealthKit usage description")
        archive.getinfo(prefix + "_CodeSignature/CodeResources")


def prepare_for_resigning(app, work):
    # An ad-hoc signature carries the requested capabilities to the local signing
    # tool. Installation still requires an Apple provisioning profile and re-sign.
    main = plistlib.loads((IOS / "App/HealthApp.entitlements").read_bytes())
    # Personal/free signing has no Associated Domains capability, so password
    # autofill stays hidden in this package; keep only HealthKit when re-signing.
    entitlements = {"com.apple.developer.healthkit": True}
    if main.get("com.apple.developer.healthkit") is not True:
        raise ValueError("Missing HealthKit capability on App")
    path = Path(work) / "personal.entitlements"
    path.write_bytes(plistlib.dumps(entitlements))
    for framework in sorted((app / "Frameworks").glob("*.framework")):
        subprocess.run(["codesign", "--force", "--sign", "-", "--timestamp=none", framework], check=True)
    subprocess.run(["codesign", "--force", "--sign", "-", "--timestamp=none",
                    "--entitlements", path, "--generate-entitlement-der", app], check=True)
    subprocess.run(["codesign", "--verify", "--deep", "--strict", app], check=True)
    # Recent macOS prints a human-readable representation unless XML is requested.
    signed = subprocess.check_output(["codesign", "-d", "--entitlements", "-", "--xml", app])
    if plistlib.loads(signed.strip(), fmt=plistlib.FMT_XML) != entitlements:
        raise ValueError("Personal build must request only HealthKit")


def build(output, project, version):
    sha = subprocess.check_output(["git", "rev-parse", "--short=10", "HEAD"],
                                  cwd=ROOT, text=True).strip()
    output.mkdir(parents=True, exist_ok=True)
    ipa = output / f"ihomy-V{version}-{sha}-resign.ipa"
    with tempfile.TemporaryDirectory(dir=IOS, suffix=".xcodeproj") as copy, \
            tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as work:
        (Path(copy) / PROJECT.name).write_text(project, encoding="utf-8")
        derived = Path(work) / "DerivedData"
        subprocess.run(["xcodebuild", "-version"], check=True)
        subprocess.run([
            "xcodebuild", "-quiet", "-project", copy, "-scheme", "App",
            "-configuration", "Release", "-sdk", "iphoneos",
            "-destination", "generic/platform=iOS", "-derivedDataPath", derived,
            "CODE_SIGNING_ALLOWED=NO", "CODE_SIGNING_REQUIRED=NO",
            "CODE_SIGN_IDENTITY=", "CODE_SIGN_ENTITLEMENTS=",
            "SWIFT_ACTIVE_COMPILATION_CONDITIONS=$(inherited) IHOMY_PERSONAL",
            f"MARKETING_VERSION={version}", "build",
        ], cwd=IOS, check=True)
        payload = Path(work) / "Payload"
        payload.mkdir()
        app = payload / "App.app"
        shutil.move(derived / "Build/Products/Release-iphoneos/App.app", app)
        executable = plistlib.loads((app / "Info.plist").read_bytes())["CFBundleExecutable"]
        subprocess.run(["xcrun", "lipo", app / executable, "-verify_arch", "arm64"], check=True)
        prepare_for_resigning(app, work)
        subprocess.run(["ditto", "-c", "-k", "--norsrc", "--keepParent", payload, ipa], check=True)
        verify_package(ipa, version)
    digest = hashlib.sha256()
    with ipa.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    checksum = f"{digest.hexdigest()}  {ipa.name}\n"
    ipa.with_suffix(".ipa.sha256").write_text(checksum, encoding="ascii")
    print(checksum, end="")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", nargs="?", type=Path)
    parser.add_argument("--check", action="store_true", help="check the project without Xcode")
    args = parser.parse_args()
    version = (ROOT / "VERSION").read_text(encoding="utf-8-sig").strip()
    if not re.fullmatch(r"V\d+\.\d+", version):
        raise ValueError("Invalid project VERSION")
    project = personal_project()
    verify_icon_sets(project)
    if args.check:
        print(f"Personal project ready ({version})")
    elif args.output:
        build(args.output.resolve(), project, version[1:])
    else:
        parser.error("specify an output directory or --check")


if __name__ == "__main__":
    main()
