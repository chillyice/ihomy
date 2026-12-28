"""在 macOS 顺序运行户型图的 iPhone、iPad 回归并保留两个结果包。"""
import argparse
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path


PROJECT = Path(__file__).resolve().parents[2] / "frontend" / "ios-native"
TESTS = ("IhomyTests/ItemFloorPlanTests", "IhomyTests/ItemPlanContractTests", "IhomyUITests/ItemMapTests")


def devices(runtimes, prefix, selected=None):
    """优先选择指定模拟器，其次为已启动设备和较新的 iOS 运行时。"""
    candidates = []
    for runtime, entries in runtimes.items():
        match = re.search(r"\.iOS-(\d+)(?:-(\d+))?", runtime)
        if not match or int(match[1]) < 17:
            continue
        version = (int(match[1]), int(match[2] or 0))
        for entry in entries:
            if not entry.get("isAvailable", True):
                continue
            if selected and entry["udid"] != selected:
                continue
            kind = entry.get("deviceTypeIdentifier", "").split(".")[-1] or entry["name"]
            if kind.startswith(prefix):
                candidates.append((entry["state"] == "Booted", version, entry["name"], entry["udid"]))
    return sorted(candidates, reverse=True)


def arguments(udid, output, family):
    return [
        "xcodebuild", "test", "-project", "IhomyNative.xcodeproj", "-scheme", "Ihomy",
        "-configuration", "Debug", "-destination", f"platform=iOS Simulator,id={udid}",
        "-parallel-testing-enabled", "NO",
        "-derivedDataPath", str(output / "DerivedData"),
        "-resultBundlePath", str(output / (family + ".xcresult")),
        *["-only-testing:" + test for test in TESTS],
    ]


def run(args):
    if sys.platform != "darwin" or any(not shutil.which(t) for t in ("xcodebuild", "xcodegen", "xcrun")):
        raise SystemExit("需要 macOS、Xcode 和 XcodeGen。未执行 iOS 模拟器测试。")
    raw = subprocess.check_output(["xcrun", "simctl", "list", "devices", "available", "-j"])
    runtimes = json.loads(raw)["devices"]
    selected = {}
    for family, choice in (("iPhone", args.phone), ("iPad", args.tablet)):
        candidates = devices(runtimes, family, choice)
        if not candidates:
            raise SystemExit(f"缺少可用的 {family} 模拟器，请检查 iOS 17 或更高版本及指定的 UDID。")
        _, version, name, udid = candidates[0]
        print(f"{family}   {name}   iOS {version[0]}.{version[1]}", flush=True)
        selected[family] = udid
    output = Path(tempfile.mkdtemp(prefix="ihomy-item-", dir=args.output)).resolve()
    print(f"测试日志与结果包保存到 {output}", flush=True)
    subprocess.run(["xcodegen", "generate"], cwd=PROJECT, check=True)
    failures = []
    for family, udid in selected.items():
        log = output / (family + ".log")
        with log.open("wb") as stream:
            result = subprocess.run(arguments(udid, output, family), cwd=PROJECT,
                                    stdout=stream, stderr=subprocess.STDOUT, check=False)
        text = log.read_text(encoding="utf-8", errors="replace")
        absent = [test for test in TESTS if not re.search(
            r"Test Case .*" + re.escape(test.split("/")[-1]) + r".* passed", text)]
        if result.returncode or absent or re.search(r"Test Case .* skipped", text):
            failures.append(family)
            print(f"{family} 存在失败、跳过或未执行的用例，详见 {log}", flush=True)
        else:
            print(f"{family} 的三组测试通过", flush=True)
    if failures:
        raise SystemExit("待复查的设备组为 " + "、".join(failures))


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--phone", help="指定 iPhone 模拟器 UDID")
    cli.add_argument("--tablet", help="指定 iPad 模拟器 UDID")
    cli.add_argument("--output", type=Path, help="存放结果的已有目录，默认系统临时目录")
    run(cli.parse_args())
