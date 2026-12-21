"""Deterministic Home Assistant and OpenAI-compatible responses for ihomy automation."""
import base64
import json
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from threading import Lock
from urllib.parse import urlsplit

lock = Lock()
states = {
    "light.qa_lamp": {"state": "off", "attributes": {"friendly_name": "QA Lamp", "brightness": 128}},
    "sensor.qa_temperature": {"state": "23.5", "attributes": {
        "friendly_name": "QA Thermometer", "device_class": "temperature", "unit_of_measurement": "°C"}}
}
pixel = "iVBORw0KGgoAAAANSUhEUgAAABAAAAAQCAIAAACQkWg2AAAAGklEQVR4nGNgqFiKFdmsi8CKGEY1jGoYvhoAm7EvkFSVpD4AAAAASUVORK5CYII="


def snapshot(entity_id):
    return {"entity_id": entity_id, **states[entity_id], "last_changed": datetime.now(timezone.utc).isoformat()}


class Fixture(BaseHTTPRequestHandler):
    def respond(self, obj, status=200):
        body = json.dumps(obj, ensure_ascii=False).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def authorized(self):
        if self.headers.get("Authorization") == "Bearer fixture-only":
            return True
        self.respond({"error": "fixture token required"}, 401)
        return False

    def do_GET(self):
        path = urlsplit(self.path).path
        if path == "/qa.png":
            body = base64.b64decode(pixel)
            self.send_response(200)
            self.send_header("Content-Type", "image/png")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        if not self.authorized():
            return
        if path == "/api/":
            return self.respond({"message": "API running.", "location_name": "QA Home", "version": "fixture"})
        if path == "/api/states":
            with lock:
                return self.respond([snapshot(entity) for entity in states])
        return self.respond({"error": "unknown fixture path"}, 404)

    def do_POST(self):
        if not self.authorized():
            return
        path = urlsplit(self.path).path
        raw = self.rfile.read(int(self.headers.get("Content-Length", 0)))
        if path == "/v1/audio/transcriptions":
            return self.respond({"text": "QA audio fixture"})
        try:
            body = json.loads(raw)
        except (ValueError, UnicodeError):
            return self.respond({"error": "invalid JSON"}, 400)
        if path.startswith("/api/services/light/"):
            command = path.rsplit("/", 1)[-1]
            entity = body.get("entity_id")
            if entity != "light.qa_lamp" or command not in ("turn_on", "turn_off", "toggle"):
                return self.respond({"error": "unknown entity or service"}, 400)
            with lock:
                state = states[entity]
                on = command == "turn_on" or (command == "toggle" and state["state"] == "off")
                state["state"] = "on" if on else "off"
                if "brightness" in body:
                    state["attributes"]["brightness"] = body["brightness"]
                return self.respond([snapshot(entity)])
        if path == "/v1/chat/completions":
            messages = body.get("messages", [])
            prompt = next((str(m.get("content")) for m in messages if m.get("role") == "system"), "")
            content = "QA chat fixture"
            if "riskLevel" in prompt:
                content = json.dumps({"riskLevel": "LOW", "feasible": True, "summary": "QA fixture",
                                      "breakingChanges": [], "migrationSteps": ["Run QA tests"]})
            elif any(isinstance(m.get("content"), list) for m in messages):
                content = json.dumps({"title": "QA photo", "description": "Automation photo caption"})
            return self.respond({"choices": [{"index": 0, "finish_reason": "stop",
                "message": {"role": "assistant", "content": content}}],
                "usage": {"prompt_tokens": 3, "completion_tokens": 3, "total_tokens": 6}})
        if path == "/v1/images/generations":
            item = {"b64_json": pixel} if body.get("response_format") == "b64_json" else {"url": "http://127.0.0.1:18080/qa.png"}
            return self.respond({"data": [item]})
        return self.respond({"error": "unknown fixture path"}, 404)


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", 8080), Fixture).serve_forever()
