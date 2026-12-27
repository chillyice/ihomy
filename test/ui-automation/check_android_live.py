"""在已登录的本机回环模拟器上验证前台消息服务。仅操作一次性测试包。"""
import argparse
import os
from pathlib import Path
import re
import statistics
import time

from android_matrix import ReviewDevice, select

PACKAGE = "top.ihomy.app.reviews26"
COMPONENT = PACKAGE + "/top.ihomy.app.nativeclient.platform.live.LiveService"
FLOW = "home,weather,book,loan,diary,share,settings,blog,library,cinema,home"


def service_id(dump):
    # dumpsys 偶尔混入 SystemUI 的转储服务。不得把它的启动编号计入应用服务。
    records = re.split(r"(?m)^\s*\*?\s*ServiceRecord\{", dump)
    match = [block for block in records if " " + COMPONENT + "}" in block.partition("\n")[0]]
    if len(match) != 1 or not re.search(r"\bisForeground=true\b", match[0]):
        raise RuntimeError("未找到唯一活动的前台消息服务，请先在测试包登录并打开后台消息提醒")
    ids = re.findall(r"\blastStartId=(\d+)\b", match[0])
    if len(ids) != 1:
        raise RuntimeError("无法核对消息服务启动编号")
    return int(ids[0])


def current(device):
    pid = device.shell("pidof " + PACKAGE + " || true")
    if not pid.isdigit() or PACKAGE + "/" not in device.focus():
        raise RuntimeError("测试应用未在前台")
    return pid, service_id(device.shell("dumpsys activity services " + COMPONENT))


def check(device, cycles):
    if device.pkg != PACKAGE:
        raise ValueError("只允许回环调试包")
    before = device.check(capture=True)
    links = device.call("reverse", "--list").decode("utf-8", "replace")
    if not any(row.split()[-2:] == ["tcp:19482", "tcp:19482"] for row in links.splitlines()):
        raise RuntimeError("缺少隔离环境的 19482 端口映射")
    initial = current(device)
    paths = select(FLOW)
    waiting = []

    def verify():
        if device.incidents() - before:
            raise RuntimeError("检测到新的应用无响应或崩溃")
        if current(device) != initial:
            raise RuntimeError("应用进程或后台消息服务发生重启，或重复收到了启动请求")

    for index in range(cycles):
        for label in FLOW.split(","):
            if label == "weather" and index % 2 == 0:
                device.shell(device.guard + "; input keyevent KEYCODE_HOME")
                time.sleep(0.8)
            result = device.shell(device.intent(paths[label]))
            elapsed = re.search(r"\bWaitTime: (\d+)", result)
            if "Status: ok" not in result or not elapsed:
                raise RuntimeError(f"系统打开 {label} 失败")
            waiting.append(int(elapsed[1]))
            time.sleep(0.9 if label == "home" else 0.45)
        verify()
        print(len(waiting), "次打开，消息服务启动编号", initial[1], flush=True)
    time.sleep(3)
    verify()
    print("am start -W 等待毫秒，中位数", statistics.median(waiting), "最大值", max(waiting))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    sdk = os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT")
    parser.add_argument("--adb", default=str(Path(sdk) / "platform-tools/adb") if sdk else "adb")
    parser.add_argument("--serial", default="emulator-5554")
    parser.add_argument("--cycles", type=int, default=15)
    args = parser.parse_args()
    if not 1 <= args.cycles <= 30:
        parser.error("--cycles 需要在 1 到 30 之间")
    check(ReviewDevice(args.adb, args.serial, PACKAGE), args.cycles)
