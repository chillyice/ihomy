#!/usr/bin/env bash
# 从任意目录执行 bash frontend/ios-native/verify.sh。只做本地验证，不签名、不上传。
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"

fail() { printf '%s\n' "$*" >&2; exit 1; }
[[ "$(uname -s)" == Darwin ]] || fail "请在安装 Xcode 26 和 iOS 模拟器的 Mac 上运行。"
for tool in xcodegen xcodebuild xcrun; do
  command -v "$tool" >/dev/null || fail "找不到 $tool，请安装或检查 PATH。"
done
xcodebuild -version
sdk="$(xcrun --sdk iphoneos --show-sdk-version)"
[[ "$sdk" == *.* && "${sdk%%.*}" -ge 26 ]] || fail "需要 iOS 26 或更高版本 SDK，当前 $sdk。"
expected="$(tr -d '\r\n' < ../../VERSION)"
actual="$(sed -n 's/^MARKETING_VERSION = //p' Config/App.xcconfig | tr -d '\r\n')"
[[ "${expected#V}" == "$actual" ]] || fail "仓库版本 $expected 与 MARKETING_VERSION $actual 不一致。"

# 优先使用已启动的 iPhone，其他情况取第一个可用的 iPhone。也可以指定 UDID。
device="${IHOMY_SIMULATOR_UDID:-}"
if [[ -z "$device" ]]; then
  device="$(xcrun simctl list devices available | awk -F '[()]' '
    /^-- / { ios = ($0 ~ /^-- iOS / && substr($0, 8) + 0 >= 17) }
    ios && /iPhone/ {
      for (i = 2; i < NF; i++) {
        if (length($i) == 36 && $i ~ /^[0-9a-fA-F-]+$/) {
          if (!first) first = $i
          if (/Booted/) running = $i
        }
      }
    }
    END { print running ? running : first }')"
fi
[[ -n "$device" ]] || fail "没有可用的 iOS 17+ iPhone 模拟器，请在 Xcode 中安装运行时并创建设备。"
derived="${IHOMY_DERIVED_DATA:-$HOME/Library/Developer/Xcode/DerivedData/IhomyNative-Verify}"
case "$*" in
  "") xcodegen generate ;;
  --with-watch)
    xcrun --sdk watchos --show-sdk-version
    xcodegen generate --spec project-watch.yml
    ;;
  *) fail "用法 bash verify.sh [--with-watch]" ;;
esac
common=(-project IhomyNative.xcodeproj -scheme Ihomy -derivedDataPath "$derived" CODE_SIGNING_ALLOWED=NO)
printf '运行模拟器单元测试 %s\n' "$device"
# 避免测试宿主启动时连接线上 API。
xcodebuild "${common[@]}" -configuration Debug -destination "platform=iOS Simulator,id=$device" \
  'IHOMY_API_BASE=https://127.0.0.1:1/api' test
printf '编译真机 Release 及两个扩展\n'
xcodebuild "${common[@]}" -configuration Release -destination 'generic/platform=iOS' build
app="$derived/Build/Products/Release-iphoneos/Ihomy.app"
[[ -f "$app/Ihomy" ]] || fail "未找到主程序 $app/Ihomy"
for extension in IhomyWidgets IhomyShare; do
  [[ -f "$app/PlugIns/$extension.appex/$extension" ]] || fail "主程序中没有嵌入扩展 $extension。"
done
if [[ "$*" == --with-watch ]]; then
  watch="$app/Watch/IhomyWatch.app"
  [[ -f "$watch/IhomyWatch" ]] || fail "手机未嵌入手表应用。"
  [[ -f "$watch/PlugIns/IhomyWatchGlance.appex/IhomyWatchGlance" ]] || fail "手表未嵌入表盘组件。"
  printf '已检查手表应用与表盘组件。\n'
fi
printf '单元测试与无签名编译通过，已检查主程序和两个扩展。产物位于 %s\n' "$app"
