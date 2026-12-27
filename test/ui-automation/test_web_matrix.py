"""Web 采集与本机身份校验的无浏览器测试。"""
import unittest

from android_matrix import PAGES, select
from board_pixels import bubble_screenshot_ok
from web_matrix import capture_bubble_menu, destination, error_group, viewport, open_browser_context, response_kind
from matrix_fixture import health_link, instance_origin


class WebMatrixTests(unittest.TestCase):
    @staticmethod
    def bubble_frame(sea=True, button=True):
        from io import BytesIO
        from PIL import Image
        image = Image.new("RGB", (240, 150), (17, 136, 166) if sea else (243, 230, 215))
        if button:
            image.paste((243, 181, 27), (125, 68, 170, 82))
        output = BytesIO()
        image.save(output, "PNG")
        return output.getvalue()

    def test_bubble_frame_requires_both_stage_and_menu(self):
        for sea in (True, False):
            for button in (True, False):
                with self.subTest(sea=sea, button=button):
                    self.assertEqual(bubble_screenshot_ok(self.bubble_frame(sea, button)), sea and button)

    def test_bubble_menu_stops_at_first_painted_frame(self):
        from unittest.mock import Mock
        ready = self.bubble_frame()
        for blanks in range(3):
            with self.subTest(blanks=blanks):
                page = Mock()
                page.screenshot.side_effect = [self.bubble_frame(False, False)] * blanks + [ready]
                self.assertEqual(capture_bubble_menu(page), (ready, True))
                self.assertEqual(page.screenshot.call_count, blanks + 1)
                self.assertEqual(page.wait_for_timeout.call_count, blanks)
                page.reload.assert_not_called()

    def test_bubble_persistent_blank_is_reported_with_its_last_frame(self):
        from unittest.mock import Mock
        page = Mock()
        paper, backdrop = self.bubble_frame(False, False), self.bubble_frame(button=False)
        page.screenshot.side_effect = [paper, paper, backdrop]
        self.assertEqual(capture_bubble_menu(page), (backdrop, False))
        self.assertEqual(page.screenshot.call_count, 3)
        self.assertEqual(page.wait_for_timeout.call_count, 2)
        page.reload.assert_not_called()

    def test_login_restores_local_file_cookie_only_for_authenticated_sessions(self):
        from unittest.mock import Mock
        browser = Mock()
        origin = "http://127.0.0.1:19482"
        ctx = open_browser_context(browser, origin, "ipad-dawn", "warm", {})
        ctx.add_cookies.assert_not_called()
        open_browser_context(browser, origin, "ipad-dawn", "warm", {"token": "test", "refreshToken": "other"})
        ctx.add_cookies.assert_called_once_with([{"name": "ihomy_at", "url": origin + "/", "value": "test",
                                                   "httpOnly": True, "secure": False, "sameSite": "Lax"}])
        with self.assertRaises(ValueError):
            open_browser_context(browser, "https://example.invalid", "mac-dawn", "warm", {"token": "test"})

    def test_http_diagnostics_do_not_collect_names_or_secrets(self):
        from types import SimpleNamespace
        for path, group in [("/api/photo/42?sig=example", "api/photo"), ("/files/private/a.jpg", "files"),
                            ("/api/example/secret", "api/other"), ("/private", "page")]:
            self.assertEqual(group, response_kind(SimpleNamespace(url="http://127.0.0.1:19482" + path)))

    def test_error_groups_use_only_fixed_labels(self):
        from types import SimpleNamespace
        script = SimpleNamespace(name="ReferenceError", message="MediaRecorder missing at /url?q=sample")
        self.assertEqual(error_group(script), "ReferenceError/MediaRecorder")
        script.name, script.message = "Private error label", "custom data"
        self.assertEqual(error_group(script), "Error")
        self.assertEqual(error_group(Exception("custom error")), "Error")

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

    def test_ipad_and_mac_use_same_desktop_agent_but_different_touch(self):
        from unittest.mock import Mock
        browser = Mock()
        options = {}
        for profile in ("iphone", "ipad", "mac", "desktop"):
            open_browser_context(browser, "http://127.0.0.1:19482", profile + "-dusk", "warm", {})
            options[profile] = browser.new_context.call_args.kwargs
        self.assertEqual(options["iphone"]["viewport"], {"width": 402, "height": 874})
        self.assertEqual(options["ipad"]["viewport"], {"width": 1032, "height": 1376})
        self.assertEqual(options["mac"]["viewport"], {"width": 1440, "height": 900})
        self.assertEqual(options["mac"]["user_agent"], options["ipad"]["user_agent"])
        self.assertTrue(options["ipad"]["has_touch"] and options["iphone"]["is_mobile"])
        self.assertFalse(options["mac"]["has_touch"] or options["mac"]["is_mobile"])
        self.assertEqual(options["mac"]["color_scheme"], "dark")
        self.assertEqual(options["desktop"]["viewport"], options["mac"]["viewport"])
        self.assertNotEqual(options["desktop"]["user_agent"], options["mac"]["user_agent"])
        self.assertFalse(options["desktop"]["has_touch"] or options["desktop"]["is_mobile"])

    def test_lighting_matches_device_profile_even_for_web_test_builds(self):
        import json
        from unittest.mock import Mock
        browser = Mock()
        for profile in ("phone", "iphone", "tablet", "ipad", "desktop", "mac"):
            open_browser_context(browser, "http://127.0.0.1:19482", profile + "-dusk", "warm", {})
            origin = browser.new_context.call_args.kwargs["storage_state"]["origins"][0]
            settings = {row["name"]: row["value"] for row in origin["localStorage"]}
            self.assertEqual(profile not in ("phone", "iphone"), json.loads(settings["ihomy:effects"])["effectsEnabled"])

    def test_appearance_screens_do_not_issue_wallpaper_tokens(self):
        from unittest.mock import Mock
        browser, request = Mock(), Mock()
        context = open_browser_context(browser, "http://127.0.0.1:19482", "phone-dusk", "warm", {})
        endpoint, handler = context.route.call_args.args
        self.assertEqual(endpoint, "http://127.0.0.1:19482/api/auth/wallpaper-token")
        handler(request)
        request.continue_.assert_not_called()
        self.assertEqual(request.fulfill.call_args.kwargs["json"]["data"], {"refreshToken": "layout-example"})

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
