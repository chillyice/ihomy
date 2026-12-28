import io
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path
from unittest.mock import patch

import review


class ReviewTests(unittest.TestCase):
    def test_inventory(self):
        with redirect_stdout(io.StringIO()):
            self.assertEqual(review.main(), 0)

    def test_web_paths(self):
        routes = """{path: '/games/room/:id'}, { path : "/games/new" },
          { path: '/gameshow' }, { path: '/tools/ai-new' }"""
        self.assertEqual(review.paths(routes), {"/games/room/:id", "/games/new", "/tools/ai-new"})

    def test_detect_new_caller_not_just_new_endpoint(self):
        with tempfile.TemporaryDirectory() as directory:
            app = Path(directory)
            for name in ("One.swift", "Two.swift"):
                (app / name).write_bytes(b'api.get("/ai/status")')
            added, removed = review.compare(review.ai_routes(app), {("One.swift", "/ai/status")})
            self.assertEqual(added, [("Two.swift", "/ai/status")])
            self.assertEqual(removed, [])

    def test_removed_evidence_fails(self):
        with patch.object(review, "EVIDENCE", {"CHAT": [(review.DEST, "missing-anchor")]}):
            with redirect_stdout(io.StringIO()):
                self.assertEqual(review.main(), 1)

    def test_removed_web_route_fails(self):
        with patch.object(review, "EXPECTED", review.EXPECTED | {"/games/retired"}):
            with redirect_stdout(io.StringIO()):
                self.assertEqual(review.main(), 1)


if __name__ == "__main__":
    unittest.main()
