"""Generate unsigned, opt-in release inputs outside the work tree."""
import argparse
import json
import plistlib
import re
from pathlib import Path
from xml.etree import ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
IOS = ROOT / "frontend/ios-native"
PATHS = ("/album", "/chat", "/kitchen", "/notification")
APP = "top.ihomy.app"
HOST = "ihomy.top"


def prepare(out, prefix=None, fingerprint=None, apns=False):
    out = out.resolve()
    if out.is_relative_to(ROOT) or not (prefix or fingerprint or apns):
        raise ValueError("Choose capabilities and a new directory outside the repository")
    if prefix is not None and not re.fullmatch("[A-Z0-9]{10}", prefix):
        raise ValueError("Expected the App ID prefix")
    if fingerprint is not None and not re.fullmatch(r"(?:[A-F0-9]{2}:){31}[A-F0-9]{2}", fingerprint):
        raise ValueError("Expected release certificate SHA-256, uppercase colon notation")
    version = (ROOT / "VERSION").read_text(encoding="utf-8-sig").strip().removeprefix("V")
    config = (IOS / "Config/App.xcconfig").read_text(encoding="utf-8-sig")
    if not re.search(r"^MARKETING_VERSION *= *" + re.escape(version) + r" *$", config, re.M):
        raise ValueError("Align MARKETING_VERSION with VERSION")
    ent = plistlib.loads((IOS / "Ihomy/Resources/Ihomy.entitlements").read_bytes())
    out.mkdir()
    web = out / ".well-known"
    if prefix or fingerprint:
        web.mkdir()
    if prefix:
        ent["com.apple.developer.associated-domains"] = ["applinks:" + HOST]
        detail = {"appIDs": [prefix + "." + APP], "components": [{"/": p} for p in PATHS] + [{"/": "/n/" + "?" * 22}]}
        (web / "apple-app-site-association").write_text(
            json.dumps({"applinks": {"details": [detail]}}, indent=2), encoding="utf-8")
    if apns:
        ent["aps-environment"] = "production"
    if prefix or apns:
        (out / "Ihomy.entitlements").write_bytes(plistlib.dumps(ent))
    if fingerprint:
        target = {"namespace": "android_app", "package_name": APP,
                  "sha256_cert_fingerprints": [fingerprint]}
        (web / "assetlinks.json").write_text(json.dumps([{
            "relation": ["delegate_permission/common.handle_all_urls"], "target": target
        }], indent=2), encoding="utf-8")
        ET.register_namespace("android", "http://schemas.android.com/apk/res/android")
        a = "{http://schemas.android.com/apk/res/android}"
        root = ET.Element("manifest")
        activity = ET.SubElement(ET.SubElement(root, "application"), "activity",
                                 {a+"name": ".MainActivity"})
        intent = ET.SubElement(activity, "intent-filter", {a+"autoVerify": "true"})
        ET.SubElement(intent, "action", {a+"name": "android.intent.action.VIEW"})
        for category in ("DEFAULT", "BROWSABLE"):
            ET.SubElement(intent, "category", {a+"name": "android.intent.category."+category})
        for path in PATHS:
            ET.SubElement(intent, "data", {a+"scheme": "https", a+"host": HOST, a+"path": path})
        ET.indent(root)
        ET.ElementTree(root).write(out / "AndroidManifest.xml", encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out", type=Path)
    parser.add_argument("--app-prefix")
    parser.add_argument("--android-sha256")
    parser.add_argument("--apns", action="store_true")
    args = parser.parse_args()
    prepare(args.out, args.app_prefix, args.android_sha256, args.apns)
