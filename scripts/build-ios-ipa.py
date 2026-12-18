"""Build the main ihomy app for local signing on a personal iPhone."""

import argparse
import hashlib
from pathlib import Path
import plistlib
import re
import shutil
import subprocess
import tempfile
import zipfile


ROOT = Path(__file__).resolve().parents[1]
IOS = ROOT / "frontend/ios/App"
PROJECT = IOS / "App.xcodeproj/project.pbxproj"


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
        executable = archive.getinfo(prefix + info["CFBundleExecutable"])
        if not (executable.external_attr >> 16) & 0o111:
            raise ValueError("App executable permissions lost")
        for resource in ("public/index.html", "capacitor.config.json"):
            if not archive.getinfo(prefix + resource).file_size:
                raise ValueError(f"Empty resource: {resource}")
        if any(".appex/" in path or path.endswith("embedded.mobileprovision")
               or path.startswith(prefix + "_CodeSignature/") for path in archive.namelist()):
            raise ValueError("Unexpected extension, provisioning profile or main signature")


def build(output, project, version):
    sha = subprocess.check_output(["git", "rev-parse", "--short=10", "HEAD"],
                                  cwd=ROOT, text=True).strip()
    output.mkdir(parents=True, exist_ok=True)
    ipa = output / f"ihomy-V{version}-{sha}-unsigned.ipa"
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
    if args.check:
        print(f"Personal project ready ({version})")
    elif args.output:
        build(args.output.resolve(), project, version[1:])
    else:
        parser.error("specify an output directory or --check")


if __name__ == "__main__":
    main()
