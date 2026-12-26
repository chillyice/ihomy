"""Web 采集与本机身份校验的无浏览器测试。"""
import unittest

from android_matrix import PAGES, select
from web_matrix import destination, viewport
from matrix_fixture import health_link, instance_origin


class WebMatrixTests(unittest.TestCase):
    def test_only_local_fixture(self):
        def origin(value, email="qa-owner@automation.invalid"):
            return instance_origin({"baseUrl": value, "accounts": [{"email": email, "role": "OWNER"}]})
        expected = "http://127.0.0.1:15173"
        self.assertEqual(expected, origin(expected))
        for value in ("https://ihomy.example", "http://localhost:15173", "http://127.0.0.1:70000",
                      expected + "@example.org", expected + "/", "http://127.0.0.1:80", expected + "/api"):
            with self.assertRaises(ValueError):
                origin(value)
        with self.assertRaises(ValueError):
            origin(expected, "owner@example.invalid")

    def test_resolve_only_non_sensitive_local_sample(self):
        item = {"cards": ["steps_7d"], "includeSensitive": False, "token": "qa_public_sample"}
        self.assertEqual("/health/shared/qa_public_sample", health_link([item]))
        for changes in ({"includeSensitive": True}, {"token": "../../other?q=1"}, {"cards": []}):
            with self.assertRaises(ValueError):
                health_link([{**item, **changes}])

    def test_density_independent_viewport(self):
        self.assertEqual({"width": 393, "height": 851}, viewport("phone"))
        self.assertEqual({"width": 1280, "height": 800}, viewport("tablet"))

    def test_redirects_resolve_without_auth(self):
        self.assertEqual("/login", destination("/privacy"))
        self.assertEqual("/member", destination("/tree"))
        self.assertEqual("/bit-pouch/tools/format", destination("/tools/json"))
        self.assertEqual("/bit-pouch/tools/timestamp", destination("/tools/time"))
        self.assertEqual("/plan", destination("/plan?tab=plan"))
        for path in select(",".join(PAGES)).values():
            end = destination(path)
            self.assertTrue(end.startswith("/") and not end.startswith("//"))
            self.assertEqual(end, destination(end))


if __name__ == "__main__":
    unittest.main()
