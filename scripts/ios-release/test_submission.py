from io import BytesIO
import json
import struct
import unittest
import zlib

import rehearse
import submission as s
import system_capabilities as capabilities


class SubmissionTest(unittest.TestCase):
    def setUp(self):
        self.data = json.loads(s.check.read(s.HERE / "listing.json"))

    def test_review_paths(self):
        self.assertEqual(s.swift_sources(), [])

    def test_system_boundaries(self):
        facts = capabilities.inventory()
        self.assertFalse(capabilities.issues(facts))
        for key in ("appGroupAllTargets", "videoUsage", "liveActivities", "reminderIntent"):
            self.assertIn(key, capabilities.issues(dict(facts, **{key: False})))
        self.assertIn("reviewDirectSystemReferences",
                      capabilities.issues(dict(facts, reviewDirectSystemReferences=["WidgetCenter."])))

    def test_realtime_isolation(self):
        src = s.check.read(s.check.APP / "Features/Auth/ReviewChat.swift")
        self.assertFalse(s.review_transport_issues(src))
        for forbidden in ("URLSession.shared", "UserDefaults", "AVAudioSession", "queryItems", "AppConfig.apiBaseURL"):
            self.assertIn(forbidden, s.review_transport_issues(src + forbidden))
        self.assertIn("review-ready", s.review_transport_issues(src.replace("review-ready", "other")))

    def test_demo_address_gate(self):
        for value in (None, "https://ihomy.top", "https://review.example.invalid", "http://review.example.org",
                      "https://review.example.org/api", "https://review.example.org@ihomy.top", 42):
            self.assertTrue(s.workspace_issues({"demoOrigin": value}))
        self.assertTrue(s.workspace_issues({"demoOrigin": None, "fallback": "daily"}))
        self.assertEqual(s.workspace_issues({"demoOrigin": "https://review.example.org"}), [])

    def test_listing(self):
        self.assertEqual(s.validate(self.data), [])

    def test_utf8_limits(self):
        for key, limit in s.BYTES.items():
            copy = dict(self.data)
            copy[key] = "家" * (limit // 3 + 1)
            self.assertIn(key, s.validate(copy))

    def test_keyword_separator_and_duplicates(self):
        for words in ("共享相册，共同生活", "共享相册,共享相册", "ihomy", "家庭,日历"):
            self.assertIn("keyword list", s.validate(dict(self.data, keywords=words)))

    def test_char_limits(self):
        for key, limit in s.LIMITS.items():
            self.assertIn(key, s.validate(dict(self.data, **{key: "家" * (limit + 1)})))

    def test_evidence_is_explicit(self):
        flags = dict.fromkeys(s.EVIDENCE, True)
        flags["version"] = "V1.0"
        self.assertFalse(s.pending(flags, "V1.0"))
        self.assertTrue(s.pending(flags, "V1.1"))
        flags["isolatedRouting"] = "yes"
        self.assertEqual(s.pending(flags, "V1.0"), ["isolatedRouting"])

    def test_capture_header(self):
        size = s.SIZES["iphone"]
        def header(color):
            block = b"IHDR" + struct.pack(">IIBBBBB", *size, 8, color, 0, 0, 0)
            return BytesIO(b"\x89PNG\r\n\x1a\n\x00\x00\x00\r" + block + struct.pack(">I", zlib.crc32(block)))
        self.assertTrue(s.png_header(header(2), size))
        self.assertFalse(s.png_header(header(6), size))
        self.assertFalse(s.png_header(header(2), s.SIZES["ipad"]))
        self.assertFalse(s.png_header(BytesIO(b""), size))

    def test_only_synthetic_schema(self):
        sql = rehearse.ddl()
        self.assertEqual(sql.count("CREATE TABLE"), len(rehearse.TABLES) + 1)
        self.assertNotRegex(sql.upper(), r"\b(GRANT|CREATE USER|INSERT INTO|DROP DATABASE)\b")
        self.assertNotIn("#{", rehearse.mapper("members", f=71))
        self.assertNotIn("#{", rehearse.mapper("hiddenSenders", actor=711))
