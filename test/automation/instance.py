"""Provision and operate the loopback-only ihomy automation instance."""

import argparse
import json
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.request

from build_instance import ROOT, RUNTIME, build_backend, build_web
from fixtures.services import weather


HERE = Path(__file__).resolve().parent
BASE = "http://127.0.0.1:15173"
COMPOSE = ["docker", "compose", "-p", "ihomy-automation", "-f", str(HERE / "compose.yml")]
ACCOUNTS = {
    "owner": "OWNER", "member": "MEMBER", "child": "CHILD", "guest": "GUEST",
    "ops": "OPS", "peer": "OWNER", "outsider": "OWNER", "multi": "MEMBER",
    "applicant": "GUEST",
}


def write(path, content):
    path.write_text(content, encoding="utf-8", newline="\n")


def compose(*args):
    subprocess.run([*COMPOSE, *args], cwd=ROOT, check=True)


def local_engine():
    endpoint = os.environ.get("DOCKER_HOST")
    if not endpoint or os.environ.get("DOCKER_CONTEXT"):
        endpoint = subprocess.check_output(
            ["docker", "context", "inspect", "--format", "{{.Endpoints.docker.Host}}"],
            text=True).strip()
    if not endpoint.startswith(("npipe://", "unix://")):
        sys.exit("This instance requires a local Docker socket. Current endpoint: " + endpoint)


def prepare(garden_schema):
    # The hosted layout job checks the 137 ihomy tables without the separate games repository.
    if garden_schema is not None and not garden_schema.is_file():
        sys.exit(f"Garden DDL missing: {garden_schema}. Supply --garden-schema PATH.")
    for subdir in ("init", "secrets", "uploads", "backups", "logs"):
        (RUNTIME / subdir).mkdir(parents=True, exist_ok=True)
    state_path = RUNTIME / "secrets" / "instance.json"
    if not state_path.exists():
        volume = subprocess.check_output(["docker", "volume", "ls", "-q",
                                          "--filter", "name=^ihomy-automation_database$"], text=True)
        if volume.strip():
            sys.exit("Restore data/automation/secrets/instance.json for the existing automation volume.")
        values = {name: secrets.token_hex(24) for name in ("mysql", "app", "redis", "jwt")}
        values["login"] = "Qa-" + secrets.token_urlsafe(15) + "7"
        with state_path.open("x", encoding="utf-8") as handle:
            json.dump(values, handle)
    values = json.loads(state_path.read_text(encoding="utf-8"))
    write(RUNTIME / "secrets" / "mysqlroot", values["mysql"] + "\n")
    write(RUNTIME / "secrets" / "redis.conf", f"requirepass {values['redis']}\n")
    accounts = {"baseUrl": BASE, "captcha": "qwer", "password": values["login"],
                "accounts": [{"email": f"qa-{key}@automation.invalid", "role": role}
                             for key, role in ACCOUNTS.items()]}
    write(RUNTIME / "accounts.json", json.dumps(accounts, indent=2) + "\n")

    # MySQL's entrypoint only runs these files when its project-specific volume is empty.
    init = RUNTIME / "init"
    shutil.copyfile(ROOT / "backend/src/main/resources/schema.sql", init / "10-ihomy.sql")
    garden = garden_schema.read_text(encoding="utf-8-sig") if garden_schema is not None else ""
    write(init / "20-garden.sql", "CREATE DATABASE games CHARACTER SET utf8mb4 "
          "COLLATE utf8mb4_unicode_ci;\nUSE games;\n" + garden)
    grants = []
    for host in ("localhost", "%"):
        grants += [f"ALTER USER 'ihomy'@'{host}' IDENTIFIED BY '{values['app']}';",
                   f"GRANT SELECT, INSERT, UPDATE, DELETE ON games.* TO 'ihomy'@'{host}';"]
    grants.append("INSERT INTO ihomy.sys_parameter (name,value) VALUES ('automation.instance','isolated-v1');")
    write(init / "30-instance.sql", "\n".join(grants) + "\n")

    config = {
        "spring": {
            "datasource": {"url": "jdbc:mysql://mysql:3306/ihomy?characterEncoding=utf8&"
                           "serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true",
                           "username": "ihomy", "password": values["app"],
                           "hikari": {"minimum-idle": 1, "maximum-pool-size": 8}},
            "data": {"redis": {"host": "redis", "port": 6379, "password": values["redis"]}},
            "mail": {"host": "mail", "port": 1025, "properties": {
                "mail.smtp.auth": False, "mail.smtp.starttls.enable": False}},
        },
        "jwt": {"secret": "ihomy-secret-key-" + values["jwt"]},
        "app": {"captcha-fixed-code": accounts["captcha"], "dev-tools-enabled": True,
                "cors-allowed-origins": BASE + "," + BASE.replace("127.0.0.1", "localhost"),
                "mail": {"from": "qa@automation.invalid", "reminder-from": "qa@automation.invalid",
                         "reset-url-base": BASE + "/reset-password", "reminder-url-base": BASE + "/plan"},
                "log-alert": {"mail-to": "qa-ops@automation.invalid"}},
    }
    write(RUNTIME / "external.yml", json.dumps(config, indent=2))


def run_sql(filename):
    # Only the dedicated Compose service can receive this file. Never use a host DSN.
    compose("cp", str(RUNTIME / filename), "mysql:/tmp/" + filename)
    compose("exec", "-T", "mysql", "sh", "-ec",
            'export MYSQL_PWD="$(cat /run/secrets/mysqlroot)"; '
            'exec mysql --default-character-set=utf8mb4 --batch '
            '-uroot ihomy -e "source /tmp/' + filename + '"')


def seed(*, core_only=False):
    import bcrypt
    accounts = json.loads((RUNTIME / "accounts.json").read_text(encoding="utf-8"))
    hashed = bcrypt.hashpw(accounts["password"].encode(), bcrypt.gensalt(rounds=10)).decode()
    flags = ["--core-only"] if core_only else []
    subprocess.run([sys.executable, str(HERE / "fixtures" / "prepare.py"), "--output", str(RUNTIME), *flags],
                   env={**os.environ, "IHOMY_AUTOMATION_PASSWORD_HASH": hashed}, check=True)
    run_sql("seed.sql")
    run_sql("verify.sql")
    for key, payload in weather().items():
        subprocess.run([*COMPOSE, 'exec', '-T', 'redis', 'sh', '-ec',
                        'export REDISCLI_AUTH="$(cut -d " " -f 2 /run/secrets/redisconf)"; '
                        'exec redis-cli -e -x SET "$1"', 'sh', key],
                       input=json.dumps(payload).encode(), cwd=ROOT, check=True)


def ready():
    deadline = time.monotonic() + 900
    while time.monotonic() < deadline:
        try:
            with urllib.request.urlopen(BASE + "/api/public/health", timeout=4) as response:
                body = json.load(response)
            if body.get("code") == 0 and body["data"]["status"] == "UP":
                return
        except (OSError, ValueError):
            pass
        time.sleep(2)
    sys.exit("Backend startup timed out. Use instance.py logs.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["up", "seed", "verify", "stop", "logs", "status"])
    parser.add_argument("--garden-schema", type=Path, default=ROOT.parent /
                        "ihomy_games/home_garden_moments/db/schema.sql")
    args = parser.parse_args()
    local_engine()
    if args.action == "up":
        prepare(args.garden_schema)
        if not (RUNTIME / "ihomy-backend.jar").is_file():
            build_backend()
        if not (RUNTIME / "web/index.html").is_file():
            build_web()
        compose("up", "-d", "--wait", "mysql", "redis")
        seed()
        compose("up", "-d")
        ready()
        subprocess.run([sys.executable, str(HERE / "integrations/configure.py")], check=True)
        verify(prepare_resources=True)
    elif args.action == "seed":
        seed()
        ready()
        verify(prepare_resources=True)
    elif args.action == "verify":
        run_sql("verify.sql")
        verify()
    elif args.action == "stop":
        compose("stop")
    elif args.action == "logs":
        compose("logs", "--tail", "100", "backend")
    else:
        compose("ps", "-a")


def verify(prepare_resources=False):
    flags = ['--prepare'] if prepare_resources else []
    subprocess.run([sys.executable, '-X', 'utf8', '-u', str(HERE / 'verify_instance.py'), *flags], check=True)


if __name__ == "__main__":
    main()
