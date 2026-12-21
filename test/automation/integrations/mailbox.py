"""An isolated SMTP inbox and read-only JSON endpoint for delivery assertions (Python 3.11)."""
import asyncore
from collections import deque
from email import policy
from email.parser import BytesParser
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import smtpd
from threading import Lock, Thread
from urllib.parse import parse_qs, urlsplit

messages = deque(maxlen=200)
lock = Lock()


class Inbox(smtpd.SMTPServer):
    def process_message(self, peer, mailfrom, rcpttos, data, **kwargs):
        message = BytesParser(policy=policy.default).parsebytes(data)
        parts = [part for part in message.walk() if part.get_content_type() in ("text/plain", "text/html")]
        entry = {
            "from": mailfrom, "to": rcpttos, "subject": str(message.get("Subject", "")),
            "body": "\n".join(part.get_content() for part in parts)
        }
        with lock:
            messages.appendleft(entry)


class Messages(BaseHTTPRequestHandler):
    def do_GET(self):
        path = urlsplit(self.path)
        if path.path not in ("/", "/messages"):
            return self.send_error(404)
        recipient = parse_qs(path.query).get("to", [None])[0]
        with lock:
            result = [m for m in messages if recipient is None or recipient in m["to"]]
        body = json.dumps(result, ensure_ascii=False).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


if __name__ == "__main__":
    inbox = Inbox(("0.0.0.0", 1025), None, data_size_limit=2 * 1024 * 1024)
    Thread(target=asyncore.loop, daemon=True).start()
    ThreadingHTTPServer(("0.0.0.0", 8025), Messages).serve_forever()
