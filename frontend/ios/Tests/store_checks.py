"""Exercise the Store artifact verifier using synthetic bundles, without Xcode or credentials."""
import importlib.util
import json
import shutil
import plistlib
import tempfile
import unittest
from pathlib import Path

script = Path(__file__).resolve().parents[3] / "scripts/build-ios-store.py"
spec = importlib.util.spec_from_file_location("store_build", script)
store = importlib.util.module_from_spec(spec)
spec.loader.exec_module(store)


class StoreChecks(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.app = Path(temp.name) / "App.app"
        self.web = self.app / "public"
        (self.web / "assets").mkdir(parents=True)
        (self.web / "index.html").write_text("<html></html>", encoding="utf-8")
        (self.web / "assets/main.js").write_text("console.log(1)", encoding="utf-8")
        (self.web / "ios-store.json").write_text(json.dumps({
            "version": store.VERSION, "channel": "ios-store",
        }), encoding="utf-8")
        (self.app / "capacitor.config.json").write_bytes((store.FRONT / "capacitor.config.json").read_bytes())
        for target in ("App", *store.EXTENSIONS):
            bundle = self.app if target == "App" else self.app / "PlugIns" / (target + ".appex")
            bundle.mkdir(parents=True, exist_ok=True)
            info = {
                "CFBundleIdentifier": store.APP_ID if target == "App" else store.APP_ID + "." + target,
                "CFBundleShortVersionString": store.VERSION[1:], "CFBundleExecutable": target,
                "DTPlatformName": "iphoneos",
            }
            if target != "App":
                info["NSExtension"] = {"NSExtensionPointIdentifier": store.EXTENSIONS[target]}
            (bundle / "Info.plist").write_bytes(plistlib.dumps(info))
            shutil.copy2(store.IOS / "Store" / target / "PrivacyInfo.xcprivacy", bundle)
            (bundle / target).write_bytes(b"IhomyStorePlugin IhomyLockedWebView" if target == "App" else b"extension")

    def test_project_and_complete_bundle(self):
        store.check_sources()
        store.check_app(self.app, "iphoneos")

    def test_manual_mac_runs_only(self):
        workflows = store.IOS.parent.parent / ".github/workflows"
        for name in ("ios-ipa.yml", "ios-store-check.yml"):
            text = (workflows / name).read_text(encoding="utf-8")
            triggers = text.split("\non:\n", 1)[1].split("\n\n", 1)[0].strip()
            self.assertEqual(triggers, "workflow_dispatch:")

    def test_external_games_and_wrong_privacy_rejected(self):
        public = self.web
        (public / "emulatorjs").mkdir()
        with self.assertRaisesRegex(ValueError, "Unexpected external game asset"):
            store.check_web(public)
        (public / "emulatorjs").rmdir()
        (self.app / "PrivacyInfo.xcprivacy").write_bytes(plistlib.dumps({"NSPrivacyTracking": True}))
        with self.assertRaisesRegex(ValueError, "Wrong privacy"):
            store.check_app(self.app, "iphoneos")

    def test_staged_project(self):
        ios = self.app.parent / "ios"
        shutil.copytree(store.IOS, ios, ignore=shutil.ignore_patterns("public", "build", ".build", "Pods"))
        store.prepare_store(ios)
        pbx = (ios / "App/App.xcodeproj/project.pbxproj").read_text(encoding="utf-8")
        self.assertEqual(pbx.count("/PrivacyInfo.xcprivacy"), 3)
        self.assertNotIn("HealthApp.entitlements", pbx)
        info = store.plist(ios / "App/App/Info.plist")
        self.assertNotIn("UIBackgroundModes", info)
        self.assertEqual({k for k in info if k.endswith("UsageDescription")},
                         {"NSCameraUsageDescription", "NSPhotoLibraryUsageDescription"})
        self.assertEqual(len(info["UIApplicationShortcutItems"]), 2)
        with self.assertRaises(ValueError):
            store.prepare_store(store.IOS)

    def test_wrong_platform(self):
        with self.assertRaisesRegex(ValueError, "Wrong SDK"):
            store.check_app(self.app, "iphonesimulator")

    def test_missing_extension(self):
        (self.app / "PlugIns/IhomyShare.appex").rename(self.app / "other")
        with self.assertRaisesRegex(ValueError, "Wrong embedded"):
            store.check_app(self.app, "iphoneos")

    def test_wrong_channel_or_version(self):
        for version, channel in ((store.VERSION, "personal"), ("old", "ios-store")):
            (self.web / "ios-store.json").write_text(json.dumps({
                "version": version, "channel": channel,
            }), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "Wrong Store assets"):
                store.check_web(self.web)

    def test_reject_remote_startup(self):
        with self.assertRaisesRegex(ValueError, "server override"):
            store.check_config({"appId": store.APP_ID, "webDir": "dist", "server": {"url": "https://example.org"}})

    def test_reject_updater_and_missing_directory_lock(self):
        for binary in (b"IhomyLockedWebView IhomyUpdaterPlugin", b"IhomyLockedWebView IhomyWebLaunch", b"unlocked"):
            (self.app / "App").write_bytes(b"IhomyStorePlugin " + binary)
            with self.assertRaisesRegex(ValueError, "Unexpected updater|directory lock"):
                store.check_app(self.app, "iphoneos")

    def test_reject_update_javascript_and_worker(self):
        for marker in (b"/files/app/web/latest.json", b".github/workflows/ios-ipa.yml", b"IhomyUpdater"):
            (self.web / "assets/extra.js").write_bytes(marker)
            with self.assertRaisesRegex(ValueError, "Updater marker"):
                store.check_web(self.web)
        (self.web / "sw.js").touch()
        with self.assertRaisesRegex(ValueError, "unexpected SW"):
            store.check_web(self.web)


if __name__ == "__main__":
    unittest.main()
