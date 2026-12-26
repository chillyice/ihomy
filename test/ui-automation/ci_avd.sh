#!/usr/bin/env bash
# Only the disposable CI AVD created by android-native-check.yml. Never clear userdata.
set -euo pipefail
[[ "$GITHUB_ACTIONS" == true && "$RUNNER_ENVIRONMENT" == github-hosted ]]
[[ "$#" == 1 && ( "$1" == start || "$1" == restart || "$1" == recover ) ]]
cd "$(dirname "$0")"
export ANDROID_USER_HOME="$HOME/.android"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME
ANDROID_AVD_HOME="$(cat "$RUNNER_TEMP/ihomy-avd-home")"
export PATH="$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH"
test -s "$ANDROID_AVD_HOME/ihomy_ci.ini"
avd=(adb -s emulator-5554)
incident="$RUNNER_TEMP/ihomy-app-incident"
[[ ! -e "$incident" ]] || { echo "A crash or ANR was recorded for the application."; exit 1; }
driver=swiftshader
if [[ "$TARGET" == android-*-dawn || "$TARGET" == android-*-dusk ]]; then
  driver=software
fi
if [[ "$1" == recover ]]; then
  # Only an exited QEMU can be recovered. An offline ADB connection, hung guest or app
  # failure with a live process must fail the job. Keep data and all completed checks.
  [[ "$TARGET" == android-*-dawn || "$TARGET" == android-*-dusk ]]
  pid="$(cat "$RUNNER_TEMP/avd.pid")"
  [[ "$pid" =~ ^[1-9][0-9]+$ ]]
  if kill -0 "$pid" 2>/dev/null && [[ "$(ps -p "$pid" -o stat=)" != Z* ]]; then
    echo "The AVD is still alive. No automatic recovery."
    exit 1
  fi
  if timeout 8 "${avd[@]}" get-state 2>/dev/null | grep -qx device; then exit 1; fi
  [[ ! -e "$incident" ]]
  case "$RECOVERY" in
    1) driver=swiftshader ;;
    2) driver=swangle ;;
    3) driver=lavapipe ;;
    *) exit 1 ;;
  esac
  grep -E '^QEMU exit [0-9]+$' "$RUNNER_TEMP/avd.log" || true
  cp "$RUNNER_TEMP/avd.log" "$RUNNER_TEMP/avd-before-$RECOVERY.log"
  echo "::warning::Hosted emulator process $pid exited. Recovery $RECOVERY with $driver, same user data and page records."
elif [[ "$1" == restart ]]; then
  # The AVD process itself can leak gfxstream color buffers between heavy WebView batches.
  # Fail on a lost device or an app incident. Resume only after a normal, deliberate shutdown.
  [[ "$("${avd[@]}" emu avd name | head -1 | tr -d '\r')" == ihomy_ci ]]
  pid="$(cat "$RUNNER_TEMP/avd.pid")"
  [[ "$pid" =~ ^[1-9][0-9]+$ ]]
  kill -0 "$pid"
  events="$("${avd[@]}" logcat -b events -d -s am_anr am_crash)"
  if grep -Fq 'top.ihomy.app.reviews26' <<< "$events"; then
    echo 'Found an app ANR or crash before restart.'
    exit 1
  fi
  "${avd[@]}" shell sync
  "${avd[@]}" emu kill
  # Under host I/O pressure QEMU can take more than 45s to flush graphics buffers.
  # Wait for both the original process and its supervisor's exit status.
  for _ in {1..150}; do
    if ! kill -0 "$pid" 2>/dev/null || [[ "$(ps -p "$pid" -o stat=)" == Z* ]]; then
      if grep -Eq '^QEMU exit [0-9]+$' "$RUNNER_TEMP/avd.log"; then break; fi
    fi
    sleep 1
  done
  if kill -0 "$pid" 2>/dev/null && [[ "$(ps -p "$pid" -o stat=)" != Z* ]]; then
    echo 'AVD did not shut down cleanly.'
    exit 1
  fi
  if ! grep -Fxq 'QEMU exit 0' "$RUNNER_TEMP/avd.log" || [[ -e "$incident" ]]; then
    echo 'Missing normal QEMU exit or detected an application incident during shutdown.'
    exit 1
  fi
fi
# Keep the real emulator PID for the liveness checks. A parent survives long enough to
# report signals from the host renderer, even if the Android guest is already unreachable.
pid_file="$RUNNER_TEMP/avd.pid"
: > "$pid_file"
nohup bash -c '
  file=$1
  shift
  emulator "$@" &
  child=$!
  echo "$child" > "$file"
  wait "$child"
  rc=$?
  echo "QEMU exit $rc"
  exit "$rc"
' _ "$pid_file" -avd ihomy_ci -port 5554 -accel on -gpu "$driver" -feature -Vulkan -no-window -no-snapshot \
  -no-boot-anim -no-audio -no-metrics -camera-back none -camera-front none -timezone Asia/Shanghai \
  -cores 2 -memory 3072 -netdelay none -netspeed full > "$RUNNER_TEMP/avd.log" 2>&1 </dev/null &
for _ in {1..50}; do
  if [[ -s "$pid_file" ]]; then break; fi
  sleep 0.1
done
emulator_pid="$(cat "$pid_file")"
[[ "$emulator_pid" =~ ^[1-9][0-9]+$ ]]
for _ in {1..75}; do
  kill -0 "$emulator_pid" 2>/dev/null || { tail -35 "$RUNNER_TEMP/avd.log"; exit 1; }
  if "${avd[@]}" get-state 2>/dev/null | grep -qx device; then break; fi
  sleep 2
done
"${avd[@]}" get-state | grep -qx device || { tail -35 "$RUNNER_TEMP/avd.log"; exit 1; }
# Keep only a sentinel for this package, even when a subsequent QEMU failure discards logcat.
nohup bash -c 'adb -s emulator-5554 logcat -b events -v raw -s am_anr am_crash | grep -Fqm1 "top.ihomy.app.reviews26" && touch "$1"' \
  _ "$incident" >/dev/null 2>&1 </dev/null &
python emulator_ready.py --recover-system
"${avd[@]}" shell 'input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; input keyevent KEYCODE_HOME'
"${avd[@]}" reverse --no-rebind tcp:19482 tcp:19482
"${avd[@]}" shell dumpsys webviewupdate | grep 'Current WebView package' || true
if [[ "$1" == start ]]; then
  "${avd[@]}" install -t "$RUNNER_TEMP/apk/app-debug.apk"
  "${avd[@]}" shell cmd package compile -m speed -f top.ihomy.app.reviews26
else
  "${avd[@]}" shell pm path top.ihomy.app.reviews26 | grep -q '^package:'
fi
