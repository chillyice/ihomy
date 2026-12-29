#!/usr/bin/env bash
# Called only from the Android Native workflow. Use separate jobs so the browser, AVDs and
# build tools never compete for the same host's memory during capture.
set -euo pipefail
[[ "$GITHUB_ACTIONS" == true && "$RUNNER_ENVIRONMENT" == github-hosted ]]
cd test/ui-automation
out="$RUNNER_TEMP/pages"
mkdir -p "$out"
status=0
native="primary,family,content,toolkit,panels,more"
hosted="standalone,embedded,game-pages,matches,players,links"
android=(python android_matrix.py --package top.ihomy.app.reviews26)
case "$TARGET" in
  web) runner=(python web_matrix.py); export GROUPS_TO_CHECK="auth,$native,$hosted" ;;
  web-desktop)
    runner=(python web_matrix.py)
    export GROUPS_TO_CHECK="auth,$native,$hosted" MODES="desktop-dawn,desktop-dusk" ;;
  web-iphone|web-ipad|web-mac)
    runner=(python web_matrix.py --engine webkit)
    profile="${TARGET#web-}"
    export GROUPS_TO_CHECK="auth,$native,$hosted" MODES="$profile-dawn,$profile-dusk" ;;
  android-phone|android-tablet)
    runner=("${android[@]}" --editor-probe)
    export GROUPS_TO_CHECK="auth,$native" ;;
  android-phone-dawn|android-phone-dusk|android-tablet-dawn|android-tablet-dusk)
    runner=("${android[@]}")
    export GROUPS_TO_CHECK="$hosted" MODES="${TARGET#android-}" ;;
  *) exit 2 ;;
esac
[[ -n "$MODES" ]]
recoveries=0
collect() {
  local rc
  while true; do
    if "${runner[@]}" --modes "$MODES" --output "$out" --resume --pages "$@"; then return 0; else rc=$?; fi
    if [[ "$TARGET" != android-* || "$GROUPS_TO_CHECK" != "$hosted" || "$rc" != 86 || "$recoveries" -ge 3 ]]; then
      return "$rc"
    fi
    recoveries=$((recoveries + 1))
    RECOVERY="$recoveries" bash ci_avd.sh recover || return "$rc"
  done
}
if [[ "$TARGET" == web* ]]; then
  collect auth || status=1
elif [[ "$GROUPS_TO_CHECK" != "$hosted" ]]; then
  collect auth --password-probe || {
    status=1
    # Keep visual evidence even if the interaction itself failed. Preserve the failure status.
    collect auth || status=1
  }
fi
if [[ "$TARGET" != web* ]]; then python ci_android_login.py; fi

# Persist all findings. A missing page or a flagged route must never count as a successful run.
if [[ "$GROUPS_TO_CHECK" != "$hosted" ]]; then collect "$native" || status=1; fi
if [[ "$TARGET" == web* || "$GROUPS_TO_CHECK" == "$hosted" ]]; then
  # 手机和平板都在大批 WebView 页面之间释放模拟器资源，重启前仍检查崩溃和 ANR。
  collect standalone,embedded || status=1
  if [[ "$TARGET" == android-* ]]; then bash ci_avd.sh restart; fi
  collect game-pages || status=1
  if [[ "$TARGET" == android-* ]]; then bash ci_avd.sh restart; fi
  collect matches,players,links || status=1
fi
if [[ "$TARGET" == web ]]; then python check_pwa.py || status=1; fi
if [[ "$TARGET" == web* ]]; then
  engine=chromium
  if [[ "$TARGET" == web-iphone || "$TARGET" == web-ipad || "$TARGET" == web-mac ]]; then engine=webkit; fi
  python editor_flows.py --modes "$MODES" --engine "$engine" || status=1
fi
[[ ! -e "$RUNNER_TEMP/ihomy-app-incident" ]] || { echo "An app incident was detected"; exit 1; }
python - "$out" <<'PY'
import json, os, sys
from pathlib import Path
from android_matrix import PAGES, select

output = Path(sys.argv[1])
expected = set(select(os.environ["GROUPS_TO_CHECK"]))
if os.environ["TARGET"].startswith("web"):
    assert expected == {name for group in PAGES.values() for name in group}
    assert len(expected) >= 165
elif os.environ["TARGET"] in ("android-phone", "android-tablet"):
    assert len(expected) >= 98 and set(PAGES["auth"]) <= expected
else:
    assert len(expected) >= 67 and set(PAGES["game-pages"]) <= expected
missing, flagged = [], []
for mode in os.environ["MODES"].split(","):
    directory = output / mode
    for name in sorted(expected):
        report = directory / (name + ".json")
        image = directory / (name + ".png")
        if not report.is_file() or (name != "vault" and not image.is_file()):
            missing.append(mode + "/" + name)
            continue
        row = json.loads(report.read_text(encoding="utf-8"))
        assert row["page"] == name and row["mode"] == mode
        if name == "vault":
            assert not image.exists() and row["protected"]
        if row["flags"]:
            flagged.append(mode + "/" + name)
        if os.environ["TARGET"].startswith("android-") and name in {"login", "register"} and not row["passwordProbe"]:
            flagged.append(mode + "/" + name + " (password)")
print("Missing", len(missing), missing[:10], "review", len(flagged), flagged[:10])
if missing or flagged:
    sys.exit(1)
PY
exit "$status"
