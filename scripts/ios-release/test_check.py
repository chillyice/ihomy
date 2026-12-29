import json
import runpy
import unittest
from unittest.mock import patch

import check

signer = runpy.run_path(str(check.IOS / "verify-distribution.py"))["check_signer"]


class ReleaseTests(unittest.TestCase):
    def setUp(self):
        self.data = json.loads(check.read(check.HERE / "filing.json"))
        self.groups = json.loads(check.read(check.HERE / "scope.json"))

    def test_inventory(self):
        check.identity(self.data)
        check.inventory(self.groups)

    def test_unlisted_web_initializer_requires_review(self):
        read = check.read

        def additional_call(path):
            original = read(path)
            if path.name == "RouteDestination.swift":
                return original + '\nWebModuleView.init(path: extraPath, title: title)'
            return original

        with patch.object(check, "read", additional_call), self.assertRaisesRegex(ValueError, "Web entry points"):
            check.inventory(self.groups)

    def test_missing_route(self):
        self.groups.pop("web")
        with self.assertRaises(ValueError):
            check.inventory(self.groups)

    def test_missing_privacy_reasons(self):
        for target in ("Ihomy", "IhomyShare", "IhomyWidgets"):
            with self.subTest(target=target), self.assertRaises(ValueError):
                check.check_privacy(target, {"NSPrivacyAccessedAPITypes": []})

    def test_duplicate(self):
        self.groups["extra"] = "album"
        with self.assertRaises(ValueError):
            check.inventory(self.groups)

    def test_different_bundle(self):
        with self.assertRaises(ValueError):
            check.identity(dict(self.data, bundle="invalid"))

    def test_filing_fields(self):
        self.assertIn("region", check.pending(dict(self.data, region=None)))
        for patch in [dict(appIcp="鲁ICP备00000000号-1"), dict(backupDays=-1),
                      dict(supportUrl="https://ihomy.top.example.org/support")]:
            with self.subTest(patch=patch), self.assertRaises(ValueError):
                check.pending(dict(self.data, **patch))

    def test_public_fingerprint(self):
        profile = {"DeveloperCertificates": [b"abc"]}
        sha = "A9:99:3E:36:47:06:81:6A:BA:3E:25:71:78:50:C2:6C:9C:D0:D8:9D"
        signer(b"abc", profile, sha)
        for p, value in [(profile, ""), (profile, "0" * 40), ({}, sha)]:
            with self.subTest(value=value), self.assertRaises(ValueError):
                signer(b"abc", p, value)


if __name__ == "__main__":
    unittest.main()
