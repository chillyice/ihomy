#!/usr/bin/env bash
# Run after each device so a late timeout cannot discard a completed device's evidence.
set -euo pipefail
device="$1"
case "$device" in
  phone) id="$PHONE_ID" ;;
  tablet) id="$PAD_ID" ;;
  *) exit 2 ;;
esac
target="$RUNNER_TEMP/ihomy-layout-$device"
mkdir -p "$target"
# Xcode can shut the destination down on completion. Query the booted installed app only.
if ! container="$(xcrun simctl get_app_container "$id" top.ihomy.app data 2>/dev/null)"; then
  xcrun simctl bootstatus "$id" -b
  container="$(xcrun simctl get_app_container "$id" top.ihomy.app data)"
fi
shopt -s nullglob
for png in "$container"/Library/Caches/ihomy-layout-check/"$device"-*.png; do
  name="$(basename "$png")"
  [[ "$name" =~ ^(phone|tablet)-(dawn|dusk)-[a-zA-Z0-9-]+\.png$ ]] || exit 1
  cp "$png" "$target/"
done
images=("$target"/*.png)
if [[ ${#images[@]} -gt 0 ]]; then echo "found=true" >> "$GITHUB_OUTPUT"; fi
for mode in dawn dusk; do
  screenshots=("$target/$device-$mode-"*.png)
  echo "$device $mode: ${#screenshots[@]} screenshots"
  if [[ "${HOSTED_LAYOUT:-false}" == true ]]; then
    test "${#screenshots[@]}" -eq 61
    for page in games games-flash games-sudoku games-room tools-pdf tools-light-lab mindmap-edit bit-pouch-tools-json; do
      test -s "$target/$device-$mode-$page.png"
    done
    continue
  fi
  test "${#screenshots[@]}" -eq 104
  for page in login register join forgot reset privacy agreement home diary blog chat tools loan tools-color tools-unit settings plan book \
      health-detail book-loan library-reader cinema-item album-shared health-shared storage-callback app kada wallpaper bit-pouch-tools; do
    test -s "$target/$device-$mode-$page.png"
  done
done
