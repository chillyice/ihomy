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

    def test_workspace_methods_and_dynamic_paths(self):
        source = r'let response = try await env.api.get("/ai/workspace/threads/\(thread)/pictures/\(picture)",'
        source += '\n' + r'let result = try await env.api.post(base + "/runs/\(last.id)/stop", body: [])'
        calls = review.workspace_calls(source)
        self.assertEqual(calls, ["get /ai/workspace/threads/{}/pictures/{}", "post /ai/workspace/runs/{}/stop"])
        self.assertNotEqual(calls, review.workspace_calls(source.replace(".get(", ".delete(")))
        self.assertNotEqual(calls, review.workspace_calls(source + "\n" + source))
        self.assertEqual(review.workspace_calls("env.api.get(dynamicPath)"), ["get <unresolved>"])

    def test_workspace_multiline_caller_is_not_ignored(self):
        source = 'try await env.api\n    .get(base + "/threads", query: [])'
        self.assertEqual(review.workspace_calls(source), ["get /ai/workspace/threads"])
        self.assertEqual(review.workspace_calls("env\n  .api\n  .upload(dynamic, files: [])"),
                         ["upload <unresolved>"])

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
