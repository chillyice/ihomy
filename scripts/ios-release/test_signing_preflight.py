"""Synthetic Apple metadata only. The Windows preflight never opens a signed export or an account."""
import copy
import datetime
from pathlib import Path
import plistlib
import runpy
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
IOS = ROOT / "frontend/ios-native"
VERIFY = runpy.run_path(str(IOS / "verify-distribution.py"))
PHONE = VERIFY["PHONE"]
TEAM = "TEAM000001"
PREFIX = "APPS000001"
DOMAINS = "com.apple.developer.associated-domains"
HEALTH = "com.apple.developer.healthkit"
VERSION = (ROOT / "VERSION").read_text(encoding="utf-8-sig").strip().removeprefix("V")


def metadata(path, identifier, executable):
    info = plistlib.loads((IOS / path / "Info.plist").read_bytes())
    for key, value in (("CFBundleIdentifier", "$(PRODUCT_BUNDLE_IDENTIFIER)"),
                       ("CFBundleVersion", "$(CURRENT_PROJECT_VERSION)"),
                       ("CFBundleShortVersionString", "$(MARKETING_VERSION)")):
        if info[key] != value:
            raise ValueError(f"{path} does not inherit {key}")
    info.update(CFBundleIdentifier=identifier, CFBundleExecutable=executable,
                CFBundleVersion="31", CFBundleShortVersionString=VERSION)
    return info


class SignatureInputs(unittest.TestCase):
    def setUp(self):
        self.info = metadata("Ihomy/Resources", PHONE, "Ihomy")
        self.signed = plistlib.loads((IOS / "Ihomy/Resources/Ihomy.entitlements").read_bytes())
        self.signed["application-identifier"] = PREFIX + "." + PHONE
        self.signed["com.apple.developer.team-identifier"] = TEAM
        self.allowed = {**copy.deepcopy(self.signed), "beta-reports-active": True}
        self.profile = {"ApplicationIdentifierPrefix": [PREFIX], "Entitlements": self.allowed,
                        "ExpirationDate": datetime.datetime.now(datetime.timezone.utc) + datetime.timedelta(hours=1)}

    def validate(self, **kwargs):
        VERIFY["check_bundle"](self.info, self.signed, self.profile, TEAM, PHONE, VERSION, "31", **kwargs)

    def test_explicit_different_app_id_prefix_is_valid(self):
        self.validate()
        for bad in ([TEAM], [], [PREFIX, TEAM], PREFIX, ["*"], [""]):
            self.profile["ApplicationIdentifierPrefix"] = bad
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                self.validate()
        self.profile.pop("ApplicationIdentifierPrefix")
        with self.assertRaises(ValueError):
            self.validate()

    def test_team_and_both_identifiers_remain_mandatory(self):
        for ent in (self.allowed, self.signed):
            for key, other in [("com.apple.developer.team-identifier", "OTHER00001"),
                               ("application-identifier", TEAM + "." + PHONE),
                               ("application-identifier", PREFIX + ".*"),
                               ("application-identifier", PREFIX + "." + PHONE + ".share")]:
                original = ent[key]
                ent[key] = other
                with self.subTest(key=key), self.assertRaises(ValueError):
                    self.validate()
                ent[key] = original

    def test_missing_health_entitlement_or_read_usage(self):
        for ent in (self.allowed, self.signed):
            ent[HEALTH] = False
            with self.assertRaisesRegex(ValueError, "HealthKit"):
                self.validate()
            ent[HEALTH] = True
        for key in ("NSHealthShareUsageDescription", "NSHealthUpdateUsageDescription"):
            original = self.info[key]
            self.info[key] = " "
            with self.subTest(key=key), self.assertRaisesRegex(ValueError, "HealthKit"):
                self.validate()
            self.info[key] = original

    def test_push_is_opt_in_and_requires_production(self):
        self.validate()
        for signed, allowed in [(None, None), ("production", "development"), ("development", "production")]:
            self.signed["aps-environment"] = signed
            self.allowed["aps-environment"] = allowed
            with self.assertRaisesRegex(ValueError, "APNs"):
                self.validate(apns=True)
        self.signed["aps-environment"] = self.allowed["aps-environment"] = "production"
        self.validate(apns=True)

    def test_associated_domains_need_actual_site_and_prefix(self):
        with self.assertRaisesRegex(ValueError, "Associated Domains"):
            self.validate(app_prefix=PREFIX)
        self.allowed[DOMAINS] = ["*"]
        self.signed[DOMAINS] = ["applinks:ihomy.top"]
        self.validate(app_prefix=PREFIX)
        with self.assertRaisesRegex(ValueError, "AASA"):
            self.validate(app_prefix=TEAM)
        for value in (["*"], ["applinks:ihomy.top.example.org"], "applinks:ihomy.top", []):
            self.signed[DOMAINS] = value
            with self.subTest(value=value), self.assertRaisesRegex(ValueError, "Associated Domains"):
                self.validate(app_prefix=PREFIX)
        self.signed[DOMAINS] = ["applinks:ihomy.top"]
        self.allowed[DOMAINS] = []
        with self.assertRaisesRegex(ValueError, "Associated Domains"):
            self.validate(app_prefix=PREFIX)


class AssembledApp(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.app = Path(temp.name) / "Ihomy.app"
        self.watch = self.app / "Watch/IhomyWatch.app"
        self.clock = self.watch / "PlugIns/IhomyWatchGlance.appex"
        self.add(self.app, "Ihomy/Resources", PHONE)
        self.add(self.app / "PlugIns/IhomyWidgets.appex", "IhomyWidgets", PHONE + ".widgets")
        self.add(self.app / "PlugIns/IhomyShare.appex", "IhomyShare", PHONE + ".share")

    def add(self, path, source, identifier):
        path.mkdir(parents=True, exist_ok=True)
        (path / "Info.plist").write_bytes(plistlib.dumps(metadata(source, identifier, path.stem)))
        manifest = "WatchShared" if source.startswith("IhomyWatch") else source.removesuffix("/Resources") + "/Resources"
        (path / "PrivacyInfo.xcprivacy").write_bytes((IOS / manifest / "PrivacyInfo.xcprivacy").read_bytes())
        (path / path.stem).write_bytes(b"synthetic executable")

    def pair(self):
        self.add(self.watch, "IhomyWatch", VERIFY["WATCH"])
        self.add(self.clock, "IhomyWatchGlance", VERIFY["GLANCE"])

    def validate(self, watch=True, build=None):
        VERIFY["check_app"](self.app, VERSION, build, with_watch=watch)

    def test_default_and_paired_layouts_cannot_substitute(self):
        self.validate(False)
        with self.assertRaises(ValueError):
            self.validate()
        self.pair()
        self.validate(build="31")
        with self.assertRaises(ValueError):
            self.validate(False)
        with self.assertRaises(ValueError):
            self.validate(build="32")

    def test_wrong_version_extension_or_skipped_resource(self):
        self.pair()
        original = (self.clock / "Info.plist").read_bytes()
        for key, value in (("CFBundleVersion", "30"), ("CFBundleShortVersionString", "0.1"),
                           ("NSExtension", {"NSExtensionPointIdentifier": "com.apple.share-services"}),
                           ("CFBundleExecutable", "../IhomyWatch")):
            (self.clock / "Info.plist").write_bytes(plistlib.dumps({**plistlib.loads(original), key: value}))
            with self.subTest(key=key), self.assertRaises(ValueError):
                self.validate()
        (self.clock / "Info.plist").write_bytes(original)
        (self.clock / "PrivacyInfo.xcprivacy").unlink()
        with self.assertRaisesRegex(ValueError, "privacy"):
            self.validate()

    def test_manual_workflows_select_the_same_project_and_check_before_export(self):
        for workflow in ("ios-native-check.yml", "ios-native-testflight.yml"):
            source = (ROOT / ".github/workflows" / workflow).read_text(encoding="utf-8-sig")
            self.assertRegex(source, r"(?m)^on:\n  workflow_dispatch:\n    inputs:\n")
            self.assertRegex(source, r"(?m)^      with_watch:\n(?:        .+\n)*?        default: false$")
            self.assertIn("inputs.with_watch && '--with-watch' || ''", source)
            self.assertIn("bash generate-project.sh ", source)
            self.assertIn("verify-distribution.py --check-app ", source)
            if workflow == "ios-native-testflight.yml":
                self.assertLess(source.index("verify-distribution.py --check-app"), source.index("-exportArchive"))
                self.assertRegex(source, r"(?m)^      upload:\n(?:        .+\n)*?        default: false$")
                self.assertIn("WATCH_OPTION", source.split('verify-distribution.py "$RUNNER_TEMP/export"', 1)[1])


if __name__ == "__main__":
    unittest.main()
