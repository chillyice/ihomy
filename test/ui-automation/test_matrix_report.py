"""本机索引只包含已登记、未受保护的证据和固定状态码。"""
import json
from pathlib import Path
import tempfile
import unittest

from matrix_report import cell, generate


class MatrixReportTests(unittest.TestCase):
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
