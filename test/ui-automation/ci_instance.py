"""Start only the disposable GitHub layout instance. No deployment, external DDL or credentials."""

import json
import os
import shutil
import sys
from functools import partial
from pathlib import Path


def main():
    if os.getenv("GITHUB_ACTIONS") != "true" or os.getenv("RUNNER_ENVIRONMENT") != "github-hosted":
        sys.exit("Only run this entry point on a fresh GitHub-hosted runner")
    import yaml

    sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "automation"))
    import instance as server
    from fixtures.services import prepare_private_samples

    server.local_engine()
    runtime = server.RUNTIME
    server.BASE = "http://127.0.0.1:19482"
    if runtime.exists() or not (server.ROOT / "frontend/dist/index.html").is_file():
        sys.exit("Expected an unused data directory and a fresh Web build")
    server.prepare(None)
    for source in ("backend/target/ihomy-backend.jar", "VERSION", "test/automation/nginx.conf"):
        shutil.copyfile(server.ROOT / source, runtime / Path(source).name)
    (server.ROOT / "frontend/dist").rename(runtime / "web")
    # Keep MySQL, Redis and Java on an internal network. Only nginx sees a runner loopback port.
    source = yaml.safe_load((server.HERE / "compose.yml").read_text("utf-8"))
    source.pop("include")
    source["name"] = "ihomy-layout"
    if set(source["services"]) != {"mysql", "redis", "backend", "web"}:
        sys.exit("Review the test services before adding them to CI")
    for service in source["services"].values():
        service.pop("restart", None)
        if service.get("ports") and service is not source["services"]["web"]:
            sys.exit("Only nginx can have a published port")
    source["networks"] = {"default": {"internal": True}, "loopback": {}}
    source["services"]["web"].update(ports=["127.0.0.1:19482:80"], networks=["default", "loopback"])
    manifest = runtime / "compose.yml"
    server.write(manifest, yaml.safe_dump(source, sort_keys=False))
    server.COMPOSE = ["docker", "compose", "-p", "ihomy-layout", "-f", str(manifest)]
    server.compose("up", "-d", "--wait", "mysql", "redis")
    server.seed(core_only=True)
    # This one synthetic LINK row references the test server's default port in the normal seed.
    server.write(runtime / "link.sql", """
CREATE TEMPORARY TABLE link_guard (ok INT NOT NULL CHECK (ok=1));
INSERT INTO link_guard SELECT COUNT(*) FROM sys_parameter WHERE name='automation.instance' AND value='isolated-v1';
UPDATE game_info SET link_url='http://127.0.0.1:19482/bit-pouch/tools/format'
WHERE family_id=73001 AND id=73004 AND user_id=73001 AND link_url='http://127.0.0.1:15173/games';
""")
    server.run_sql("link.sql")
    server.compose("up", "-d", "--wait")
    server.ready()

    # Import after selecting the test origin. All accounts and all files are synthetic.
    import verify_instance as verify

    accounts = json.loads((runtime / "accounts.json").read_text("utf-8"))
    result = verify.success("/auth/login", body={
        "email": "qa-owner@automation.invalid", "password": accounts["password"],
        "captchaId": verify.success("/auth/captcha")["captchaId"], "captchaCode": accounts["captcha"],
    })
    verify.fixture_agreement("owner", accounts, result)
    get = partial(verify.success, token=result["accessToken"])
    # The first household message is id 73001. Id gaps across families are not unread messages.
    home = get("/chat/unread")
    own_room = next(r for r in get("/chat/rooms") if r["self"])
    assert home["lastMsgId"] == 73001 and home["unread"] == own_room["unread"] == 1
    prepare_private_samples(get)
    print("Isolated layout service and synthetic account ready")


if __name__ == "__main__":
    main()
