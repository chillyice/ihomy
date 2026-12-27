"""Exercise the real Android login form in a fresh GitHub-hosted AVD. Never dump a filled form."""

import json
import os
import re
import shlex
import subprocess
import sys
import time

from android_matrix import ReviewDevice, password_action, split_dump, tap_position
from matrix_fixture import DEFAULT_INSTANCE, OWNER, instance_origin, owner_session

PACKAGE = "top.ihomy.app.reviews26"


def nodes(device):
    command = f"{device.guard}; uiautomator dump --compressed /dev/tty 2>/dev/null; {device.guard}"
    for _ in range(3):
        tree = split_dump(device.call("exec-out", "sh", "-c", command), True)[0]
        if tree is not None:
            return tree
        time.sleep(1)
    raise RuntimeError("Login controls not ready")


def fields(device, tree):
    return [e for e in tree.iter("node") if e.get("package") == device.pkg and e.get("class", "").endswith("EditText")]


def fill(device, index, value):
    if not re.fullmatch(r"[-_.@a-zA-Z0-9]+", value):
        raise ValueError("Unexpected test input")
    for attempt in range(3):
        controls = fields(device, nodes(device))
        if len(controls) != 3 or (controls[index].get("password") == "true") != (index == 1):
            raise RuntimeError("Unexpected login fields")
        device.shell(f"{device.guard}; input tap {tap_position(controls[index])}; sleep 1")
        focused = [node for node in fields(device, nodes(device)) if node.get("focused") == "true"]
        if len(focused) != 1 or (focused[0].get("password") == "true") != (index == 1):
            raise RuntimeError("Input did not receive focus")
        commands = []
        if attempt or focused[0].get("text"):
            commands.append("input keyevent KEYCODE_MOVE_END; input keycombination 113 29; input keyevent 67; sleep .4")
        for pos in range(0, len(value), 5):
            commands.append(f"{device.guard}; input text {shlex.quote(value[pos:pos+5])}; sleep .3")
        commands.append(f"sleep .6; if dumpsys input_method | grep -q mInputShown=true; then {device.guard}; input keyevent 4; sleep 1; fi")
        # Use stdin, never command-line arguments, logs, screenshots or a token injection hook.
        result = subprocess.run(device.adb + ["shell", "-T"], input=("\n".join(commands) + "\n").encode(),
                                stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=70)
        if result.returncode:
            raise RuntimeError("Interrupted while entering a test field")
        tree = nodes(device)
        current = fields(device, tree)
        if len(current) == 3:
            text = current[index].get("text", "")
            if index != 1 and text == value:
                return
            if (index == 1 and current[index].get("password") == "true" and password_action(tree, device.pkg) is not None
                    and (not text or len(text) == len(value))):
                return
    raise RuntimeError(f"Login field {index + 1} did not retain the input")


def main():
    if os.getenv("GITHUB_ACTIONS") != "true" or os.getenv("RUNNER_ENVIRONMENT") != "github-hosted":
        sys.exit("Only run this entry point on a fresh GitHub-hosted runner")
    device = ReviewDevice("adb", "emulator-5554", PACKAGE)
    before = device.check(capture=True)
    if device.call("emu", "avd", "name").decode().splitlines()[0] != "ihomy_ci":
        sys.exit("Unexpected AVD")
    if "tcp:19482 tcp:19482" not in device.call("reverse", "--list").decode():
        sys.exit("Expected a dedicated loopback reverse rule")
    accounts = json.loads((DEFAULT_INSTANCE / "accounts.json").read_text("utf-8"))
    base = instance_origin(accounts)
    if base != "http://127.0.0.1:19482":
        sys.exit("Unexpected instance")
    owner_session(base, accounts, {})
    device.prepare("phone-dawn", "warm", logged_out=True)
    for index, value in enumerate([OWNER, accounts["password"], accounts["captcha"]]):
        fill(device, index, value)
        print("Verified login field", index + 1, flush=True)
    tree = nodes(device)
    if fields(device, tree)[0].get("text") != OWNER:
        raise RuntimeError("Login identity changed")
    buttons = [tap_position(n) for n in tree.iter("node") if n.get("package") == PACKAGE and n.get("text") == "登录"]
    if not buttons:
        raise RuntimeError("Login action is unavailable")
    point = max(buttons, key=lambda p: int(p.split()[1]))
    device.shell(f"{device.guard}; input tap {point}; sleep 3")
    for _ in range(12):
        labels = {n.get("text") for n in nodes(device).iter("node") if n.get("package") == PACKAGE}
        if (labels & {"QA Family 73001", "家人动态", "家庭动态", "我的", "开始今天", "随手记", "家庭首页"}
                and not (labels & {"欢迎回家", "同意并继续"})):
            if device.incidents() - before:
                raise RuntimeError("An Android crash or ANR occurred during login")
            print("Authenticated via the Android form. No new ANRs or crashes.")
            return
        time.sleep(1)
    raise RuntimeError("Login did not reach the synthetic household")


if __name__ == "__main__":
    main()
