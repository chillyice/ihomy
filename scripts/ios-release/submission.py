"""Local App Store Connect worksheet. No HTTP, portal access or credential input."""
import argparse
import json
from pathlib import Path
import struct
import subprocess
import sys
import zlib

import check
import review_cycle
import system_capabilities

HERE = Path(__file__).resolve().parent
LIMITS = {"name": 30, "subtitle": 30, "description": 4000, "promotionalText": 170}
BYTES = {"keywords": 100, "notes": 4000}
# Deliberately narrow house capture plan, not the full set of Apple formats.
SIZES = {"iphone": (1320, 2868), "ipad": (2752, 2064)}
EVIDENCE = ("workspaceDeviceIsolation", "reviewRealtime", "systemCapabilityWalkthrough", "nativeReviewAccess", "candidateBuild", "isolatedRouting", "reviewAccounts", "crossHouseholdTests",
            "deviceWalkthrough", "publicPages", "privacyAndVendors", "ageQuestionnaire",
            "exportDetermination", "mainlandEligibility", "contentRights", "reviewContact",
            "screenshotsInspected", "reviewNotesFinalized")


def validate(data):
    errors = []
    for key, limit in {**LIMITS, **BYTES}.items():
        value = data.get(key)
        if not isinstance(value, str) or not value.strip():
            errors.append(key)
        elif len(value.encode() if key in BYTES else value) > limit:
            errors.append(key)
    words = str(data.get("keywords", "")).split(",")
    if (len(set(words)) != len(words) or any(len(w) < 3 or w.strip() != w or "，" in w
            or w.lower() == data.get("name", "").lower() for w in words)):
        errors.append("keyword list")
    shots = data.get("shots")
    if not isinstance(shots, list) or not 1 <= len(shots) <= 10 or not all(
            isinstance(row, list) and len(row) == 2 and all(isinstance(s, str) and s.strip()
            for s in row) for row in shots):
        errors.append("shots")
    return errors


def png_header(stream, size):
    header = stream.read(33)
    if len(header) != 33 or not header.startswith(b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR"):
        return False
    width, height, depth, color, compression, filtering, interlace, crc = struct.unpack(">IIBBBBBI", header[16:])
    return ((width, height) == size and depth == 8 and color == 2 and compression == filtering == 0
            and interlace in (0, 1) and crc == zlib.crc32(header[12:29]))


def captures(folder, count):
    issues = []
    for device, size in SIZES.items():
        for number in range(1, count + 1):
            name = f"{device}-{number:02}.png"
            try:
                path = folder / name
                if path.is_symlink() or not path.is_file():
                    raise OSError
                with path.open("rb") as stream:
                    if not png_header(stream, size):
                        issues.append(name + " header")
            except OSError:
                issues.append(name + " missing")
    return issues


def pending(evidence, version):
    if evidence.get("version") != version:
        return ["evidence version", *EVIDENCE]
    return [k for k in EVIDENCE if evidence.get(k) is not True]


def review_transport_issues(source):
    required = ("X-Ihomy-Review-Cycle", "Authorization", "review-ready", "chatMergeMessages",
                "room-preference", "connection.network.webSocketTask", "task.cancel(", "current()")
    forbidden = ("URLSession.shared", "URLSessionConfiguration.default", "AppConfig.apiBaseURL",
                 "UserDefaults", "KeychainStore", "ChatStore.shared", "queryItems", "?token=",
                 "AVAudioSession", "AVCaptureDevice", "WebModuleView(", "registerForRemoteNotifications")
    return [word for word in required if word not in source] + [word for word in forbidden if word in source]


def swift_sources():
    # Keep release instructions tied to visible user paths, not just route count.
    anchors = {
        "Core/Routing/RouteDestination.swift": ("AlbumDetailView(", "ScheduleHubView(", "TaskListView(", "BlogDetailView("),
        "Features/Auth/LoginView.swift": ("验证码，点击刷新", "邮箱即登录账号"),
        "Features/Auth/DemoWorkspaceView.swift": ("进入原生演示", "进入网页演示", "退出演示"),
        "Features/Auth/NativeReviewView.swift": ("家庭成员", "家庭计划", "登录演示工作区", ".background", "聊天与通信保护", "查看注销影响", "上传示例图"),
        "Features/Auth/NativeReviewWorkspace.swift": ("X-Ihomy-Review-Cycle", "invalidateAndCancel()", "AuthPolicyValidator.valid", "reviewDisposable", "REPORT_MESSAGE", "hasArchiveEnvelope"),
        "Core/Networking/HTTPClient.swift": ("X-Ihomy-Workspace", "NativeReviewConnection.permits"),
        "Core/Networking/APIClient.swift": ("session.accepts(http)",),
        "Features/Settings/ProfileView.swift": ("账号与数据", "隐私与数据"),
        "Features/Settings/StoreAccountView.swift": ("注销账号", "查看注销影响"),
        "Features/Chat/ChatMessageViews.swift": ("通信保护",),
        "Features/Chat/ChatComposerView.swift": ('WebModuleView(path: "/chat"',),
    }
    issues = []
    for path, markers in anchors.items():
        source = check.APP / path
        if not source.is_file() or not all(mark in check.read(source) for mark in markers):
            issues.append(path)
    realtime = check.APP / "Features/Auth/ReviewChat.swift"
    if not realtime.is_file() or review_transport_issues(check.read(realtime)):
        issues.append("review socket boundary")
    if 'TARGETED_DEVICE_FAMILY: "1,2"' not in check.read(check.IOS / "project.yml"):
        issues.append("device family")
    icon = check.APP / "Resources/Assets.xcassets/AppIcon.appiconset/AppIcon-512@2x.png"
    if not icon.is_file():
        issues.append("app icon missing")
    else:
        with icon.open("rb") as stream:
            if not png_header(stream, (1024, 1024)):
                issues.append("app icon header")
    return issues


def workspace_issues(policy):
    if not isinstance(policy, dict) or set(policy) != {"demoOrigin"}:
        return ["workspace policy"]
    value = policy["demoOrigin"]
    if not value:
        return ["demo origin missing"]
    if not isinstance(value, str) or not value.startswith("https://") or len(value) > 261:
        return ["demo origin invalid"]
    host = value[len("https://"):]
    if not review_cycle.HOST.fullmatch(host) or host.endswith((".invalid", ".example", ".test", ".localhost")):
        return ["demo origin invalid"]
    return []


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--captures", type=Path, help="Local folder of designated synthetic PNG captures")
    parser.add_argument("--strict", action="store_true", help="Return 2 for any outstanding sign-off")
    args = parser.parse_args()
    data = json.loads(check.read(HERE / "listing.json"))
    errors = validate(data)
    if errors:
        print("Invalid copy:", ", ".join(errors))
        return 1
    print("Draft bytes:", {k: len(data[k].encode()) for k in BYTES})
    version = check.read(check.ROOT / "VERSION").strip()
    issues = pending(json.loads(check.read(HERE / "evidence.json")), version)
    issues.extend(swift_sources())
    issues.extend(system_capabilities.issues(system_capabilities.inventory()))
    try:
        issues.extend(workspace_issues(json.loads(check.read(check.ROOT / "frontend/workspaces/WorkspacePolicy.json"))))
    except (OSError, ValueError):
        issues.append("workspace policy unavailable")
    filing = json.loads(check.read(HERE / "filing.json"))
    try:
        check.identity(filing)
        issues.extend(check.pending(filing))
    except (ValueError, KeyError, IndexError):
        issues.append("identity or filing mismatch")
    for script in ("check.py", "review.py"):
        result = subprocess.run([sys.executable, "-B", str(HERE / script)], cwd=HERE,
                                capture_output=True, timeout=180)
        if result.returncode:
            issues.append("rerun " + script)
    if "[" in data["notes"] or "]" in data["notes"]:
        issues.append("draft notes")
    issues.extend(captures(args.captures, len(data["shots"])) if args.captures else ["capture set"])
    print("Source", version, "| Unresolved:", ", ".join(issues) or "none recorded")
    print("Local worksheet only. Does not verify online isolation, actual build, Apple or MIIT approval.")
    return 2 if args.strict and issues else 0


if __name__ == "__main__":
    sys.exit(main())
