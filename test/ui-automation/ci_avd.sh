#!/usr/bin/env bash
# Only the disposable API 34 AVD created by android-native-check.yml. Never clear userdata.
set -euo pipefail
[[ "$GITHUB_ACTIONS" == true && "$RUNNER_ENVIRONMENT" == github-hosted ]]
[[ "$#" == 1 && ( "$1" == start || "$1" == restart ) ]]
cd "$(dirname "$0")"
export ANDROID_USER_HOME="$HOME/.android"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME
ANDROID_AVD_HOME="$(cat "$RUNNER_TEMP/ihomy-avd-home")"
export PATH="$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH"
test -s "$ANDROID_AVD_HOME/ihomy_ci.ini"
avd=(adb -s emulator-5554)
if [[ "$1" == restart ]]; then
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
  for _ in {1..45}; do
    if ! kill -0 "$pid" 2>/dev/null || [[ "$(ps -p "$pid" -o stat=)" == Z* ]]; then break; fi
    sleep 1
  done
  if kill -0 "$pid" 2>/dev/null && [[ "$(ps -p "$pid" -o stat=)" != Z* ]]; then
    echo 'AVD did not shut down cleanly.'
    exit 1
  fi
fi
nohup emulator -avd ihomy_ci -port 5554 -accel on -gpu swiftshader -feature -Vulkan -no-window -no-snapshot \
  -no-boot-anim -no-audio -no-metrics -camera-back none -camera-front none -timezone Asia/Shanghai \
  -cores 2 -memory 3072 -netdelay none -netspeed full > "$RUNNER_TEMP/avd.log" 2>&1 </dev/null &
emulator_pid=$!
echo "$emulator_pid" > "$RUNNER_TEMP/avd.pid"
for _ in {1..75}; do
  kill -0 "$emulator_pid" 2>/dev/null || { tail -35 "$RUNNER_TEMP/avd.log"; exit 1; }
  if "${avd[@]}" get-state 2>/dev/null | grep -qx device; then break; fi
  sleep 2
done
"${avd[@]}" get-state | grep -qx device || { tail -35 "$RUNNER_TEMP/avd.log"; exit 1; }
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
