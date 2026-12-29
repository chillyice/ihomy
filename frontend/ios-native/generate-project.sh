#!/usr/bin/env bash
# 从同一个入口选择手机工程或含手表的工程。只生成 Xcode 项目，不签名、不连接开发者后台。
set -euo pipefail
cd "$(dirname "$0")"

require_sdk() {
  local platform="$1" sdk
  sdk="$(xcrun --sdk "$platform" --show-sdk-version)"
  if [[ ! "$sdk" =~ ^[0-9]+\.[0-9]+(\.[0-9]+)?$ || "${sdk%%.*}" -lt 26 ]]; then
    printf '需要 %s 26 或更高版本 SDK，当前 %s。\n' "$platform" "$sdk" >&2
    exit 1
  fi
}
require_sdk iphoneos
if [[ $# == 0 ]]; then
  xcodegen generate
elif [[ $# == 1 && "$1" == "--with-watch" ]]; then
  require_sdk watchos
  xcodegen generate --spec project-watch.yml
else
  printf '用法 bash generate-project.sh [--with-watch]\n' >&2
  exit 1
fi
