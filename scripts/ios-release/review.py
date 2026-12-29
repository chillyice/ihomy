"""Read-only review evidence. No network, runtime settings or release authorization."""
import json
import plistlib
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
APP = ROOT / "frontend/ios-native/Ihomy"
SERVICE = ROOT / "backend/src/main/java/com/ihomy/service"
WEB = ROOT / "frontend/src"
DEST = APP / "Core/Routing/RouteDestination.swift"

# Keys cross-reference review.md. References locate evidence, never grant permission.
EVIDENCE = {
    "UGC": [(APP / "Features/Album/AlbumModels.swift", '"CIRCLE"'),
            (SERVICE / "StoreService.java", "blocked()")],
    "CHAT": [(SERVICE / "ChatService.java", "boolean canChat("),
             (APP / "Features/Chat/ChatComposerView.swift", 'WebModuleView(path: "/chat"'),
             (WEB / "composables/useWebRTC.js", "await navigator.mediaDevices.getUserMedia")],
    "AI": [(APP / "Features/Kitchen/KitchenMealsView.swift", 'WebModuleView(path: "/kitchen/meal"'),
           (WEB / "views/kitchen/Meal.vue", "await approve(t('aiConfirm'))"),
           (WEB / "views/kitchen/Meal.vue", "await aiApi.chat("),
           (APP / "Features/Chat/AssistantStore.swift", '"/ai/assistant/chat"'),
           (APP / "Features/Settings/SettingsFamilyAdminPanels.swift", "fallbackModelId:")],
    "HEALTH": [(APP / "Features/Health/AppleHealthSyncCard.swift", "HKHealthStore"),
               (SERVICE / "HealthShareService.java", "reproductiveConsent(userId)")],
    "MEDIA": [(APP / "Features/Library/LibraryModels.swift", '"PUBLIC"'),
              (APP / "Features/Cinema/CinemaModels.swift", '"PUBLIC"'),
              (DEST, "MusicHomeView()")],
    "TOUCH": [(APP / "App/IhomyApp.swift", "TouchLink.code("),
              (APP / "Core/Web/WebModuleView.swift", 'current.path == "/touch"'),
              (APP / "Core/Web/TouchTagReader.swift", "tag.writeNDEF("),
              (SERVICE / "TouchService.java", "catalog.entries(v, refs, false)"),
              (WEB / "views/touch/TouchOpen.vue", "touchApi.open(")],
    "GAMES": [(DEST, "GamesHomeView()"),
              (DEST, 'WebModuleView(path: "/games/homestead"'),
              (APP / "Core/Web/WebModuleView.swift", "message.frameInfo.isMainFrame"),
              (WEB / "views/games/GamePlayer.vue", "game.fileUrl"),
              (SERVICE / "GameInfoService.java", "fileService.uploadGame("),
              (SERVICE / "GameInfoService.java", "g.setType(GameConst.TYPE_LINK)")],
    "OTHER": [(APP / "Features/Standalone/AppDownloadView.swift", "androidToggle(palette:")],
}

# Router patterns, not a game count. Dynamic IDs and externally supplied URLs need manual review.
EXPECTED = set("""
/tools/ai-playground /tools/flash /tools/gba /games
/games/play/:id /games/web/:id /games/embed/:slug /games/petlink /games/sudoku
/games/embermoon /games/arrow-escape /games/huarong /games/2048 /games/minesweeper
/games/cards/:game? /games/solitaire /games/spider /games/tetris /games/snake /games/homestead
/games/pool /games/chinese-checkers /games/gomoku /games/eight-ball /games/mahjong
/games/mahjong3d /games/ludo /games/doudizhu /games/guandan /games/baohuang /games/gouji
/games/snake/match/:id /games/match/:id /games/room/:id
""".split())


def read(path):
    return path.read_text(encoding="utf-8-sig")


def paths(source):
    return set(re.findall(r"""\bpath\s*:\s*['"](/(?:games(?:/[^'"]*)?|tools/(?:ai-[^'"]*|gba|flash)))['"]""", source))


def ai_routes(app):
    result = set()
    for path in app.rglob("*.swift"):
        for endpoint in re.findall(r'"(/ai/[\w/-]+)', read(path)):
            result.add((path.relative_to(app).as_posix(), endpoint))
    return result


# Track composed paths as well as /ai/... literals. Adding a call under the
# same base or changing its method must trigger review, even in a known file.
WORKSPACE_CALLS = [
    "delete /ai/workspace/threads/{}",
    "get /ai/workspace/runs/{}",
    "get /ai/workspace/threads",
    "get /ai/workspace/threads/{}",
    "get /ai/workspace/threads/{}/pictures/{}",
    "post /ai/workspace/runs",
    "post /ai/workspace/runs/{}/stop",
    "post /ai/workspace/threads/{}/title",
    "upload /ai/transcribe",
    "upload /ai/workspace/csv",
    "upload /ai/workspace/runs/picture",
]


def workspace_calls(source):
    calls = []
    for method, argument in re.findall(r"env\s*\.\s*api\s*\.\s*(\w+)\s*\(\s*([^,\n]*)", source):
        argument = re.sub(r'\\\([\w.]+\)', '{}', argument)
        match = re.fullmatch(r'(base\s*\+\s*)?"([^"]+)"(\s*\+\s*\w+)?\s*\)?\s*\}?\s*', argument)
        if not match:
            calls.append(method + " <unresolved>")
            continue
        path = ("/ai/workspace" if match[1] else "") + match[2] + ("{}" if match[3] else "")
        calls.append(method + " " + path)
    return sorted(calls)


def compare(actual, expected):
    return sorted(actual - expected), sorted(expected - actual)


def main():
    changes = []
    for group, items in EVIDENCE.items():
        for path, anchor in items:
            lines = read(path).splitlines()
            number = next((i for i, line in enumerate(lines, 1) if anchor in line), None)
            label = f"{group} {path.relative_to(ROOT).as_posix()}"
            if number is None:
                changes.append(f"Recheck {label}")
            else:
                print(f"{label}:{number}")
    web = paths(read(WEB / "router/index.js"))
    ai = ai_routes(APP)
    native = 'case "ai-playground":' in read(DEST)
    baseline = json.loads(read(HERE / "review-ai.json"))
    expected = {(path, endpoint) for path, endpoints in baseline.items() for endpoint in endpoints}
    if not native:
        expected = {item for item in expected if item[0] != "Features/Tools/AiWorkspaceView.swift"}
    workspace = APP / "Features/Tools/AiWorkspaceView.swift"
    if native and workspace.is_file():
        source = read(workspace)
        if 'private let base = "/ai/workspace"' not in source or workspace_calls(source) != WORKSPACE_CALLS:
            changes.append("Recheck AI workspace request methods and paths")
    if native != workspace.is_file():
        changes.append("Recheck AI workspace routing and target membership")
    for title, actual, known in [("Web", web, EXPECTED), ("AI", ai, expected)]:
        added, removed = compare(actual, known)
        print(f"{title} references: {len(actual)}")
        if added or removed:
            changes.append(f"{title} added={added} removed={removed}")
    entitlements = plistlib.loads((APP / "Resources/Ihomy.entitlements").read_bytes())
    domains = entitlements.get("com.apple.developer.associated-domains", [])
    print("applinks declared in source:", any(d.startswith("applinks:") for d in domains))
    print("AI playground native case:", native)
    print("Manual review pending. This inventory never certifies compliance.")
    for change in changes:
        print(change)
    return int(bool(changes))


if __name__ == "__main__":
    sys.exit(main())
