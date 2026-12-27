"""Wait for a responsive Android emulator before installing a build or capturing a screen."""
import argparse
from pathlib import Path
import re
import shlex
import subprocess
import time
import xml.etree.ElementTree as ET

from android_matrix import ReviewDevice, guest_load_ready, windows_available_mib


def system_dialog(focus):
    """Match the current system ANR only. Historical LAST ANR sections must not be used."""
    return re.search(
        r"mCurrentFocus=Window\{[^\n}]* Application Not Responding: "
        r"(com\.android\.systemui|com\.google\.android\.[a-zA-Z0-9._:]+)\}\s*$", focus
    )


def wait_control(raw):
    start, end = raw.find(b"<hierarchy"), raw.find(b"</hierarchy>")
    if not 0 <= start < end:
        return None
    try:
        tree = ET.fromstring(raw[start:end + len(b"</hierarchy>")])
    except ET.ParseError:
        return None
    found = [n for n in tree.iter("node") if n.get("package") == "android"
             and n.get("resource-id") == "android:id/aerr_wait" and n.get("enabled") == "true"
             and n.get("clickable") == "true"]
    if len(found) != 1:
        return None
    bounds = re.fullmatch(r"\[(\d+),(\d+)]\[(\d+),(\d+)]", found[0].get("bounds", ""))
    if bounds:
        x, y, right, bottom = map(int, bounds.groups())
        if x < right and y < bottom:
            return (x + right) // 2, (y + bottom) // 2
    return None


def wait_system(device, focus):
    if not system_dialog(focus):
        return False
    raw = device.call("exec-out", "uiautomator", "dump", "--compressed", "/dev/tty", timeout=40)
    point = wait_control(raw)
    if point is None or device.focus() != focus:
        return False
    # Guard the focus a second time on the device. Never close an app or change system settings.
    device.shell("dumpsys window displays | grep mCurrentFocus | grep -qF "
                 + shlex.quote(focus) + f" && input tap {point[0]} {point[1]}")
    return True


def snapshot(device):
    probe = device.call("shell", "getprop ro.kernel.qemu; getprop sys.boot_completed; "
                        "dumpsys window displays | grep mCurrentFocus; "
                        "logcat -b events -d -s am_anr am_crash | grep -E 'am_anr|am_crash' | tail -1",
                        timeout=15).decode("utf-8", "replace")
    lines = [line.strip() for line in probe.splitlines() if line.strip()]
    if not lines or lines[0] != "1":
        raise RuntimeError("The target is not an emulator")
    if len(lines) < 3 or lines[1] != "1":
        return "", ""
    return lines[2], lines[3] if len(lines) > 3 else ""


def wait_ready(device, timeout, stable, recover, min_host_mib=0, avd_name=None, check_guest_load=False):
    started = time.monotonic()
    healthy_since = None
    previous_event = None
    recovered = set()
    seen = False
    disconnected_since = None
    waiting_for_memory = False
    quiet_samples = 0
    while time.monotonic() - started < timeout:
        before = time.monotonic()
        if healthy_since is None:
            quiet_samples = 0
        try:
            if min_host_mib:
                free = windows_available_mib()
                if free is not None and free < min_host_mib:
                    # Under memory pressure the system can lose services even after sys.boot_completed.
                    # Never touch a dialog, install or launch the app until a fresh stable interval.
                    if not waiting_for_memory:
                        print("Startup paused. Available host MiB", free, flush=True)
                    waiting_for_memory = True
                    healthy_since = None
                    previous_event = None
                    time.sleep(5)
                    continue
                waiting_for_memory = False
            if avd_name:
                names = device.call("emu", "avd", "name", timeout=8).decode("utf-8", "replace").splitlines()
                if avd_name not in names:
                    raise RuntimeError("The AVD on the selected port has changed")
                seen = True
                disconnected_since = None
            focus, event = snapshot(device)
            if system_dialog(focus):
                if not recover:
                    raise RuntimeError("Current system ANR. Check the emulator window before continuing")
                # UIAutomator and the system UI may return before the same dialog has left the screen.
                # Select Wait at most once per uniquely identified window. Keep probing without more taps.
                if focus not in recovered and wait_system(device, focus):
                    recovered.add(focus)
                    print("Selected Wait for the focused Android system dialog", flush=True)
            elif "Application Not Responding:" in focus or "has stopped" in focus:
                raise RuntimeError("Current application error. No control was pressed")
            ok = ("mCurrentFocus=Window{" in focus and "/" in focus and
                  event == previous_event and time.monotonic() - before <= 6)
            previous_event = event
            if ok:
                if healthy_since is None:
                    healthy_since = time.monotonic()
                if check_guest_load:
                    load = device.call("shell", "nproc; cat /proc/loadavg", timeout=8).decode("ascii", "replace")
                    lines = [line.strip() for line in load.splitlines() if line.strip()]
                    quiet = (len(lines) == 2 and guest_load_ready(*lines)
                             and time.monotonic() - before <= 6)
                    quiet_samples = quiet_samples + 1 if quiet else 0
                    if not quiet and time.monotonic() - healthy_since >= stable and len(lines) == 2:
                        print("Waiting for guest CPU, load", lines[1].split()[0], flush=True)
                if time.monotonic() - healthy_since >= stable and (not check_guest_load or quiet_samples >= 3):
                    print("Emulator ready. Stable for", stable, "s. Elapsed", round(time.monotonic() - started), "s")
                    return
            else:
                healthy_since = None
        except subprocess.SubprocessError:
            healthy_since = None
            if avd_name and seen:
                if disconnected_since is None:
                    disconnected_since = time.monotonic()
                elif time.monotonic() - disconnected_since > 45:
                    raise RuntimeError("The AVD disconnected during startup") from None
        time.sleep(4)
    raise RuntimeError("Emulator is not stable. Inspect current focus, CPU/memory and new ANR events")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", type=Path, default=Path("adb"))
    parser.add_argument("--serial", default="emulator-5554")
    parser.add_argument("--timeout", type=int, default=600)
    parser.add_argument("--stable", type=int, default=65)
    parser.add_argument("--avd-name", help="Reject a different device reusing this port")
    parser.add_argument("--min-host-mib", type=int, default=0, help="Available Windows RAM required during startup")
    parser.add_argument("--check-guest-load", action="store_true", help="Wait for three idle probes on cold boot")
    parser.add_argument("--recover-system", action="store_true", help="Only select Wait in a verified Android system ANR")
    args = parser.parse_args()
    if args.stable < 0 or args.timeout <= args.stable:
        parser.error("--timeout must exceed --stable >= 0")
    device = ReviewDevice(str(args.adb), args.serial, "top.ihomy.app.qa")
    if args.min_host_mib < 0:
        parser.error("--min-host-mib cannot be negative")
    wait_ready(device, args.timeout, args.stable, args.recover_system, args.min_host_mib,
               args.avd_name, args.check_guest_load)


if __name__ == "__main__":
    main()
