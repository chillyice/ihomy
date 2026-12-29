"""Only local metadata and synthetic profiles. No IPA, device, CI or developer account needed."""
import datetime
from pathlib import Path
import plistlib
import runpy
import tempfile
import unittest

IOS = Path(__file__).resolve().parents[2] / "frontend/ios-native"
distribution = runpy.run_path(str(IOS / "verify-distribution.py"))
bundles = distribution["embedded_bundles"]
verify = distribution["check_bundle"]
PHONE = "top.ihomy.app"
WATCH = PHONE + ".watchkitapp"
GLANCE = WATCH + ".glance"
GROUP = "group.top.ihomy.app.watch"
KEY = "com.apple.security.application-groups"


def source(name):
    return (IOS / name).read_text(encoding="utf-8-sig")


def plist(name):
    return plistlib.loads((IOS / name).read_bytes())


class WatchDistributionTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.phone = Path(temp.name) / "Ihomy.app"
        self.watch = self.phone / "Watch" / "IhomyWatch.app"
        self.glance = self.watch / "PlugIns" / "Glance.appex"
        self.share = self.phone / "PlugIns" / "Share.appex"
        self.widgets = self.phone / "PlugIns" / "Widgets.appex"
        self.bundle(self.phone, PHONE)
        self.bundle(self.share, PHONE + ".share")
        self.bundle(self.widgets, PHONE + ".widgets")

    def bundle(self, path, identifier):
        path.mkdir(parents=True, exist_ok=True)
        (path / "Info.plist").write_bytes(plistlib.dumps({"CFBundleIdentifier": identifier}))

    def test_phone_and_watch_are_explicit(self):
        self.assertEqual(len(list(bundles(self.phone))), 3)
        with self.assertRaises(ValueError):
            list(bundles(self.phone, True))
        self.bundle(self.watch, WATCH)
        with self.assertRaises(ValueError):
            list(bundles(self.phone, True))
        self.bundle(self.glance, GLANCE)
        self.assertEqual(len(list(bundles(self.phone, True))), 5)
        with self.assertRaises(ValueError):
            list(bundles(self.phone))

    def test_wrong_parent_and_duplicates_fail(self):
        self.bundle(self.watch, WATCH)
        self.bundle(self.glance, PHONE + ".share")
        self.bundle(self.share, GLANCE)
        with self.assertRaises(ValueError):
            list(bundles(self.phone, True))
        self.bundle(self.glance, GLANCE)
        self.bundle(self.share, PHONE + ".widgets")
        with self.assertRaises(ValueError):
            list(bundles(self.phone, True))

    def check(self, identifier, *, profile_group=GROUP, signed_group=GROUP, metadata=None):
        directory = "IhomyWatch" if identifier == WATCH else "IhomyWatchGlance"
        info = plist(directory + "/Info.plist")
        info.update(CFBundleIdentifier=identifier, CFBundleShortVersionString="1.0", CFBundleVersion="7")
        info.update(metadata or {})
        app = {"application-identifier": "TEAM000001." + identifier, "com.apple.developer.team-identifier": "TEAM000001"}
        profile = {"Entitlements": {**app, "beta-reports-active": True, KEY: [profile_group]},
                   "ExpirationDate": datetime.datetime.now(datetime.timezone.utc) + datetime.timedelta(hours=2)}
        verify(info, {**app, KEY: [signed_group]}, profile, "TEAM000001", identifier, "1.0", "7")

    def test_both_watch_targets_have_separate_profiles(self):
        self.assertEqual(plist("WatchShared/Watch.entitlements"), {KEY: [GROUP]})
        for identifier in (WATCH, GLANCE):
            self.check(identifier)
            with self.assertRaises(ValueError):
                self.check(identifier, signed_group="group.top.ihomy.app")
            with self.assertRaises(ValueError):
                self.check(identifier, profile_group="group.top.ihomy.app")
            with self.assertRaises(ValueError):
                self.check(identifier, metadata={"CFBundleVersion": "6"})

    def test_invalid_companion_or_extension_metadata(self):
        for key, value in [("WKCompanionAppBundleIdentifier", "other"), ("WKApplication", False),
                           ("WKRunsIndependentlyOfCompanionApp", True)]:
            with self.assertRaises(ValueError):
                self.check(WATCH, metadata={key: value})
        with self.assertRaises(ValueError):
            self.check(GLANCE, metadata={"NSExtension": {}})

    def test_optional_project_preserves_existing_build(self):
        base, optional = source("project.yml"), source("project-watch.yml")
        self.assertNotIn("IHOMY_WATCH", base)
        self.assertIn("path: project.yml", optional)
        self.assertIn("-DIHOMY_WATCH", optional)
        self.assertIn("target: IhomyWatch\n        embed: true", optional)
        self.assertIn("target: IhomyWatchGlance\n        embed: true", optional)
        for directory, identifier in (("IhomyWatch", WATCH), ("IhomyWatchGlance", GLANCE)):
            self.assertIn("PRODUCT_BUNDLE_IDENTIFIER: " + identifier + "\n", optional)
            info = plist(directory + "/Info.plist")
            self.assertEqual(info["CFBundleShortVersionString"], "$(MARKETING_VERSION)")
            self.assertEqual(info["CFBundleVersion"], "$(CURRENT_PROJECT_VERSION)")
            self.assertFalse(any(key.startswith("IHOMY_") for key in info))
        self.assertEqual(optional.count("WatchShared/PrivacyInfo.xcprivacy"), 2)
        self.assertFalse(plist("WatchShared/PrivacyInfo.xcprivacy")["NSPrivacyTracking"])
        self.assertIn("--spec project-watch.yml", source("generate-project.sh"))
        self.assertIn('bash generate-project.sh "$@"', source("verify.sh"))
        self.assertIn('verify-distribution.py --check-app "$app"', source("verify.sh"))

    def test_watch_has_no_network_or_persistent_command_path(self):
        watch = "\n".join(path.read_text(encoding="utf-8") for directory in
                          ("IhomyWatch", "IhomyWatchGlance", "WatchShared") for path in (IOS / directory).glob("*.swift"))
        wire = source("Ihomy/Core/System/WristExchange.swift")
        phone = source("Ihomy/Core/System/FamilyWatchLink.swift")
        for code in (watch, wire, phone):
            for word in ("URLSession", "transferUserInfo", "transferFile(", "Keychain", "accessToken",
                         "refreshToken", "HealthKit", "http://", "https://", "UserDefaults.standard"):
                self.assertNotIn(word, code)
        self.assertIn("sendMessageData(", watch)
        self.assertIn('updateApplicationContext(["glance": data])', phone)
        self.assertIn("WristGlanceStore.accept", watch)
        self.assertIn("session.isReview", source("Ihomy/Core/System/FamilyActions.swift"))
        self.assertIn("FamilyWatchLink.shared.detach(self)", source("Ihomy/Core/Auth/SessionStore.swift"))
        self.assertNotIn("WristExchange.swift", source("project-watch.yml").split("\n  IhomyWatchGlance:")[1])
        for path in (IOS / "Ihomy/Features/Auth").glob("*Review*.swift"):
            self.assertNotIn("FamilyWatch", path.read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
