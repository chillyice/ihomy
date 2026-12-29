import json
import plistlib
import tempfile
import unittest
from pathlib import Path
from xml.etree import ElementTree as ET

from prepare_links import IOS, PATHS, ROOT, prepare


class ReleaseInputs(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.out = Path(directory.name) / "candidate"

    def test_bad_inputs(self):
        for args in [(), ("bad",), (None, "AB:"*19+"AB")]:
            with self.assertRaises(ValueError):
                prepare(self.out, *args)
        self.assertFalse(self.out.exists())
        with self.assertRaises(ValueError):
            prepare(ROOT / "candidate", apns=True)

    def test_push_is_independent(self):
        prepare(self.out, apns=True)
        ent = plistlib.loads((self.out / "Ihomy.entitlements").read_bytes())
        self.assertEqual(ent.pop("aps-environment"), "production")
        self.assertEqual(ent, plistlib.loads((IOS / "Ihomy/Resources/Ihomy.entitlements").read_bytes()))
        self.assertFalse((self.out / ".well-known").exists())
        with self.assertRaises(FileExistsError):
            prepare(self.out, apns=True)

    def test_links(self):
        fingerprint = "AB:"*31 + "CD"
        prepare(self.out, "TEST000001", fingerprint)
        web = self.out / ".well-known"
        apple = json.loads((web / "apple-app-site-association").read_bytes())
        detail, = apple["applinks"]["details"]
        self.assertEqual(detail["appIDs"], ["TEST000001.top.ihomy.app"])
        self.assertEqual(detail["components"], [{"/": p} for p in PATHS] + [{"/": "/n/" + "?" * 22}])
        ent = plistlib.loads((self.out / "Ihomy.entitlements").read_bytes())
        self.assertNotIn("aps-environment", ent)
        self.assertEqual(ent["com.apple.developer.nfc.readersession.formats"], ["TAG"])
        self.assertEqual(ent["com.apple.developer.associated-domains"], ["applinks:ihomy.top"])
        target = json.loads((web / "assetlinks.json").read_bytes())[0]["target"]
        self.assertEqual(target["sha256_cert_fingerprints"], [fingerprint])
        data = ET.parse(self.out / "AndroidManifest.xml").findall(".//data")
        self.assertEqual([d.get("{http://schemas.android.com/apk/res/android}path") for d in data], list(PATHS))

    def test_android_direct_intent_readers_check_site(self):
        src = ROOT / "frontend/android-native/app/src/main/java/top/ihomy/app/native"
        auth = (src / "features/auth/AuthScreens.kt").read_text(encoding="utf-8")
        share = (src / "core/PublicShareLinks.kt").read_text(encoding="utf-8")
        self.assertIn("!AppConfig.isSiteUrl(uri.toString())", auth)
        self.assertIn("!AppConfig.isSiteUrl(text)", share)

    def test_clients_agree(self):
        swift = (IOS / "Ihomy/App/IhomyApp.swift").read_text(encoding="utf-8")
        android = (ROOT / "frontend/android-native/app/src/main/java/top/ihomy/app/native/MainActivity.kt").read_text(encoding="utf-8")
        routes = (ROOT / "frontend/src/router/index.js").read_text(encoding="utf-8")
        entries = ", ".join(json.dumps(p) for p in PATHS)
        self.assertIn("[" + entries + "].contains(url.path)", swift)
        self.assertIn('url.absoluteString == "https://ihomy.top" + url.path', swift)
        self.assertIn("!env.session.isReview", swift.split(".onContinueUserActivity(", 1)[1].split("env.handle(", 1)[0])
        self.assertIn("listOf(" + entries + ")", android)
        self.assertIn('raw == "https://ihomy.top$it"', android)
        for path in PATHS:
            self.assertIn("path: '" + path + "'", routes)
