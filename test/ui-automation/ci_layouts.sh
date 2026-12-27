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
if [[ "$PAINT_COMPARE" == true ]]; then
  [[ "$TARGET" == android-phone-dawn || "$TARGET" == android-phone-dusk ]]
  python - "$out" "$MODES" <<'PY'
import os, sys, json, time, subprocess as sp
from pathlib import Path
from android_matrix import ReviewDevice
assert os.environ["GITHUB_ACTIONS"]=="true" and os.environ["RUNNER_ENVIRONMENT"]=="github-hosted"
web=Path("../../data/automation/web").resolve(strict=True)
page=web/"runway-52.html"
original=page.read_bytes()
script=web/"frame-css-probe.js"
assert not script.exists() and original.count(b"</head>")==1
hook=b"""<script>document.write('<script src="/frame-css-probe.js?t='+Date.now()+'"><\\/script>')</script>"""
device=ReviewDevice("adb","emulator-5554","top.ihomy.app.reviews26")
before=device.check(capture=True)
out, mode=Path(sys.argv[1]), sys.argv[2]
assert mode in ("phone-dawn", "phone-dusk")
layer="transform:translateZ(0)"
clip="overflow:hidden"
base="html,body{height:100%}html{overflow:hidden}body{overflow-y:auto}"
variants=[
 ("baseline","",""),
 ("frame",layer,""),
 ("stage","", "", layer+";overflow:hidden"),
 ("fullscreen","position:absolute;inset:0;transform:translateZ(0)", "", "position:relative;overflow:hidden"),
 ("shell","","body .shell{transform:translateZ(0)}"),
 ("root","","html{height:100%;background:#172522}body{min-height:100%;transform:translateZ(0)}"),
 ("body-scroll","",base),
 ("body-layer",layer,base),
 ("document-scroll","","html,body{height:100%;overflow:hidden}body .shell{height:100%;overflow-y:auto}"),
 ("document-layer",layer,"html,body{height:100%;overflow:hidden}body .shell{height:100%;overflow-y:auto}"),
 ("chart","","body .chart{isolation:auto;overflow:visible}"),
 ("no-fixed","","body .turn-card{position:static}"),
 ("fully-static","","body .turn-card{position:static}body .chart{isolation:auto;overflow:visible}"),
 ("no-overflow","","html,body{height:100%;overflow:hidden}"),
 ("max-containment",layer+";contain:paint;background:#172522",base+"body .shell{position:relative;isolation:isolate}","isolation:isolate;overflow:hidden;transform:translateZ(0)"),
 ("no-transform","","", "", ".rw-shell, .rw-shell *,.rw-shell .gs-body {transform:none!important;filter:none!important;animation:none!important;transition:none!important;backdrop-filter:none!important}"),
 ("no-round","","*{border-radius:0!important;box-shadow:none!important}"),
 ("backdrop","", "body .shell{background-color:#172522;contain:paint}"),
 ("roll-hardware","", "body .chart, body .turn-card{will-change: transform}"),
 ("neutral-check","","")
]
if mode.endswith("dusk"):
 variants=[variants[0],*reversed(variants[1:-1]),variants[-1]]
review=[]
try:
 page.write_bytes(original.replace(b"</head>",hook+b"</head>"))
 for idx,parts in enumerate(variants):
  name, frame, inside, stage, outside=(*parts, *([""]*(5-len(parts))))
  # Disposable runner fixture. Check layout on first navigation after a clean WebView start.
  js = """(() => {
  const [frame,inside,stage,outside]=%s;
  function style(doc, css){if(css){const s=doc.createElement('style');s.textContent=css;doc.head.appendChild(s)}}
  const iframe=window.frameElement;
  if(frame) iframe.style.cssText+=';'+frame;
  if(stage) iframe.parentElement.style.cssText+=';'+stage;
  style(document,inside);
  style(window.parent.document, outside);
  const marker=document.createElement('meta'); marker.name='css-probe';marker.content=%s;
  document.head.appendChild(marker);
  addEventListener('load',()=>{let t=window.parent.document.querySelector('.gs-title');if(t)t.dataset.probe=marker.content});
  })()"""%(json.dumps([frame,inside,stage,outside]),json.dumps(name))
  script.write_text(js,encoding='utf-8')
  print("FRAME",name,flush=True)
  device.prepare(mode,"warm",False)
  folder=out/(mode+"-"+name)
  folder.mkdir(exist_ok=True)
  _, failed=device.review(mode,"games-ludo","/games/ludo",None,folder)
  if failed:review.append(name)
  assert device.incidents()==before
finally:
 page.write_bytes(original)
 script.unlink(missing_ok=True)
print("FRAME results need review",review,flush=True)
sys.exit(1 if review else 0)
PY
  exit $?
fi

# Persist all findings. A missing page or a flagged route must never count as a successful run.
if [[ "$GROUPS_TO_CHECK" != "$hosted" ]]; then collect "$native" || status=1; fi
if [[ "$TARGET" == web* || "$GROUPS_TO_CHECK" == "$hosted" ]]; then
  collect standalone,embedded || status=1
  if [[ "$TARGET" == android-tablet-* ]]; then bash ci_avd.sh restart; fi
  collect game-pages || status=1
  if [[ "$TARGET" == android-tablet-* ]]; then bash ci_avd.sh restart; fi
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
