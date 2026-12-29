"""Opt-in Windows rehearsal of the real PushRegistry Lua. No APNs or application Redis."""
from pathlib import Path
import json
import os
import re
import subprocess
import tempfile
import time
import textwrap
import uuid


SOURCE = (Path(__file__).resolve().parents[2] /
          "backend/src/main/java/com/ihomy/service/PushRegistry.java")
SOCKET = "/tmp/rc1-redis.sock"


def scripts():
    source = SOURCE.read_text(encoding="utf-8")
    blocks = dict(re.findall(r'(\w+) = new DefaultRedisScript<>\("""(.*?)"""', source, re.S))
    ttl = int(re.search(r"static final long TTL = (\d+);", source)[1])
    if ttl != 7 * 86400:
        raise AssertionError("Recheck subscription expiry against the privacy inventory")
    return textwrap.dedent(blocks["UPDATE"]), textwrap.dedent(blocks["REMOVE"]), ttl


def exercise(run):
    update, remove, ttl = scripts()
    a, b = "711:71:a:", "711:72:b:"
    other = "712:72:c:"

    def change(slot, revision, owner, enabled=True, device="same"):
        user, family, _, _ = owner.split(":")
        keys = [slot, "rev:" + slot, "device:" + device, "user:" + user, "family:" + family]
        keys.append("revoked:" + slot + ":" + owner)
        value = owner + "fixture" if enabled else ""
        return ["EVAL", update, len(keys), *keys, revision, value, owner, ttl, 100, 100 + ttl]

    # Expected replies are checked individually. No application values appear in failures.
    cases = [
        ("initial registration", change("one", 1, a), "1"),
        ("different household", change("one", 3, b), "1"),
        ("delayed enable", change("one", 2, a), "0"),
        ("same revision", change("one", 3, a), "0"),
        ("different lease cannot revoke", change("one", 4, a, False), "0"),
        ("late 410", ["EVAL", remove, 1, "one", a + "fixture"], "0"),
        ("current binding", ["GET", "one"], b + "fixture"),
        ("token moves installations", change("two", 1, other), "1"),
        ("only current device index wins", ["GET", "device:same"], "two"),
        ("remove previous installation", ["EVAL", remove, 1, "one", b + "fixture"], "1"),
        ("new owner survives old 410", ["GET", "device:same"], "two"),
        ("current 410", ["EVAL", remove, 1, "two", other + "fixture"], "1"),
        ("stale after invalidation", change("two", 1, other), "0"),
        ("new lease on same installation", change("two", 2, b), "1"),
        ("valid disable", change("two", 3, b, False), "1"),
        ("delayed after disable", change("two", 2, b), "0"),
        ("no binding", ["EXISTS", "two"], "0"),
        ("seed another account", change("three", 1, a, device="other"), "1"),
        ("new owner's disable overtakes its enable", change("three", 4, other, False), "0"),
        ("current owner remains", ["GET", "three"], a + "fixture"),
        ("no late reactivation", change("three", 3, other), "0"),
        ("previous owner's disable still works", change("three", 2, a, False), "1"),
        ("newer opt-in", change("three", 5, other, device="new"), "1"),
        ("room lookup", ["ZSCORE", "family:72", "three"], str(100 + ttl)),
        ("account lookup", ["ZSCORE", "user:712", "three"], str(100 + ttl)),
    ]
    expiry = ["three", "rev:three", "device:new", "family:72", "user:712", "revoked:three:" + other]
    replies = run([cmd for _, cmd, _ in cases] + [["TTL", key] for key in expiry])
    if len(replies) != len(cases) + len(expiry):
        raise AssertionError("Unexpected Redis response count")
    for (name, _, expected), result in zip(cases, replies):
        if result != expected:
            raise AssertionError(name)
    if not all(ttl - 30 <= int(sec) <= ttl for sec in replies[len(cases):]):
        raise AssertionError("Subscription or index TTL")
    print(f"PASS: {len(cases)} ordering and ownership checks, {len(expiry)} TTL checks")


def main():
    name = "ihomy-push-test-" + uuid.uuid4().hex
    with tempfile.TemporaryDirectory() as config:
        # Force the local Windows engine and a fresh CLI config, even with a remote default context.
        def docker(*args, stdin=None):
            return subprocess.run(
                ["docker", "--config", config, "--host", "npipe:////./pipe/docker_engine", *args],
                input=stdin, capture_output=True, text=True, timeout=60, check=True,
                env={k: v for k, v in os.environ.items()
                     if k.upper() in {"PATH", "SYSTEMROOT", "TEMP", "TMP", "USERPROFILE"}},
            ).stdout.strip()

        def run(commands):
            data = "".join(" ".join(json.dumps(str(value)) for value in cmd) + "\n"
                           for cmd in commands)
            return docker("exec", "-i", name, "redis-cli", "-s", SOCKET, "--raw", stdin=data).splitlines()

        docker("run", "-d", "--rm", "--pull=never", "--network=none", "--name", name,
               "redis:8", "redis-server", "--port", "0", "--unixsocket", SOCKET,
               "--save", "", "--appendonly", "no")
        try:
            for _ in range(20):
                try:
                    if run([["PING"]]) == ["PONG"]:
                        break
                except subprocess.CalledProcessError:
                    pass
                time.sleep(0.2)
            else:
                raise RuntimeError("Private Redis socket unavailable")
            exercise(run)
        finally:
            docker("stop", "--time", "1", name)


if __name__ == "__main__":
    main()
