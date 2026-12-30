"""Produce a whitelisted read-only replay for WKWebView on the macOS simulator.

Docker only runs on the Linux build host. No account file, DB dump, login response,
cookie or authorization header is transferred to a simulator.
"""
import argparse
import gzip
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import mimetypes
from pathlib import Path
import re
import shutil
from urllib.parse import unquote, urlsplit
from urllib.request import build_opener, ProxyHandler, Request

from android_matrix import select
from matrix_fixture import DEFAULT_INSTANCE, instance_origin, NoRedirect, owner_session
from web_matrix import destination

ADDRESS = ("127.0.0.1", 19492)
ORIGIN = "http://127.0.0.1:19492"
API = (
    "/game", "/game/73001", "/game/73002", "/game/73003", "/game/73004",
    "/game/match/73002", "/game/room/73001", "/game/homestead/state", "/game/homestead/content",
    "/mindmap/list", "/mindmap/73001",
)
MEDIA = ("automation/demo.swf", "games/qa-nes/demo.nes")


def pages():
    selected = select("mindmap-edit,games,bit-pouch-tools-json,bit-pouch-tools-markup,bit-pouch-tools-format,"
                      "bit-pouch-tools-time,embedded,game-pages,players,matches,tools-mindmap,tools-ai-playground,tools-pdf")
    # The /tools/bit-pouch entry itself is a native destination.
    selected.pop("tools-bit-pouch")
    if len(selected) != 61:
        raise ValueError("Check the SwiftUI/WKWebView route split")
    return [{"name": key, "path": path, "finalPath": destination(path)} for key, path in selected.items()]


def capture(target, instance):
    credentials = json.loads((instance / "accounts.json").read_text(encoding="utf-8"))
    base = instance_origin(credentials)
    session = owner_session(base, credentials, {})
    client = build_opener(ProxyHandler({}), NoRedirect())
    samples = {}
    for path in API:
        request = Request(base + "/api" + path, headers={"Authorization": "Bearer " + session["token"]})
        with client.open(request, timeout=40) as response:
            payload = json.load(response)
        if payload["code"] != 0:
            raise ValueError("Missing test fixture " + path)
        samples[path] = payload["data"]
    if {row["id"] for row in samples["/game"]} != {73001, 73002, 73003, 73004}:
        raise ValueError("Expected the four test games only")
    for item in [samples["/game/73004"], *samples["/game"]]:
        if item["id"] == 73004:
            # 同源内嵌页没有宿主的 Bearer 会话。用公开测试工具核对实际加载，避免登录页误通过。
            item["linkUrl"] = ORIGIN + "/bit-pouch/tools/format"
    output = json.dumps(samples, ensure_ascii=False, separators=(",", ":"))
    if any(secret and secret in output for secret in (session["token"], session["refreshToken"], credentials["password"])):
        raise ValueError("Unexpected credential in replay")
    if re.search(r'"(?:password|accessToken|refreshToken|authToken|apiKey)"\s*:', output, re.I):
        raise ValueError("Unexpected credential field in replay")
    target.mkdir(exist_ok=False, parents=True)
    (target / "responses.json").write_text(output, encoding="utf-8")
    for file in MEDIA:
        path = target / "files" / file
        path.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(instance / "uploads" / file, path)
    print("Synthetic API fixtures", len(samples), "WKWebView routes", len(pages()))


def build_server(target, *, mac_desktop=False):
    samples = json.loads((target / "responses.json").read_text("utf-8"))
    if set(samples) != set(API):
        raise ValueError("Unexpected snapshot routes")
    web = (target / "web").resolve(strict=True)
    index = web / "index.html"
    if not index.is_file():
        raise ValueError("Missing production Web bundle")
    manifest = pages()

    # Build each immutable API reply once. The scene catalog is several MiB and the
    # simulator fetches it alongside the JS bundle and the first screen of images.
    def encode(data):
        return json.dumps({"code": 0, "data": data, "message": "ok"},
                          ensure_ascii=False, separators=(",", ":")).encode()

    replies = {path: encode(data) for path, data in samples.items()}
    # 使用与原生布局测试一致的空会话。不会读取对话或连接模型。
    replies["/ai/workspace/threads"] = encode({
        "threads": [], "remaining": 0, "provider": "", "imageRemaining": 0, "imageProvider": "",
    })
    # 独立的 Mac 桌面回放只使用本地虚构身份。保留真实浏览器路由、协议检查和 iframe 恢复。
    if mac_desktop:
        agreement = {"version": "layout", "edition": "test", "sections": {"zh-CN": ["测试"], "en": ["Test"]}}
        replies["/store/agreement"] = encode({"userId": 73001, "accepted": True, "policy": {"agreement": agreement}})
    compressed = {path: gzip.compress(body, compresslevel=5, mtime=0)
                  for path, body in replies.items() if len(body) >= 32768}
    empty = encode([])

    # WKWebView concurrently fetches many modulepreloads. The default socket backlog of five
    # drops connections under load and leaves the first navigation waiting on a missing script.
    class LocalServer(ThreadingHTTPServer):
        request_queue_size = 128

    class Handler(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"

        def setup(self):
            super().setup()
            self.connection.settimeout(45)

        def log_message(self, *args):
            pass  # Never persist query strings, credentials or form contents.

        def reply(self, data, mime, status=200, *, gzipped=False):
            self.send_response(status)
            self.send_header("Content-Type", mime)
            if self.command not in ("GET", "HEAD") or self.headers.get("Transfer-Encoding") or self.headers.get("Content-Length"):
                # Never consume or persist a simulated write. Discard its body with the connection.
                self.send_header("Connection", "close")
                self.close_connection = True
            if gzipped:
                self.send_header("Content-Encoding", "gzip")
                self.send_header("Vary", "Accept-Encoding")
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Cache-Control", "no-store")
            self.send_header("X-Content-Type-Options", "nosniff")
            self.send_header("Content-Security-Policy",
                             "default-src 'self' data: blob:; script-src 'self' blob: 'unsafe-inline' 'unsafe-eval'; "
                             "style-src 'self' 'unsafe-inline'; connect-src 'self' blob: data:; frame-src 'self' blob:")
            self.end_headers()
            if self.command != "HEAD":
                self.wfile.write(data)

        def json_body(self, obj):
            self.reply(json.dumps(obj, ensure_ascii=False).encode(), "application/json; charset=utf-8")

        def do_GET(self):
            if self.headers.get("Host") != ORIGIN[7:]:
                return self.reply(b"", "text/plain", 403)
            route = unquote(urlsplit(self.path).path)
            if route == "/_layout/pages":
                return self.json_body(manifest)
            if self.command not in ("GET", "HEAD"):
                if not route.startswith("/api/"):
                    return self.reply(b"", "text/plain", 405)
                return self.json_body({"code": 0, "data": None, "message": "ok"})
            if route.startswith("/api/ws/"):
                return self.reply(b"", "text/plain", 404)
            if route.startswith("/api/"):
                # The native account handshake is separate. Background writes stay in this disposable process.
                key = route[4:]
                accepted = {entry.strip().lower() for entry in self.headers.get("Accept-Encoding", "").split(",")}
                if key in compressed and "gzip" in accepted:
                    return self.reply(compressed[key], "application/json; charset=utf-8", gzipped=True)
                return self.reply(replies.get(key, empty), "application/json; charset=utf-8")
            if route.startswith("/files/"):
                if route[7:] not in MEDIA:
                    return self.reply(b"", "text/plain", 404)
                resource = target / route[1:]
            else:
                resource = (web / route.lstrip("/")).resolve()
                if not resource.is_relative_to(web):
                    return self.reply(b"", "text/plain", 403)
                if not resource.is_file():
                    if resource.suffix:
                        return self.reply(b"", "text/plain", 404)
                    resource = index
            mime = {".wasm": "application/wasm", ".js": "text/javascript", ".mjs": "text/javascript",
                    ".css": "text/css"}.get(resource.suffix, mimetypes.guess_type(resource.name)[0])
            self.reply(resource.read_bytes(), mime or "application/octet-stream")

        do_HEAD = do_POST = do_PUT = do_PATCH = do_DELETE = do_GET

    return LocalServer(ADDRESS, Handler)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("command", choices=["capture", "serve"])
    parser.add_argument("target", type=Path)
    parser.add_argument("--instance", type=Path, default=DEFAULT_INSTANCE)
    parser.add_argument("--mac-desktop", action="store_true")
    args = parser.parse_args()
    if args.command == "capture":
        capture(args.target, args.instance)
    else:
        with build_server(args.target, mac_desktop=args.mac_desktop) as server:
            server.serve_forever()
