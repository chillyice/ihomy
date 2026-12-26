#!/usr/bin/env bash
# Called only from the Android Native workflow. Use separate jobs so the browser, AVDs and
# build tools never compete for the same host's memory during capture.
set -euo pipefail
[[ "$GITHUB_ACTIONS" == true && "$RUNNER_ENVIRONMENT" == github-hosted ]]
cd test/ui-automation
out="$RUNNER_TEMP/pages"
mkdir -p "$out"
status=0
case "$TARGET" in
  web) runner=(python web_matrix.py) ;;
  android-phone|android-tablet) runner=(python android_matrix.py --package top.ihomy.app.reviews26) ;;
  *) exit 2 ;;
esac
collect() {
  "${runner[@]}" --modes "$MODES" --output "$out" --resume --pages "$@"
}
if [[ "$TARGET" == web ]]; then
  collect auth || status=1
else
  collect auth --password-probe || {
    status=1
    # Keep visual evidence even if the interaction itself failed. Preserve the failure status.
    collect auth || status=1
  }
  python ci_android_login.py
fi

# Persist all findings. A missing page or a flagged route must never count as a successful run.
collect primary,family,content,toolkit,panels,more || status=1
collect standalone,embedded,game-pages,matches,players,links || status=1
python - "$out" <<'PY'
import json, os, sys
from pathlib import Path
from android_matrix import PAGES

output = Path(sys.argv[1])
expected = {name for group in PAGES.values() for name in group}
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
        if os.environ["TARGET"] != "web" and name in {"login", "register"} and not row["passwordProbe"]:
            flagged.append(mode + "/" + name + " (password)")
print("Missing", len(missing), missing[:10], "review", len(flagged), flagged[:10])
if missing or flagged:
    sys.exit(1)
PY
exit "$status"
