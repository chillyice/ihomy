"""按与 Android 相同的页面清单、逻辑尺寸和配色采集 Web 基准。只允许本机虚构实例。"""
import argparse
from collections import Counter
import json
from pathlib import Path
import time
from urllib.parse import urlsplit
from matrix_fixture import DEFAULT_INSTANCE, instance_origin, owner_session

from android_matrix import MODES, PAGES, PROFILES, select
from board_pixels import bubble_screenshot_ok, huarong_screenshot_ok

REDIRECTS = {
    "/privacy": "/login", "/anniversary": "/plan", "/reminder": "/plan", "/tree": "/member",
    "/cascade": "/album", "/games/pool": "/games/eight-ball", "/games/solitaire": "/games/cards/klondike",
    "/games/spider": "/games/cards/spider", "/tools/bit-pouch": "/bit-pouch/tools",
    "/bit-pouch/tools/json": "/bit-pouch/tools/format", "/bit-pouch/tools/markup": "/bit-pouch/tools/format",
    "/bit-pouch/tools/time": "/bit-pouch/tools/timestamp", "/bit-pouch/tools/markdown": "/bit-pouch/tools",
}
for code in ("json", "codec", "base", "packet", "subnet", "hash", "generator", "time", "regex", "text", "ops", "jwt"):
    REDIRECTS["/tools/" + code] = "/bit-pouch/tools/" + code


def destination(path):
    route = urlsplit(path).path
    for _ in range(2):
        route = REDIRECTS.get(route, route)
    return route


# 与 CI 的 SwiftUI 窗口使用同一逻辑宽高，桌面为无触控的常见笔电尺寸。
APPLE_PROFILES = {"iphone": (402, 874), "ipad": (1032, 1376), "mac": (1440, 900)}
APPLE_MODES = tuple(key + "-" + shade for key in APPLE_PROFILES for shade in ("dawn", "dusk"))
DESKTOP_MODES = ("desktop-dawn", "desktop-dusk")


def viewport(form):
    if form in APPLE_PROFILES or form == "desktop":
        width, height = APPLE_PROFILES["mac" if form == "desktop" else form]
        return {"width": width, "height": height}
    width, height, dpi = PROFILES[form]
    return {"width": round(width * 160 / dpi), "height": round(height * 160 / dpi)}


def open_browser_context(browser, base, mode, theme, session, *, view=None):
    form, shade = mode.split("-")
    view = view or viewport(form)
    user_agent = ("Mozilla/5.0 (Linux; Android 14; " + ("Pixel 5" if form == "phone" else "Pixel Tablet")
                  + ") AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 "
                  + ("Mobile " if form == "phone" else "") + "Safari/537.36")
    if form in APPLE_PROFILES:
        device = ("iPhone; CPU iPhone OS 26_0 like Mac OS X" if form == "iphone"
                  else "Macintosh; Intel Mac OS X 10_15_7")
        user_agent = (f"Mozilla/5.0 ({device}) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 "
                      + ("Mobile/15E148 " if form == "iphone" else "") + "Safari/605.1.15")
    if form == "desktop":
        user_agent = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                      "(KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36")
    touch = form not in ("desktop", "mac")
    prefs = {
        "ihomy:morning:v1": json.dumps({"enabled": False}),
        # test 模式额外开放手机光影。这里与正式 Web、安卓采集保持一致，单独在光影实验室验效果。
        "ihomy:effects": json.dumps({"effectsEnabled": form not in ("phone", "iphone")}),
        "ihomy-theme": json.dumps({"mode": shade, "theme": theme, "autoMode": False}),
        "ihomy:wallpaper:theme:v1": json.dumps({"mode": shade, "theme": theme, "autoMode": False}), **session,
    }
    origin = {"origin": base, "localStorage": [{"name": k, "value": v} for k, v in prefs.items()]}
    ctx = browser.new_context(viewport=view, screen=view, user_agent=user_agent,
                              is_mobile=touch, has_touch=touch,
                              locale="zh-CN", timezone_id="Asia/Shanghai", device_scale_factor=1,
                              color_scheme="dark" if shade == "dusk" else "light", storage_state={"cookies": [], "origins": [origin]},
                              service_workers="block", accept_downloads=False)
    # WebKit 无头环境将触屏报告成一个触点。桌面 UA 的 iPadOS 需要真实的多点触控特征。
    if form == "ipad":
        ctx.add_init_script("if(navigator.maxTouchPoints<2)Object.defineProperty(navigator,'maxTouchPoints',{get:()=>5})")
    # 登录由 urllib 完成，浏览器要拿到与 AuthCookie.attach 一致的文件访问凭据。
    # 只允许当前回环实例，匿名批次不写。图片请求本身没有 Bearer 头。
    if session.get("token"):
        if urlsplit(base).hostname != "127.0.0.1":
            raise ValueError("仅允许本地测试实例")
        ctx.add_cookies([{"name": "ihomy_at", "url": base + "/", "value": session["token"],
                          "httpOnly": True, "secure": False, "sameSite": "Lax"}])
    ctx.route("**/*", lambda route: route.continue_()
              if route.request.url.startswith((base + "/", "data:", "blob:")) else route.abort())
    # 外观设置的多个锚点都可能露出壁纸卡片。截图不需要创建长期令牌。
    ctx.route(base + "/api/auth/wallpaper-token", lambda route: route.fulfill(
        json={"code": 0, "data": {"refreshToken": "layout-example"}}))
    ctx.route_web_socket("**/*", lambda ws: ws.connect_to_server()
                         if ws.url.startswith("ws" + base[4:] + "/") else ws.close())
    return ctx


def response_kind(response):
    # 记录固定类别，禁止写入真实地址、签名参数、文件名、房间号或响应正文。
    path = urlsplit(response.url).path
    group = path.split("/", 3)[2] if path.startswith("/api/") else ""
    if group in {"photo", "album", "recycle", "store", "auth", "storage", "home", "health", "schedule",
                 "family", "member", "item", "chat", "game", "notice", "notification", "public", "weather"}:
        return "api/" + group
    if path.startswith("/api/"):
        return "api/other"
    if path.startswith("/files/"):
        return "files"
    return "assets" if path.startswith("/assets/") else "page"


def error_group(error):
    # 异常名、消息和堆栈都可能带用户文本，报告只允许固定分类。
    category = getattr(error, "name", None)
    if category not in ("ReferenceError", "TypeError", "SyntaxError", "RangeError", "SecurityError",
                        "NotAllowedError", "NotSupportedError", "AbortError", "QuotaExceededError", "Unhandled Promise Rejection"):
        category = "Error"
    message = str(getattr(error, "message", ""))
    for feature in ("ResizeObserver", "MediaRecorder", "wakeLock", "WebGL", "WebAssembly", "AudioContext", "currentCtx", "indexedDB"):
        if feature in message:
            return category + "/" + feature
    return category


# 不写出正文、用户输入、网址参数、控制台文本、响应内容或任何凭证。
METRICS = """() => {
    const doc = document.documentElement, root = document.getElementById("app")
    const style = getComputedStyle(doc)
  const dialogReady = (() => {
    if (location.pathname === '/games/sudoku') {
      const dialog = document.querySelector('.el-dialog.gs-setup');
      const body = dialog?.querySelector('.el-dialog__body');
      if (!body || body.offsetHeight < 60 || !dialog.querySelector('button.el-button--primary')?.offsetWidth) return false;
      for (let el = dialog; el; el = el.parentElement) {
        const style = getComputedStyle(el);
        if (style.visibility !== 'visible' || Number(style.opacity) < 0.99) return false;
      }
    }
    return true
  })()
    const variables = ['--color-bg', '--color-bg-2', '--color-card', '--color-card-2',
        '--color-text', '--color-text-secondary', '--color-text-tertiary', '--color-border', '--color-line',
        '--color-brand', '--color-brand-text', '--color-danger', '--color-warning', '--color-green',
        '--color-income', '--color-expense', '--leaf-accent', '--leaf-ink', '--leaf-wash']
    return {
        width: innerWidth, height: innerHeight, scrollWidth: doc.scrollWidth,
        dark: doc.classList.contains('dark'), painted: !!root?.innerText.trim() || !!root?.querySelector('canvas, video'),
        palette: Object.fromEntries(variables.map(k => [k, style.getPropertyValue(k).trim()])),
        unavailable: !!root?.querySelector('.route-unavailable, :scope > button:only-child'),
        blocked: !!document.querySelector('.agreement-dialog[open] .actions'),
        busy: !dialogReady || Array.from(document.querySelectorAll('.el-loading-mask, [aria-busy="true"]')).some(el => el.offsetHeight > 0),
    }
}"""


# 不能将启动壳、场景骨架或嵌入窗口的登录提示视为已加载。
def card_entry(shell, zh, en):
    return f"""() => {{
        const title = document.querySelector('.gs-head .gs-title');
        const start = document.querySelector('.{shell}-shell .fight-overlay-actions button.el-button--primary');
        return title?.offsetWidth > 0 && ['{zh}', '{en}'].includes(title.textContent.trim()) &&
            start?.offsetWidth > 0 && !start.disabled;
    }}"""


CONTENT_PROBES = {
    # 虚构家庭每层一间房，家具位于房间内部。测量实际 SVG 布局，避免工具栏先出现就算通过。
    "item": """() => {
      const svg = document.querySelector('.fp-canvas svg.fp-svg')
      const room = svg?.querySelector('polygon.fp-room')?.getBoundingClientRect()
      if (!room || svg.matches('[class*="fp-floor-"]') || !svg.querySelector('.fp-room-label')) return false
      const box = svg.getBoundingClientRect()
      // 默认标尺要完整露出。窄屏和横屏由标尺边距限制，较大画布由 85% 上限限制。
      const margin = Math.min(32, box.width / 9, box.height / 6)
      const dx = Math.min(.85 * box.width, box.width - 2 * margin) - room.width
      const dy = Math.min(.85 * box.height, box.height - 2 * margin) - room.height
      return box.width > 100 && box.height > 100 && Math.abs(Math.min(dx, dy)) < 2
        && Math.abs(room.left + room.width / 2 - box.left - box.width / 2) < 2
        && Math.abs(room.top + room.height / 2 - box.top - box.height / 2) < 2
    }""",
    "cascade": """() => [...document.querySelectorAll('.pc-overlay .leaf-card img')].some(image => {
        if (!image.complete || image.naturalWidth < 1) return false;
        const r = image.getBoundingClientRect();
        const cx = r.left + r.width / 2, cy = r.top + r.height / 2;
        return r.width > 60 && r.height > 32 && cx > 0 && cx < innerWidth && cy > 60 && cy < innerHeight &&
            document.elementFromPoint(cx, cy)?.closest('.leaf-card') === image.closest('.leaf-card');
    })""",
    "games-eight-ball": """() => {
      const canvas = document.querySelector('.pool-table canvas.pool-surface');
      return canvas?.width >= 120 && canvas.height >= 120 && canvas.offsetWidth >= 120 && canvas.offsetHeight >= 120 &&
        document.querySelector('.pool-table canvas.pool-cloth')?.width >= 120;
    }""",
    "games-chinese-checkers": """() => {
      const board = document.querySelector('.cc-board');
      return board?.offsetWidth >= 120 && board.offsetHeight >= 120 && board.querySelector('svg.cc-drawing') &&
        board.querySelectorAll('button.cc-cell').length === 121 && board.querySelector('.cc-cell')?.offsetWidth > 0;
    }""",
    "games-gomoku": """() => {
      const board = document.querySelector('.gm-board');
      return board?.offsetWidth >= 120 && board.offsetHeight >= 120 &&
        board.querySelectorAll('button.gm-point').length === 225 && board.querySelector('.gm-point')?.offsetWidth > 0;
    }""",
    "games-mahjong3d": """() => {
      const cover = document.querySelector('.m3-shell .m3-cover')
      const start = cover?.querySelector('button.m3-start')
      return !document.querySelector('.m3-stage canvas') && start?.offsetWidth > 40 && !start.disabled &&
        cover.querySelector('button.rules-option[aria-checked="true"]')?.offsetWidth > 0
    }""",
    "games-mahjong": """() => {
      const cover = document.querySelector('.mj-shell .cover');
      const start = cover?.querySelector('button.start-btn');
      return start?.offsetWidth > 0 && !start.disabled &&
        cover.querySelector('button.rules-option[aria-checked="true"]')?.offsetWidth > 0;
    }""",
    "wallpaper": """() => {
        const clock = document.querySelector('.wp-ambient .wp-time');
        const photo = document.querySelector('.wpw-photos .wp-viewport img');
        const widgets = [...document.querySelectorAll('.wpw-photos, .wpw-task, .wpw-anni')];
        if (!clock || !/^[0-9]{2}:[0-9]{2}$/.test(clock.textContent.trim()) ||
            !photo?.complete || !photo.naturalWidth || !photo.offsetWidth || widgets.length !== 3 ||
            !document.querySelector('.wpw-task .wpw-row')?.offsetWidth ||
            !document.querySelector('.wpw-anni .wpw-row')?.offsetWidth) return false;
        const range = document.createRange();
        range.selectNodeContents(clock);
        const time = range.getBoundingClientRect();
        const cards = widgets.map(w => w.getBoundingClientRect());
        return time.width > 40 && time.height > 20 && cards.every((b, i) =>
            b.width > 40 && b.height > 32 && b.left >= -1 && b.right <= innerWidth + 1 &&
            b.top >= -1 && b.bottom <= innerHeight + 1 &&
            [time, ...cards.slice(0, i)].every(a => a.left >= b.right || b.left >= a.right ||
                a.top >= b.bottom || b.top >= a.bottom));
    }""",
    "games-guandan": card_entry("gu", "掼蛋", "Guandan"),
    "games-baohuang": card_entry("bh", "保皇", "Bao Huang"),
    "games-gouji": card_entry("gj", "够级", "Gou Ji"),
    "tools-color": """() => {
        const sample = document.querySelector('.tb-left .color-swatch');
        const panes = [...document.querySelectorAll('.color-grid .color-pane')];
        if (!sample || !sample.offsetWidth || panes.length !== 2 || document.querySelector('.sun-light-layer')) return false;
        const [left, right] = panes.map(e => e.getBoundingClientRect());
        const wide = matchMedia('(min-width: 901px)').matches;
        return getComputedStyle(sample).backgroundColor === 'rgb(79, 140, 255)' &&
            (wide ? Math.abs(left.top - right.top) < 2 && left.right <= right.left : left.bottom <= right.top);
    }""",
    "tools-mindmap": """() => {
        const title = document.querySelector('.mm-card .mm-card-title');
        return title?.offsetWidth > 0 && !!title.textContent.trim();
    }""",
    "mindmap-edit": """() => {
        const svg = document.querySelector('.mm-canvas:not([inert]) svg');
        const box = svg?.getBoundingClientRect();
        const nodes = [...(svg?.querySelectorAll('.smm-node') ?? [])];
        return document.querySelector('.mm-title-text')?.offsetWidth > 0 && box?.height >= 80 &&
            nodes.length >= 2 && nodes.every(n => {
                const b = n.getBoundingClientRect();
                return b.width > 0 && b.height > 0 && b.left >= box.left - 1 && b.right <= box.right + 1 &&
                    b.top >= box.top - 1 && b.bottom <= box.bottom + 1;
            });
    }""",
    "tools-light-lab": """() => {
        const canvas = document.querySelector('.light-lab-canvas canvas');
        const panel = document.querySelector('.light-lab .hud');
        for (const selector of ['.hud-back', '.hud-seg button:last-child']) {
            const button = panel?.querySelector(selector);
            const box = button?.getBoundingClientRect();
            if (!box?.width || !button.contains(document.elementFromPoint(box.x + box.width / 2, box.y + box.height / 2))) return false;
        }
        return canvas?.width >= 120 && canvas.height >= 120 && canvas.clientHeight >= 120 &&
            canvas.getContext('webgl2')?.isContextLost() === false &&
            document.querySelector('.light-lab .hud-title')?.offsetWidth > 0;
    }""",
    "games-ludo": """() => {
        const doc = document.querySelector('.runway-table')?.contentDocument;
        return doc?.location.pathname === '/runway-52.html' && doc.getElementById('chart')?.offsetWidth > 100 &&
            doc.getElementById('roll')?.offsetWidth > 0 && doc.querySelectorAll('#chart svg > *').length > 0;
    }""",
    "games-embed-space-cadet": """() => {
        const doc = document.querySelector('.wg-frame')?.contentDocument;
        if (document.querySelector('.wg-cover')) return false;
        const canvas = doc?.getElementById('canvas');
        if (!canvas?.hasAttribute('width') || !canvas.hasAttribute('height') || canvas.offsetWidth <= 40 ||
            !doc.getElementById('status')?.hidden || doc.defaultView?.Module?.calledRun !== true) return false;
        const sample = doc.createElement('canvas');
        sample.width = 16;
        sample.height = 12;
        const ctx = sample.getContext('2d');
        if (!ctx) return false;
        ctx.drawImage(canvas, 0, 0, 16, 12);
        const rgba = ctx.getImageData(0, 0, 16, 12).data;
        let bright = 0, dark = 0;
        for (let i = 0; i < rgba.length; i += 4) {
            const value = Math.max(rgba[i], rgba[i + 1], rgba[i + 2]);
            if (value >= 70) bright++;
            if (value <= 45) dark++;
        }
        return bright >= 4 && dark >= 4;
    }""",
    "games-embed-bubble": """() => {
        const menu = document.querySelector('.bb-home');
        const button = menu?.querySelector('.bb-main');
        const image = menu?.querySelector('.bb-orbit img');
        if (!button || button.disabled || !image?.complete || !image.naturalWidth) return false;
        // 动画刚开始时菜单已经占位。等画面和按钮都可见，并确认点击不会落在遮罩上。
        for (const node of [image, menu.querySelector('.bb-logo'), button, menu.querySelector('.bb-modes')]) {
            if (!node || node.offsetWidth < 40 || node.offsetHeight < 10) return false;
            for (let parent = node; parent; parent = parent.parentElement) {
                const style = getComputedStyle(parent);
                if (style.visibility !== 'visible' || Number(style.opacity) < 0.9) return false;
            }
        }
        const rect = button.getBoundingClientRect();
        return button.contains(document.elementFromPoint(rect.left + rect.width / 2, rect.top + rect.height / 2));
    }""",
    "games-petlink": """() => {
        return document.querySelector('.pl-layout .start-btn')?.offsetWidth > 40;
    }""",
    "games-spider": """() => {
        return document.querySelectorAll('.sol-card:not(.sol-no-anim) .sol-tableau .sol-pile').length === 10;
    }""",
    "games-play": """() => {
        const el = document.querySelector('#gba-stage-inner canvas');
        return window.EJS_emulator?.started === true && el?.width > 0 && el.height > 0
            && el.offsetWidth > 40 && el.offsetHeight > 40;
    }""",
    "games-homestead": """() => {
        const scene = document.querySelector('.hs-wrap.atlas-ready .atlas .land > img');
        return scene?.complete && scene.naturalWidth > 0 && scene.offsetWidth > 40 &&
            scene.offsetHeight > 40 && !document.querySelector('.hs-state .el-skeleton');
    }""",
    "games-web": """() => {
        const frame = document.querySelector('.wg-frame')?.contentDocument;
        return frame?.location.pathname === '/bit-pouch/tools/format' &&
            frame.querySelector('#app textarea')?.offsetWidth > 0 && !document.querySelector('.wg-cover');
    }""",
    # load() 返回时播放器可能还在显示启动画面，必须读到 media._swf 的真实尺寸。
    "games-flash": """() => {
        const player = document.querySelector('.flash-stage-inner > *');
        const bar = document.querySelector('.flash-name')?.getBoundingClientRect();
        const back = document.querySelector('.mobile-game-chrome')?.getBoundingClientRect();
        return !!player?.offsetWidth && player.readyState === 2 &&
            player.metadata?.width === 128 && player.metadata?.height === 72 &&
            !document.querySelector('.flash-status') && !!bar?.width &&
            (!back?.width || bar.left >= back.right || bar.top >= back.bottom);
    }""",
}


BOARD_PROBE = (Path(__file__).parent / "probes" / "board-ready.js").read_text(encoding="utf-8")
for game in ("2048", "huarong"):
    CONTENT_PROBES["games-" + game] = f"() => location.pathname === '/games/{game}' && (\n{BOARD_PROBE}\n)()"

CONTENT_PROBES["item-map"] = CONTENT_PROBES["item"]
CONTENT_PROBES["games-pool"] = CONTENT_PROBES["games-eight-ball"]


def capture_bubble_menu(page):
    """WebKit 偶尔在菜单可点之后才合成图层。只补采当前帧，不刷新页面或重新开局。"""
    for attempt in range(3):
        if attempt:
            page.wait_for_timeout(250)
        png = page.screenshot(animations="disabled")
        if bubble_screenshot_ok(png):
            return png, True
    return png, False


def review(context, base, mode, label, path, output):
    from playwright.sync_api import TimeoutError as PlaywrightTimeout
    page = context.new_page()
    page.set_default_timeout(20000)
    started = time.monotonic()
    status, errors, flags = Counter(), [], []
    page.on("pageerror", lambda e: errors.append(error_group(e)))
    response_kinds = Counter()

    def track_response(response):
        if response.status >= 400 and response.url.startswith(base + "/"):
            status[response.status] += 1
            response_kinds[str(response.status) + " " + response_kind(response)] += 1

    page.on("response", track_response)
    try:
        page.goto(base + path, wait_until="domcontentloaded", timeout=35000)
        page.wait_for_function("""() => {
            const root = document.getElementById('app')
            return root?.innerText.trim().length > 0 || !!root?.querySelector('canvas, video')
        }""")
        try:
            page.wait_for_load_state("networkidle", timeout=5000)
        except PlaywrightTimeout:
            pass
        page.wait_for_timeout(650)
        page.evaluate("document.fonts.ready")
        if label == "kada":
            # 该产品独立记忆颜色，使用真实开关校验主题，而非靠切换系统偏好。
            target = "light" if mode.endswith("-dawn") else "dark"
            toggle = page.locator(".kada .kicon-btn[aria-pressed]")
            if page.locator(".kada").get_attribute("data-crt") != target:
                toggle.click()
            page.wait_for_function(
                """target => document.querySelector('.kada')?.dataset.crt === target &&
                document.querySelector('.kada .kicon-btn')?.getAttribute('aria-pressed') === String(target === 'light') &&
                document.querySelector('.khero-title')?.offsetWidth &&
                document.querySelector('.khero a.kbtn-primary[download]')?.offsetWidth &&
                document.querySelectorAll('.kstat').length === 4""", arg=target)
            page.wait_for_timeout(400)
        if label in CONTENT_PROBES:
            try:
                page.wait_for_function(CONTENT_PROBES[label], timeout=45000)
            except PlaywrightTimeout:
                flags.append("missing-viewport")
        info = page.evaluate(METRICS)
        for _ in range(3):
            if not info["busy"]:
                break
            page.wait_for_timeout(1000)
            info = page.evaluate(METRICS)
        if not page.url.startswith(base + "/") or urlsplit(page.url).path != destination(path):
            flags.append("redirect")
        if info["scrollWidth"] > info["width"] + 1:
            flags.append("overflow")
        if info["dark"] != mode.endswith("-dusk") and not destination(path).startswith(("/bit-pouch", "/kada")):
            flags.append("theme")
        if info["unavailable"]:
            flags.append("unexpected-page")
        if not info["painted"] or info["busy"]:
            flags.append("loading")
        if info["blocked"]:
            flags.append("consent")
        if label == "cinema-item" and page.get_by_role("heading", name="QA Film", exact=True).count() != 1:
            flags.append("unexpected-page")
        if status:
            flags.append("http")
        if errors:
            flags.append("javascript")
        if path != "/vault" and page.url.startswith(base + "/"):
            if label == "games-embed-bubble":
                png, painted = capture_bubble_menu(page)
                (output / (label + ".png")).write_bytes(png)
                if not painted:
                    flags.append("incomplete-board")
            else:
                # 停用无限动画会把瀑布照片复位到负坐标，须采集正在显示的帧。
                png = page.screenshot(path=str(output / (label + ".png")), animations="allow" if label == "cascade" else "disabled")
                if label == "games-huarong" and not huarong_screenshot_ok(png):
                    flags.append("incomplete-board")
        info.update(page=label, mode=mode, flags=flags, protected=path == "/vault", http=status, responseKinds=response_kinds,
                    errors=len(errors), errorGroups=Counter(errors), seconds=round(time.monotonic() - started, 1))
        (output / (label + ".json")).write_text(json.dumps(info, ensure_ascii=False), encoding="utf-8")
        print(mode, label, flags or "captured", *sorted(set(errors)), info["seconds"], flush=True)
        return bool(flags)
    finally:
        page.close()


def run(args, sync_playwright):
    pages = select(args.pages)
    auth = set(pages) & set(PAGES["auth"])
    if auth and auth != set(pages):
        raise ValueError("登录前后的页面必须分批运行")
    modes = args.modes.split(",")
    allowed = APPLE_MODES if args.engine == "webkit" else (*MODES, *DESKTOP_MODES)
    if not set(modes) <= set(allowed):
        raise ValueError("未知屏幕配置")
    credentials = json.loads((args.instance / "accounts.json").read_text(encoding="utf-8"))
    base = instance_origin(credentials)
    pending, count = [], 0
    session = {} if auth else owner_session(base, credentials, pages)
    with sync_playwright() as playwright:
        browser = playwright.webkit.launch(headless=True) if args.engine == "webkit" else playwright.chromium.launch(headless=True, args=[
            "--disable-background-networking", "--mute-audio", "--no-first-run",
            "--disable-sync", "--disable-component-update", "--disable-features=Translate",
        ])
        for mode in modes:
            directory = args.output / mode
            directory.mkdir(parents=True, exist_ok=True)
            ctx = open_browser_context(browser, base, mode, args.theme, session)
            for label, path in pages.items():
                if (args.output / "stop").exists():
                    raise RuntimeError("已按停止标记中断")
                if args.resume and (directory / (label + ".json")).is_file():
                    continue
                try:
                    needs_review = review(ctx, base, mode, label, path, directory)
                    count += 1
                except Exception as error:
                    print(mode, label, type(error).__name__, flush=True)
                    needs_review = True
                if needs_review:
                    pending.append(mode + "/" + label)
            ctx.close()
        browser.close()
    print("捕获数", count, "需复核", len(pending), *pending)
    return 1 if pending else 0


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--instance", type=Path, default=DEFAULT_INSTANCE)
    parser.add_argument("--pages", required=True, help="分组或页面代号，逗号分隔")
    parser.add_argument("--engine", choices=["chromium", "webkit"], default="chromium")
    parser.add_argument("--modes", help="屏幕与明暗组合，默认运行该引擎全部规格")
    parser.add_argument("--theme", choices=["warm", "guangchen", "liquid"], default="warm")
    parser.add_argument("--output", type=Path, required=True, help="脱敏截图输出目录")
    parser.add_argument("--resume", action="store_true", help="仅补采缺失的页面")
    args = parser.parse_args()
    if args.modes is None:
        args.modes = ",".join(APPLE_MODES if args.engine == "webkit" else MODES)
    from playwright.sync_api import sync_playwright
    return run(args, sync_playwright)


if __name__ == "__main__":
    raise SystemExit(main())
