"""本机索引只包含已登记、未受保护的证据和固定状态码。"""
import json
from pathlib import Path
import tempfile
import unittest

from matrix_report import PAGES, TITLES, cell, comparison_grid, generate


class MatrixReportTests(unittest.TestCase):
    def test_every_registered_entry_has_a_display_title(self):
        names = {name for group in PAGES.values() for name in group}
        self.assertEqual(names, set(TITLES))
        self.assertTrue(all(TITLES[key].strip() != key for key in names))

    def test_protected_skipped_and_undocumented_fields_excluded(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            first = folder / "phone-dawn"
            first.mkdir()
            for page in ("home", "vault"):
                row = {"mode": "phone-dawn", "page": page, "flags": ["overflow", "unlistedmessage"],
                       "route": "never-display-me", "payload": "private-data"}
                (first / (page + ".json")).write_text(json.dumps(row), encoding="utf-8")
                (first / (page + ".png")).touch()
            output = folder / "report.html"
            generate(folder, folder, None, output)
            html = output.read_text(encoding="utf-8")
            self.assertIn("phone-dawn/home.png", html)
            self.assertIn("overflow", html)
            for word in ("vault.png", "never-display-me", "private-data", "unlistedmessage"):
                self.assertNotIn(word, html)
            self.assertIsNone(cell(folder, folder, "phone-dawn", "vault", ios=True))

    def test_apple_vault_accepts_only_the_fixed_marker_and_never_a_screenshot(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            first = folder / "phone-dawn"
            first.mkdir()
            marker = first / "vault.json"
            marker.write_bytes(b'{"protected":true,"checked":true}')
            self.assertEqual(cell(folder, folder, "phone-dawn", "vault", ios=True), {"flags": [], "protected": True})
            (first / "vault.png").touch()
            self.assertIsNone(cell(folder, folder, "phone-dawn", "vault", ios=True))
            (first / "vault.png").unlink()
            marker.write_bytes(b'{"protected":true,"checked":true,"value":"extra"}')
            self.assertIsNone(cell(folder, folder, "phone-dawn", "vault", ios=True))

    def test_desktop_and_mobile_keep_their_own_reference_and_vault_policy(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            for form in ("desktop", "mac", "iphone", "ipad", "phone", "tablet"):
                mode = form + "-dusk"
                first = folder / mode
                first.mkdir()
                for name in ("vault", "home"):
                    data = {"mode": mode, "page": name, "flags": ["missing-viewport"] if form == "ipad" else []}
                    (first / (name + ".json")).write_text(json.dumps(data), encoding="utf-8")
                    (first / (name + ".png")).touch()
            grid = comparison_grid(folder, folder, folder, folder, folder, "home")
            self.assertEqual(len(grid), 6)
            self.assertTrue(all(v is None for v in grid[0]))
            self.assertEqual(grid[1][2]["url"], "iphone-dusk/home.png")
            self.assertEqual(grid[1][3]["url"], "phone-dusk/home.png")
            self.assertEqual(grid[3][2]["flags"], ["missing-viewport"])
            self.assertEqual([x["url"] for x in grid[5]], ["desktop-dusk/home.png", "mac-dusk/home.png"])
            vault = comparison_grid(folder, folder, folder, folder, folder, "vault")
            self.assertTrue(vault[1][-1]["excluded"])
            self.assertNotIn("vault.png", str(vault))

    def test_mismatched_page_cannot_be_presented_as_passing(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            first = folder / "tablet-dusk"
            first.mkdir()
            (first / "book.json").write_text('{"mode":"tablet-dusk","page":"home","flags":[]}', encoding="utf-8")
            with self.assertRaises(ValueError):
                cell(folder, folder, "tablet-dusk", "book")


if __name__ == "__main__":
    unittest.main()
