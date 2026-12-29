"""Offline inventory only. Never reads signing credentials or local overrides."""
import argparse
import json
import plistlib
import re
from collections import Counter
from pathlib import Path
from urllib.parse import urlsplit

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
IOS = ROOT / "frontend/ios-native"
APP = IOS / "Ihomy"


def read(path):
    return path.read_text(encoding="utf-8-sig")


def compare(actual, expected, label):
    if Counter(actual) != Counter(expected):
        raise ValueError(f"{label} changed: {Counter(actual) - Counter(expected)}, "
                         f"missing: {Counter(expected) - Counter(actual)}")


def inventory(groups):
    routes = [r for names in groups.values() for r in names.split()]
    if not routes or len(routes) != len(set(routes)):
        raise ValueError("Empty or duplicate scope")
    core = APP / "Core/Routing"
    compare(re.findall(r"^    case (\w+)", read(core / "NativeRoute.swift"), re.M),
            routes, "NativeRoute")
    destination = read(core / "RouteDestination.swift")
    compare(re.findall(r"^\s*case \.(\w+)", destination, re.M), routes, "RouteDestination")
    tools = re.findall(r'^\s*case "([^"]+)"', destination, re.M)
    native_ai = "ai-playground" in tools
    if native_ai != (APP / "Features/Tools/AiWorkspaceView.swift").is_file():
        raise ValueError("AI workspace route and source disagree")
    expected = "image file color unit world-time almanac markdown loan".split()
    compare(tools, expected + (["ai-playground"] if native_ai else []), "Native tools")
    print("ai-playground:", "native route" if native_ai else "check Web fallback")
    if not re.search(r"case \.games:\s*GamesHomeView\(\)", destination):
        raise ValueError("Check native games entry point")
    calls = []
    for path in APP.rglob("*.swift"):
        # Include explicit initializers. An unfamiliar first argument still requires review.
        for arg in re.findall(r'WebModuleView\s*(?:\.\s*init\s*)?\(\s*(?:path\s*:\s*([^,\n]+))?', read(path)):
            calls.append(f"{path.stem}:{arg.strip() or '<unresolved>'}")
    compare(calls, [
        'RouteDestination:"/games/homestead"',
        'RouteDestination:path', r'RouteDestination:"/tools/\(id)"',
        r'BitPouchToolsView:"/bit-pouch/tools/\(tool.id)"',
        'SettingsHealthPanel:HealthImportPage.path', 'ChatComposerView:"/chat"',
        'KitchenMealsView:"/kitchen/meal"'
    ] + (['AiWorkspaceView:"/tools/ai-playground"'] if native_ai else []), "Web entry points")
    return len(routes), len(calls)


def identity(data):
    config = read(IOS / "Config/App.xcconfig")
    version = read(ROOT / "VERSION").strip()
    for key, value in {
        "MARKETING_VERSION": version.removeprefix("V"),
        "PRODUCT_BUNDLE_IDENTIFIER": data["bundle"],
        "IHOMY_APP_GROUP": data["group"],
        "IHOMY_API_BASE": data["api"]
    }.items():
        if re.findall(rf"^{key}\s*=\s*(.+)$", config.replace("$()", ""), re.M) != [value]:
            raise ValueError(f"Check {key}")
    project = read(IOS / "project.yml")
    for target, suffix in [("Ihomy", ""), ("IhomyShare", ".share"), ("IhomyWidgets", ".widgets")]:
        base = IOS / target
        ent = plistlib.loads(((base if suffix else base / "Resources") /
                              f"{target}.entitlements").read_bytes())
        if ent.get("com.apple.security.application-groups") != [data["group"]]:
            raise ValueError(f"Check {target} group")
        if not suffix:
            info = plistlib.loads((base / "Resources/Info.plist").read_bytes())
            if not info.get("NFCReaderUsageDescription", "").strip() or ent.get(
                    "com.apple.developer.nfc.readersession.formats") != ["TAG"]:
                raise ValueError("Check main app NFC reading capability and usage description")
            if (ent.get("com.apple.developer.healthkit") is not True
                    or not info.get("NSHealthShareUsageDescription", "").strip()
                    or not info.get("NSHealthUpdateUsageDescription", "").strip()):
                raise ValueError("Check main app HealthKit and both usage descriptions")
        if suffix:
            section = re.split(r"\n  \w+:", project.split(f"\n  {target}:\n", 1)[1], maxsplit=1)[0]
            if re.search(r"PRODUCT_BUNDLE_IDENTIFIER:\s*(\S+)", section)[1] != data["bundle"] + suffix:
                raise ValueError(f"Check {target} ID")
        manifest = plistlib.loads((base / "Resources/PrivacyInfo.xcprivacy").read_bytes())
        check_privacy(target, manifest)
    android = read(ROOT / "frontend/android-native/app/build.gradle.kts")
    for key, value in [("ihomyApplicationId", data["android"]), ("ihomyApiBase", data["api"])]:
        if not re.search(rf'^val {key} = .* \?: "{re.escape(value)}"\s*$', android, re.M):
            raise ValueError(f"Check Android default {key}")
    policy = read(ROOT / "backend/src/main/resources/privacy-agreement.json")
    if any(data[k] not in policy for k in ("operator", "contact")):
        raise ValueError("Check privacy contact")
    return version


def check_privacy(target, manifest):
    required = {
        "Ihomy": {"UserDefaults": {"CA92.1", "1C8F.1"}, "SystemBootTime": {"35F9.1"},
                  "FileTimestamp": {"3B52.1"}},
        "IhomyWidgets": {"UserDefaults": {"1C8F.1"}},
        "IhomyShare": {"FileTimestamp": {"C617.1"}, "UserDefaults": {"1C8F.1"}},
    }
    declared = {item["NSPrivacyAccessedAPIType"]: set(item["NSPrivacyAccessedAPITypeReasons"])
                for item in manifest["NSPrivacyAccessedAPITypes"]}
    for api, reasons in required[target].items():
        if not reasons.issubset(declared.get("NSPrivacyAccessedAPICategory" + api, set())):
            raise ValueError(f"{target}: check {api} privacy reasons")


def pending(data):
    fields = ["appIcp", "appPolice", "region", "backupDays", "privacyUrl", "supportUrl"]
    missing = [k for k in fields if not data.get(k)]
    if data.get("appIcp") and not re.fullmatch(r".ICP备\d+号-\d+A", data["appIcp"]):
        raise ValueError("Expected App ICP number, not website ICP")
    days = data.get("backupDays")
    if days is not None and (type(days) is not int or days < 1):
        raise ValueError("Invalid backupDays")
    for k in ("privacyUrl", "supportUrl"):
        if data.get(k):
            url = urlsplit(data[k])
            if url.scheme != "https" or url.netloc != "ihomy.top" or url.path in ("", "/"):
                raise ValueError(f"Check {k}")
    return missing


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--require-fields", action="store_true")
    args = parser.parse_args()
    filing = json.loads(read(HERE / "filing.json"))
    routes, calls = inventory(json.loads(read(HERE / "scope.json")))
    print(identity(filing), routes, "routes,", calls, "WebModuleView calls. Source only.")
    missing = pending(filing)
    print("Unconfirmed fields:", ", ".join(missing) or "none")
    print("No verification of portal records, signed IPA, runtime access or approval.")
    if args.require_fields and missing:
        raise SystemExit(2)
