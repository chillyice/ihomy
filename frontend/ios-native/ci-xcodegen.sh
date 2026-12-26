#!/bin/bash
# Called by the two native GitHub Actions before any signing credentials are imported.
set -euo pipefail

version=2.49.1
digest=85a9fc411a8d0c1679093b9cd56f6cc4d6b360758eb8a0819cc730e10730f63b
directory="$(mktemp -d "${RUNNER_TEMP:?}/ihomy-xcodegen.XXXXXX")"
cd "$directory"
curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' \
    --retry 3 --connect-timeout 15 --max-time 120 \
    "https://github.com/yonaskolb/XcodeGen/releases/download/$version/xcodegen.zip" -o xcodegen.zip
printf '%s  xcodegen.zip\n' "$digest" | shasum -a 256 -c -
ditto -x -k xcodegen.zip .
test -x xcodegen/bin/xcodegen
xcodegen/bin/xcodegen version
printf '%s\n' "$directory/xcodegen/bin" >> "${GITHUB_PATH:?}"
