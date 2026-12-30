"""Loopback-only checks for the WKWebView replay, using no real account or database."""
import gzip
import http.client
import json
from pathlib import Path
import tempfile
import threading
import unittest
from unittest.mock import patch

import ci_web_snapshot as replay


class ReplayTests(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        root = Path(directory.name)
        (root / "web").mkdir()
        (root / "web" / "index.html").write_bytes(b"fixture")
        samples = {key: [73] for key in replay.API}
        samples["/game/homestead/content"] = ["场景" * 8000]
        (root / "responses.json").write_text(json.dumps(samples), encoding="utf-8")
        with patch.object(replay, "ADDRESS", ("127.0.0.1", 0)):
            server = replay.build_server(root)
        self.port = server.server_port
        worker = threading.Thread(target=server.serve_forever, kwargs={"poll_interval": 0.02}, daemon=True)
        worker.start()
        self.addCleanup(server.server_close)
        self.addCleanup(worker.join, 2)
        self.addCleanup(server.shutdown)

    def request(self, method, path, host="127.0.0.1:19492"):
        client = http.client.HTTPConnection("127.0.0.1", self.port, timeout=5)
        try:
            client.request(method, path, None if method == "GET" else b'{"value":1}', {"Host": host})
            response = client.getresponse()
            return response.status, response.read()
        finally:
            client.close()

    def test_reads_and_writes_stay_in_replay(self):
        for method in ("POST", "PUT", "DELETE", "PATCH"):
            status, body = self.request(method, "/api/game")
            self.assertEqual((200, 0, None), (status, json.loads(body)["code"], json.loads(body)["data"]))
        self.assertEqual(json.loads(self.request("GET", "/api/game")[1])["data"], [73])
        self.assertEqual(self.request("GET", "/games/homestead"), (200, b"fixture"))
        self.assertEqual(self.request("POST", "/games/homestead")[0], 405)

    def test_desktop_agreement_is_limited_to_explicit_mock_mode(self):
        path = "/api/store/agreement"
        self.assertEqual(json.loads(self.request("GET", path)[1])["data"], [])
        with tempfile.TemporaryDirectory() as folder, patch.object(replay, "ADDRESS", ("127.0.0.1", 0)):
            root = Path(folder)
            (root / "web").mkdir()
            (root / "web" / "index.html").write_bytes(b"fixture")
            (root / "responses.json").write_text(json.dumps({key: [] for key in replay.API}), encoding="utf-8")
            with replay.build_server(root, mac_desktop=True) as server:
                worker = threading.Thread(target=server.handle_request, daemon=True)
                worker.start()
                client = http.client.HTTPConnection("127.0.0.1", server.server_port, timeout=5)
                try:
                    client.request("GET", path, headers={"Host": "127.0.0.1:19492", "Connection": "close"})
                    data = json.loads(client.getresponse().read())["data"]
                    self.assertEqual(data["userId"], 73001)
                    self.assertIs(data["accepted"], True)
                    self.assertEqual(set(data["policy"]["agreement"]["sections"]), {"zh-CN", "en"})
                finally:
                    client.close()
                    worker.join(2)
        self.assertEqual(json.loads(self.request("GET", path)[1])["data"], [])

    def test_large_scene_encoding_is_negotiated(self):
        path = "/api/game/homestead/content"
        status, original = self.request("GET", path)
        self.assertEqual(status, 200)
        self.assertEqual(json.loads(original)["data"], ["场景" * 8000])
        client = http.client.HTTPConnection("127.0.0.1", self.port, timeout=5)
        self.addCleanup(client.close)
        for codecs, encoding in (("br, gzip, deflate", "gzip"), ("gzip;q=0", None)):
            client.request("GET", path, headers={"Host": "127.0.0.1:19492", "Accept-Encoding": codecs})
            response = client.getresponse()
            self.assertEqual(response.getheader("Content-Encoding"), encoding)
            data = response.read()
            self.assertEqual(gzip.decompress(data) if encoding else data, original)

    def test_workspace_replay_has_a_typed_empty_inbox_without_real_conversations(self):
        self.assertNotIn("/ai/workspace/threads", replay.API)
        status, body = self.request("GET", "/api/ai/workspace/threads")
        self.assertEqual(status, 200)
        self.assertEqual(json.loads(body)["data"], {
            "threads": [], "remaining": 0, "provider": "", "imageRemaining": 0, "imageProvider": "",
        })

    def test_scope_and_redirect_targets(self):
        self.assertEqual(self.request("GET", "/", host="test.invalid")[0], 403)
        self.assertEqual(self.request("GET", "/%2e%2e/responses.json")[0], 403)
        routes = json.loads(self.request("GET", "/_layout/pages")[1])
        self.assertEqual(len(routes), 61)
        origins = {page["name"]: page["path"] for page in routes}
        self.assertEqual(origins["games"], "/games")
        self.assertEqual(origins["tools-ai-playground"], "/tools/ai-playground")
        self.assertEqual(next(r["finalPath"] for r in routes if r["name"] == "tools-json"), "/bit-pouch/tools/format")


if __name__ == "__main__":
    unittest.main()
