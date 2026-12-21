"""Initialize only the dedicated local Jellyfin instance, then bind QA's household integrations."""
import argparse
import base64
import io
import wave
import json
from pathlib import Path
import secrets
import sys
import time
from urllib import error, parse, request

FIXTURE_DIR = Path(__file__).resolve().parents[3] / "data" / "automation"
MEDIA = "http://127.0.0.1:18096"
WEB = "http://127.0.0.1:15173/api"
OWNER = "qa-owner@automation.invalid"
PLAYER = "ihomy-fixture"


def http(method, url, data=None, headers=None):
    raw = json.dumps(data).encode() if data is not None else None
    h = {"Accept": "application/json", **(headers or {})}
    if raw is not None:
        h["Content-Type"] = "application/json"
    req = request.Request(url, raw, h, method=method)
    try:
        with request.urlopen(req, timeout=20) as res:
            content = res.read()
            return json.loads(content) if content else None
    except error.HTTPError as ex:
        # A media URL can contain a signed query. Report only the path and status.
        raise RuntimeError(f"{method} {parse.urlsplit(url).path}: HTTP {ex.code}") from ex


def probe(fn, description, seconds=100):
    deadline = time.monotonic() + seconds
    while True:
        try:
            result = fn()
            if result:
                return result
        except (error.URLError, RuntimeError, ConnectionError, TimeoutError):
            if time.monotonic() >= deadline:
                raise
        if time.monotonic() >= deadline:
            raise RuntimeError(f"Timed out waiting for {description}")
        time.sleep(2)


def jellyfin():
    info = probe(lambda: http("GET", MEDIA + "/System/Info/Public"), "Jellyfin", 300)
    path = FIXTURE_DIR / "media-account.json"
    if not path.exists():
        if info.get("StartupWizardCompleted"):
            raise RuntimeError("Jellyfin is initialized but data/automation/media-account.json is missing")
        path.parent.mkdir(parents=True, exist_ok=True)
        with path.open("x", encoding="utf-8") as file:
            json.dump({"username": PLAYER, "password": secrets.token_urlsafe(24)}, file)
    account = json.loads(path.read_text(encoding="utf-8"))
    if not info.get("StartupWizardCompleted"):
        http("POST", MEDIA + "/Startup/Configuration",
             {"UICulture": "en-US", "MetadataCountryCode": "US", "PreferredMetadataLanguage": "en"})
        http("GET", MEDIA + "/Startup/User")
        http("POST", MEDIA + "/Startup/User", {"Name": PLAYER, "Password": account["password"]})
        http("POST", MEDIA + "/Startup/RemoteAccess", {"EnableRemoteAccess": True, "EnableAutomaticPortMapping": False})
        http("POST", MEDIA + "/Startup/Complete")
    headers = {"Authorization": 'MediaBrowser Client="ihomy-qa", Device="fixture", DeviceId="qa-config", Version="1"'}
    session = http("POST", MEDIA + "/Users/AuthenticateByName", {"Username": PLAYER, "Pw": account["password"]}, headers)
    headers["X-Emby-Token"] = session["AccessToken"]
    folders = {f["Name"] for f in http("GET", MEDIA + "/Library/VirtualFolders", headers=headers)}
    for directory, kind in [("movies", "movies"), ("shows", "tvshows")]:
        name = "QA " + directory
        if name in folders:
            continue
        options = {
            "PathInfos": [{"Path": "/fixture/" + directory}], "EnableRealtimeMonitor": False,
            "EnableInternetProviders": False, "EnableAutomaticSeriesGrouping": False,
            "MetadataSavers": [], "DisabledSubtitleFetchers": ["Open Subtitles"],
            "TypeOptions": [{"Type": t, "MetadataFetchers": [], "ImageFetchers": []}
                            for t in ["Movie", "Series", "Season", "Episode"]]
        }
        query = parse.urlencode({"name": name, "collectionType": kind, "refreshLibrary": "false"})
        http("POST", MEDIA + "/Library/VirtualFolders?" + query, {"LibraryOptions": options}, headers)
    http("POST", MEDIA + "/Library/Refresh", headers=headers)

    def works_ready():
        query = "/Items?recursive=true&includeItemTypes=Movie,Series,Episode"
        items = http("GET", MEDIA + query, headers=headers)["Items"]
        return ({'Movie', 'Series', 'Episode'}.issubset({i['Type'] for i in items})
                and sum(i['Type'] == 'Movie' for i in items) >= 2)

    probe(works_ready, "movie, series and episode")
    print("Jellyfin library ready: movie, series, episode")
    return account


def check_audio(api):
    buffer = io.BytesIO()
    with wave.open(buffer, "wb") as wav:
        wav.setparams((1, 2, 16000, 0, "NONE", "not compressed"))
        wav.writeframes(bytes(3200))
    boundary = "qa-fixture-audio"
    head = (f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="qa.wav"\r\n'
            'Content-Type: audio/wav\r\n\r\n').encode()
    body = head + buffer.getvalue() + f"\r\n--{boundary}--\r\n".encode()
    req = request.Request(WEB + "/ai/transcribe", body, {"Authorization": "Bearer " + api.token,
                          "Content-Type": "multipart/form-data; boundary=" + boundary})
    with request.urlopen(req, timeout=30) as res:
        result = json.load(res)
    assert result.get("code") == 0 and result["data"]["text"] == "QA audio fixture"


def check_mail(api, captcha_code):
    inbox = "http://127.0.0.1:18025/messages?" + parse.urlencode({"to": OWNER})
    before = {m["body"] for m in http("GET", inbox)}
    captcha = api.data("/auth/captcha")
    api.post("/auth/forgot-password", {"email": OWNER, "captchaId": captcha["captchaId"], "captchaCode": captcha_code})

    def delivered():
        return any(m["body"] not in before and "reset-password" in m["body"] and "token=" in m["body"]
                   for m in http("GET", inbox))

    probe(delivered, "new reset email in local SMTP inbox", 30)
    print("ihomy mail: new password-reset email captured, account password retained")


def setup_app(account, verify_mail):
    sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
    from media_engine_check import Api
    owner = json.loads((FIXTURE_DIR / "accounts.json").read_text(encoding="utf-8-sig"))
    api = Api(WEB)
    api.login(OWNER, owner["password"], owner["captcha"])
    families = api.data("/auth/families")
    if not any(int(f["familyId"]) == 73001 and f["isCurrent"] and f["role"] == "OWNER" for f in families):
        raise RuntimeError("Expected QA household owner")
    api.put("/media/config", {"serverType": "JELLYFIN", "serverUrl": "http://media:8096", "publicUrl": MEDIA,
                               "username": PLAYER, "password": account["password"], "enabled": True})
    def playable(title, mode, marker):
        works = api.data('/media/works')
        movie = next((w for w in works if w['type'].lower() == 'movie' and title in w['name']), None)
        if not movie:
            return False
        play = api.data('/media/works/' + movie['id'] + '/play')
        with request.urlopen(play['url'], timeout=45) as stream:
            return play['mode'] == mode and marker in stream.read(32)

    probe(lambda: playable('Signal', 'direct', b'ftyp'), 'direct MP4', 180)
    probe(lambda: playable('Relay', 'hls', b'#EXTM3U'), 'HLS playlist', 180)
    print("ihomy media: works, direct MP4 and HLS playlist verified")
    api.put("/iot/config", {"baseUrl": "http://integrations:8080", "token": "fixture-only", "enabled": True})
    assert api.post("/iot/test", {})["ok"], "HA test connection failed"
    lamp = "light.qa_lamp"
    probe(lambda: any(d["entityId"] == lamp for d in api.data("/iot/devices")), "synchronized QA lamp", 160)
    for service, expected in [("turn_on", "on"), ("turn_off", "off")]:
        assert api.post("/iot/control", {"entityId": lamp, "service": service})["state"] == expected
    print("ihomy IoT: test connection, state synchronization, lamp on/off verified")
    models = api.data("/ai/models")
    existing = {m["name"]: m["id"] for m in models}
    local_id = next(m["id"] for m in models if m["builtin"])
    for feature in ["ITEM_FIND", "ITEM_PUT"]:
        api.put("/ai/features/" + feature, {"modelId": local_id})
    for kind, features in [("LLM", ["CHAT", "ASSISTANT", "PHOTO_CAPTION", "OSS_UPGRADE_EVAL"]), ("IMAGE", ["IMAGE", "WEATHER_IMAGE"]), ("ASR", ["ASR"])]:
        name = "QA " + kind
        data = {"name": name, "type": kind, "provider": "OPENAI", "model": "qa-" + kind.lower(),
                "baseUrl": "http://integrations:8080/v1", "apiKey": "fixture-only"}
        model_id = existing.get(name)
        if model_id is None:
            model_id = api.post("/ai/models", data)
        else:
            api.put("/ai/models/" + str(model_id), data)
        for feature in features:
            api.put("/ai/features/" + feature, {"modelId": model_id})
    chat = api.post("/ai/chat", {"messages": [{"role": "user", "content": "QA"}]})
    assert chat["content"] == "QA chat fixture"
    image = api.post("/ai/image", {"prompt": "QA", "responseFormat": "b64_json"})
    assert base64.b64decode(image[0]["b64_json"]).startswith(b"\x89PNG\r\n\x1a\n"), "Expected PNG bytes"
    check_audio(api)
    print("ihomy AI: chat, image and transcription verified")
    if verify_mail:
        check_mail(api, owner["captcha"])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--media-only", action="store_true")
    parser.add_argument("--check-mail", action="store_true", help="Request a reset email without changing the password")
    args = parser.parse_args()
    media_account = jellyfin()
    if not args.media_only:
        setup_app(media_account, args.check_mail)
