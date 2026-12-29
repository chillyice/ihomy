"""Unsigned, isolated Store compilation. Never exports an IPA or calls App Store Connect."""
import argparse
import json
import plistlib
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
FRONT = ROOT / "frontend"
IOS = FRONT / "ios"
WEB = FRONT / "dist-ios-store"
APP_ID = "top.ihomy.app"
EXTENSIONS = {"IhomyWidgets": "com.apple.widgetkit-extension", "IhomyShare": "com.apple.share-services"}
VERSION = (ROOT / "VERSION").read_text(encoding="utf-8").strip()
BLOCKED_JS = (b"IhomyUpdater", b"/files/app/web/latest.json", b"ihomy:ios:checkUpdates",
              b".github/workflows/ios-ipa.yml", b"ihomy-web-V")
PERMISSIONS = ROOT / "docs/设计想法/功能/iOS数据与权限清单.md"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def plist(path):
    return plistlib.loads(path.read_bytes())


def check_config(config):
    require(config.get("appId") == APP_ID and config.get("webDir") == "dist", "Wrong Capacitor app or webDir")
    server = config.get("server", {})
    require(not any(server.get(k) for k in ("url", "allowNavigation", "appStartPath")), "Unexpected server override")


def prepare_store(ios):
    """Apply the Store-only entitlement, bridge, permission and privacy resource set to a copy."""
    require(ios.resolve() != IOS.resolve(), "Use a disposable project")
    app = ios / "App"
    project = app / "App.xcodeproj/project.pbxproj"
    text = project.read_text(encoding="utf-8")
    require("path = IhomyPluginsSystem.swift;" in text, "Review Store bridge reference")
    text = text.replace("path = IhomyPluginsSystem.swift;", 'path = "../../Store/IhomyStore.swift";')
    text = text.replace("App/HealthApp.entitlements", "App/App.entitlements")
    info = app / "App/Info.plist"
    source = plist(info)
    for k in list(source):
        if k.endswith("UsageDescription") or k in ("BGTaskSchedulerPermittedIdentifiers", "UIBackgroundModes"):
            del source[k]
    source["NSCameraUsageDescription"] = "如选择拍照，将照片添加到你确认的相册。"
    source["NSPhotoLibraryUsageDescription"] = "选择照片并在确认后添加到你的家庭或私人相册。"
    source["UIApplicationShortcutItems"] = [s for s in source["UIApplicationShortcutItems"]
                                             if s["UIApplicationShortcutItemType"] in ("schedule", "album")]
    info.write_bytes(plistlib.dumps(source))
    share = app / "IhomyShare/Info.plist"
    source = plist(share)
    source["NSExtension"]["NSExtensionAttributes"]["NSExtensionActivationRule"] = {
        "NSExtensionActivationSupportsImageWithMaxCount": 10
    }
    share.write_bytes(plistlib.dumps(source))
    phases = ("504EC3021FED79650016851F", "D1000005D1000005D1000005", "D1000008D1000008D1000008")
    for n, (target, phase) in enumerate(zip(("App", *EXTENSIONS), phases)):
        ref = f"F81{n:021X}"
        obj = f"F82{n:021X}"
        source = ios / "Store" / target / "PrivacyInfo.xcprivacy"
        require(plist(source)["NSPrivacyTracking"] is False, "Check privacy declaration")
        text = text.replace("/* Begin PBXFileReference section */", "/* Begin PBXFileReference section */\n"
                            f'{ref} = {{isa = PBXFileReference; lastKnownFileType = text.xml; path = "../Store/{target}/PrivacyInfo.xcprivacy"; sourceTree = SOURCE_ROOT; }};')
        text = text.replace("/* Begin PBXBuildFile section */", "/* Begin PBXBuildFile section */\n"
                            f"{obj} = {{isa = PBXBuildFile; fileRef = {ref}; }};")
        anchor = text.index("files = (", text.index(phase + " /* Resources */ = {")) + len("files = (")
        text = text[:anchor] + obj + "," + text[anchor:]
    project.write_bytes(text.encode("utf-8"))


def check_sources():
    require(re.fullmatch(r"V\d+\.\d+", VERSION), "Invalid VERSION")
    check_config(json.loads((FRONT / "capacitor.config.json").read_text(encoding="utf-8")))
    project = (IOS / "App/App.xcodeproj/project.pbxproj").read_text(encoding="utf-8")
    main = IOS / "App/App"
    info = plist(main / "Info.plist")
    require(info.get("NSSupportsLiveActivities") is True, "Live Activities capability missing")
    for target, kind in EXTENSIONS.items():
        ext = plist(IOS / "App" / target / "Info.plist")
        require(ext["NSExtension"]["NSExtensionPointIdentifier"] == kind, target)
        require(f"{target}.appex in Embed App Extensions */," in project, f"{target} not embedded")
    for file in ("HealthApp.entitlements", "App.entitlements"):
        groups = plist(main / file)["com.apple.security.application-groups"]
        require(groups == ["group." + APP_ID], f"Wrong App Group in {file}")
    inventory = PERMISSIONS.read_text(encoding="utf-8")
    usage = {k for k in info if k.endswith("UsageDescription")}
    listed = set(re.findall(r"\x60(NS\w+UsageDescription)\x60", inventory))
    require(usage == listed and all(info[k].strip() for k in usage), f"Check usage descriptions: {usage ^ listed}")
    print(f"{VERSION}: project, extensions, App Group and {len(usage)} usage descriptions checked")


def check_web(web):
    marker = json.loads((web / "ios-store.json").read_text(encoding="utf-8"))
    require(marker == {"channel": "ios-store", "version": VERSION}, "Wrong Store assets or VERSION")
    require((web / "index.html").is_file() and not (web / "sw.js").exists(), "Missing entry or unexpected SW")
    scripts = list((web / "assets").rglob("*.js"))
    require(scripts, "Missing JS chunks")
    for name in ("game-assets.json", "mini-games", "emulatorjs", "ruffle"):
        require(not (web / name).exists(), "Unexpected external game asset: " + name)
    for path in scripts:
        data = path.read_bytes()
        for token in BLOCKED_JS:
            require(token not in data, f"Updater marker {token!r} in {path.name}")
    print(f"{len(scripts)} JS chunks checked in {web.name}")


def check_app(app, platform):
    embedded = app / "PlugIns"
    require({p.stem for p in embedded.glob("*.appex")} == set(EXTENSIONS), "Wrong embedded extensions")
    for target in ("App", *EXTENSIONS):
        bundle = app if target == "App" else embedded / (target + ".appex")
        info = plist(bundle / "Info.plist")
        expected_id = APP_ID if target == "App" else APP_ID + "." + target
        require(info["CFBundleIdentifier"] == expected_id, f"Wrong identifier for {target}")
        require(info["CFBundleShortVersionString"] == VERSION[1:], f"Wrong version for {target}")
        require(info["DTPlatformName"] == platform, f"Wrong SDK for {target}")
        binary = (bundle / info["CFBundleExecutable"]).read_bytes()
        require(binary, f"Empty executable: {target}")
        require(plist(bundle / "PrivacyInfo.xcprivacy") == plist(IOS / "Store" / target / "PrivacyInfo.xcprivacy"),
                f"Wrong privacy manifest for {target}")
        if target == "App":
            require(b"IhomyStorePlugin" in binary, "Store bridge missing")
            require(b"IhomyLockedWebView" in binary, "WebView directory lock missing")
            for marker in (b"IhomyUpdater", b"IhomyWebLaunch", b"IhomyWebArchive", b"IhomyWebRelease"):
                require(marker not in binary, f"Unexpected updater in binary: {marker!r}")
        else:
            require(info["NSExtension"]["NSExtensionPointIdentifier"] == EXTENSIONS[target], target)
        print(f"{platform}: {target} {len(binary)} bytes")
    check_config(json.loads((app / "capacitor.config.json").read_text(encoding="utf-8")))
    check_web(app / "public")


def build():
    require(sys.platform == "darwin" and shutil.which("xcodebuild"), "Both builds require macOS and Xcode")
    subprocess.run(["xcodebuild", "-version"], check=True)
    subprocess.run(["npm", "run", "ios:store:web"], cwd=FRONT, check=True)
    check_web(WEB)
    # Sync only a disposable copy. The personal project's public/, SPM and Capacitor files stay intact.
    with tempfile.TemporaryDirectory(prefix="ihomy-store-") as tmp:
        stage = Path(tmp)
        for file in ("package.json", "package-lock.json", "capacitor.config.json"):
            shutil.copy2(FRONT / file, stage / file)
        (stage / "scripts").mkdir()
        shutil.copy2(FRONT / "scripts/app-game-assets.mjs", stage / "scripts")
        (stage / "node_modules").symlink_to(FRONT / "node_modules", target_is_directory=True)
        shutil.copytree(IOS, stage / "ios", ignore=shutil.ignore_patterns(
            "public", ".build", "build", "DerivedData", "xcuserdata", "Pods", "capacitor.config.json", "config.xml"))
        prepare_store(stage / "ios")
        shutil.copytree(FRONT / "public/app-icons", stage / "public/app-icons")
        shutil.copytree(WEB, stage / "dist")
        subprocess.run([FRONT / "node_modules/.bin/cap", "sync", "ios"], cwd=stage, check=True)
        for sdk, destination in (("iphonesimulator", "iOS Simulator"), ("iphoneos", "iOS")):
            derived = stage / "derived"
            subprocess.run([
                "xcodebuild", "-quiet", "-project", "App.xcodeproj", "-scheme", "App",
                "-configuration", "Release", "-xcconfig", "../Store.xcconfig",
                "-sdk", sdk, "-destination", f"generic/platform={destination}",
                "-derivedDataPath", derived, "CODE_SIGNING_ALLOWED=NO", "CODE_SIGNING_REQUIRED=NO",
                f"MARKETING_VERSION={VERSION[1:]}", "build",
            ], cwd=stage / "ios/App", check=True)
            check_app(derived / "Build/Products" / ("Release-" + sdk) / "App.app", sdk)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--check", action="store_true", help="cross-platform source checks only")
    mode.add_argument("--check-web", action="store_true", help="also inspect an existing Store web build")
    mode.add_argument("--build", action="store_true", help="macOS: build both SDKs in a temporary project")
    args = parser.parse_args()
    check_sources()
    if args.check_web:
        check_web(WEB)
    elif args.build:
        build()
