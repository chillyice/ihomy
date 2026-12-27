#!/usr/bin/env bash
# 在已编译的模拟器应用上执行检查。只对 XCTest 建连前的系统故障重启一次。
set -euo pipefail

mode="${1:?test mode required}"
id="${2:?simulator UDID required}"
extra=(CODE_SIGNING_ALLOWED=NO)
result=layout-test
case "$mode" in
  hosted)
    suite=IhomyTests/NativeLayoutTests/testHostedPagesInBothModes
    extra+=(IHOMY_API_BASE=http://127.0.0.1:19492/api)
    ;;
  phone) suite=IhomyTests ;;
  tablet) suite=IhomyTests/NativeLayoutTests ;;
  settings) suite=IhomyUITests; result=settings ;;
  *) echo "::error::Unsupported test mode"; exit 2 ;;
esac
run_tests() {
  xcodebuild -project IhomyNative.xcodeproj -scheme Ihomy \
    -destination "platform=iOS Simulator,id=$id" -derivedDataPath "$RUNNER_TEMP/ihomy-sim" \
    -parallel-testing-enabled NO "-only-testing:$suite" \
    -resultBundlePath "$RUNNER_TEMP/$result.xcresult" \
    test-without-building "${extra[@]}"
}

log="$RUNNER_TEMP/$result-first.log"
if ! run_tests 2>&1 | tee "$log"; then
  # 已执行的用例、断言和运行中崩溃都必须使本轮失败，不能靠重跑掩盖。
  if ! grep -Eq 'Timed out waiting for AX loaded notification|The test runner hung before establishing connection' "$log" ||
    grep -Eiq 'Test (Case|Suite) .* (started|passed|failed)|error: .*XCTAssert|Executed [1-9][0-9]* tests?|crashed|signal [0-9]+' "$log"; then
    exit 1
  fi
  if [[ -d "$RUNNER_TEMP/$result.xcresult" ]]; then
    mv "$RUNNER_TEMP/$result.xcresult" "$RUNNER_TEMP/$result-first.xcresult"
  fi
  echo "::warning::Simulator failed to connect before XCTest started. Rebooting the same device once."
  # Xcode can already have shut the simulator down after a connection timeout.
  if ! shutdown_log=$(xcrun simctl shutdown "$id" 2>&1); then
    printf '%s\n' "$shutdown_log"
    grep -Fq 'Unable to shutdown device in current state: Shutdown' <<< "$shutdown_log" || exit 1
  fi
  xcrun simctl bootstatus "$id" -b
  run_tests
fi
