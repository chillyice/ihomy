"""Android 原生页面复测。只接收独立包、官方模拟器和本机生成的 QA 数据。"""

import argparse
import collections
import json
import os
import re
import shlex
import struct
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

from board_pixels import huarong_screenshot_ok
from matrix_fixture import DEFAULT_INSTANCE, instance_origin, owner_session


DIR = Path(__file__).resolve().parent
PAGES = json.loads((DIR / "native_pages.json").read_text("utf-8"))
PROFILES = {"phone": (786, 1702, 320), "tablet": (1600, 1000, 200)}
MODES = tuple(f"{form}-{mode}" for form in PROFILES for mode in ("dawn", "dusk"))
PNG = b"\x89PNG\r\n\x1a\n"
# 标题和内容至少有一处能识别目标页。不能仅靠底部导航的「相册」「日程提醒」判断。
TARGET = {
    "login": "欢迎回家|登录到",
    "cinema-item": "QA Film",
    "library-reader": "QA Guide",
    "register": "家庭名称|创建家庭",
    "join": "邀请码",
    "forgot": "找回密码|发送重置",
    "reset": "新密码|链接已失效",
    "privacy": "隐私协议|隐私政策",
    "home": "家人动态|家庭动态|家庭首页|QA Family",
    "weather": "湿度|预报|气温|体感温度",
    "book": "账本|本月|收入|支出",
    # 游戏大厅已改用原生分类卡片，管理入口与具体游戏仍由 WebView 承载。
    "games": r"(?=.*一起玩与管理)(?=.*动作\s*·\s*[1-9]\d*)(?=.*益智\s*·\s*[1-9]\d*)(?=.*棋类\s*·\s*[1-9]\d*)",
    "book-new": r"(?=.*记一笔)(?=.*金额)(?=.*转账)(?=.*日期)(?=.*保存)",
    "plan": "日历|清单",
    "agenda": "近期|清单",
    "anniversary": "纪念日",
    "reminder": "日历|今天",
    "task": "悬赏|发布任务|我发布的",
    "wish": "愿望|心愿|购物",
    "wish-shopping": r"(?=.*添加愿望)(?=.*购物清单)(?=.*可见范围)(?=.*保存)",
    "points": "签到|积分商城",
    "achievements": "成就|勋章",
    "loan": "利率|贷款金额|还款",
    "announcement": "家庭公告|发布公告",
    "member": "邀请码|成员管理|已加入|创建家庭|家庭成员",
    "tree": "家谱|族谱|关系|家庭树|家族树",
    "shared": "分享|共享|亲友",
    "chat": "聊天室|家庭群|聊天|私聊|联系人|家人",
    "notification": "通知|全部已读|标为已读",
    "recycle": "回收站|彻底删除|清空",
    "health": "运动|健康|睡眠",
    "vault": "保险箱|解锁|密码管理|加密|新增条目|新增保密文本|保密文本",
    "iot": "智能家居|设备配置|设备列表|智能设备|搜索设备或房间|接入配置|还没接入家里的设备",
    "item": r"户型图，已绘制 [1-9]\d* 个房间，已居中适配",
    "item-map": r"户型图，已绘制 [1-9]\d* 个房间，已居中适配",
    "storage-files": "存储|文件|上传",
    "kitchen": "厨房|菜谱|食谱",
    "kitchen-ingredients": "食材|保质期",
    "recipe-new": "菜名|菜系",
    "recipe-edit": "菜名|菜系",
    "recipe-view": "食材|用料|步骤|做法|菜谱",
    "album": "新建相册|上传照片|QA PUBLIC|所有相册",
    "album-view": "公开|照片|上传|QA PUBLIC",
    "cascade": "查看照片",
    "blog": "写博客|分类|发布|早餐计划",
    "blog-view": "早餐计划|评论|阅读",
    "blog-new": "封面图片|正文|Markdown",
    "blog-edit": "封面图片|正文|Markdown",
    "diary": "日记本|写日记",
    "diary-book": "日记|目录|QA PRIVATE",
    "diary-new": "画笔|写日记|保存",
    "diary-edit": "画笔|写日记|保存",
    "library": "书架|图书|Guide",
    "library-new": "图书|书名",
    "library-edit": "图书|书名",
    "music": "音乐|歌曲|歌单",
    "cinema": "放映厅|影视|视频",
    "tools": "工具箱|脑图设计|单位换算",
    # Android 的脑图是 Compose 列表与原生 Canvas，iOS 和 Web 另验 DOM 和 SVG。
    "tools-mindmap": r"(?=.*早餐脑图)(?=.*新建脑图)(?=.*回收站)",
    "mindmap-edit": r"(?=.*早餐脑图)(?=.*思维导图，根节点 早餐，节点 (?:[2-9]|[1-9]\d+)，全部节点可见)(?=.*导入)(?=.*导出)(?=.*保存)",
    "tools-ai-playground": r"(?=.*今天想聊点什么)(?=.*(?:分析文件与查看成果|选择图片提问))(?=.*语音输入)",
    "tools-pdf": "PDF 转换|选择 PDF|PDF 文件",
    "tools-image": "选择图片|压缩|最大宽度",
    "tools-file": "文件工具|ZIP|类型识别",
    "tools-color": "格式转换|配色方案|对比度",
    "tools-unit": "换算对照|换算只在|单位换算",
    "tools-world-time": "世界时间|本地时间",
    "tools-almanac": r"(?=.*十二时辰)(?=.*(?:下一节气|历法详情|宜忌))",
    "tools-markdown": "打开文件|Markdown|打开文档",
    "settings": "个人资料|账号与家庭安全|外观与设备",
    "help": "帮助|ihomy 是什么|怎么开始",
    "album-shared": "四季风景|泰山|银杏",
    "health-shared": "步数|健康报表|健康报告",
    "storage-callback": "授权|取消|存储管理",
}
SETTINGS = {
    "profile": "个人资料|昵称", "health": "健康数据|健康管理", "privacy": "账号与家庭安全|隐私",
    "family": "家庭设置|家庭名称|家庭资料", "pointsRule": "积分规则", "ai": "AI 配置|AI 功能|模型",
    "backup": "备份|数据导出", "content": "首页内容|内容展示|首页模块", "media": "放映厅|媒体引擎",
    "storage": "存储管理|存储设备", "appearance": "外观|主题", "features": "功能开关|入口",
    "capabilities": "设备能力|设备功能|本机能力|系统权限|权限与设备", "client": "客户端|原生",
    "daily": "每日|早安|内容", "weather": "天气", "theme": "主题", "light": "光影", "display": "显示|屏保",
}
TARGET.update({"settings-" + key: value for key, value in SETTINGS.items()})
WAIT = ("加载中…", "家庭内容共享空间", "正在加载", "加载中...", "加载中，请稍候")
ERROR = ("请求失败", "网络错误", "网络异常", "操作失败", "无法连接", "未实现", "加载失败", "服务异常", "出错啦")


def select(groups):
    all_pages = {key: path for pages in PAGES.values() for key, path in pages.items()}
    result = {}
    for key in groups.split(","):
        if key in PAGES:
            result.update(PAGES[key])
        elif key in all_pages:
            result[key] = all_pages[key]
        else:
            raise ValueError(f"未登记的页面 {key}")
    return result


def windows_available_mib():
    if sys.platform != "win32":
        return None
    import ctypes

    # MEMORYSTATUSEX: two DWORD fields followed by seven ULONGLONG values.
    class MemoryStatus(ctypes.Structure):
        _fields_ = [("length", ctypes.c_uint32), ("load", ctypes.c_uint32),
                    ("total", ctypes.c_uint64), ("available", ctypes.c_uint64),
                    ("other", ctypes.c_uint64 * 5)]

    status = MemoryStatus()
    status.length = ctypes.sizeof(status)
    if not ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(status)):
        raise OSError("无法读取宿主机可用内存")
    return status.available // (1024 * 1024)


def wait_for_cold_start(timeout=600):
    # Gradle、Vite 等任务可能在模拟器开机后才启动。负载低再停止并重新启动独立包。
    before = time.monotonic()
    while (free := windows_available_mib()) is not None and free < 1536:
        if time.monotonic() - before > timeout:
            raise RuntimeError("未达到冷启动所需的可用内存，稍后可用 --resume 继续")
        print("等待宿主释放内存，当前可用 MiB", free, flush=True)
        time.sleep(10)


def guest_load_ready(cores, stats):
    """Android 开机和屏幕重绘共用负载要求，避免正在启动系统服务时再拉起测试包。"""
    if not cores.isdigit():
        return False
    load = re.match(r"^(\d+(?:\.\d+)?)\s+\S+\s+\S+\s+(\d+)/\d+\s", stats)
    count = int(cores)
    return bool(count and load and float(load[1]) < count * 0.75 and int(load[2]) <= count)


def desktop_load(snapshot):
    """换尺寸时 SystemUI 和桌面要重绘。检查本分钟负载、当前可运行线程与实际窗口。"""
    lines = [row.strip() for row in snapshot.splitlines() if row.strip()]
    if len(lines) != 3 or not guest_load_ready(*lines[:2]):
        return False
    return bool(re.search(r"mCurrentFocus=Window\{[^}]*\s[\w.]*launcher[\w.]*/", lines[2], re.I))


def wait_for_desktop(device, resized, timeout=600):
    if sys.platform != "win32":
        if resized:
            time.sleep(5)
        return
    # 不能只看 wm 的命令已经返回。负载在约 5 秒之后才反映到 loadavg。
    if resized:
        time.sleep(8)
    deadline = time.monotonic() + timeout
    streak = 0
    while time.monotonic() < deadline:
        start = time.monotonic()
        try:
            snapshot = device.call("shell", "nproc; cat /proc/loadavg; dumpsys window displays | grep mCurrentFocus",
                                   timeout=8).decode("utf-8", "replace")
        except subprocess.SubprocessError:
            snapshot = ""
        if "Application Not Responding:" in snapshot or "has stopped" in snapshot:
            raise RuntimeError("切换尺寸后出现系统或应用异常，请检查当前窗口")
        free = windows_available_mib()
        ready = (free is not None and free >= 2048 and time.monotonic() - start <= 2.5 and desktop_load(snapshot))
        streak = streak + 1 if ready else 0
        if streak >= 3:
            return
        if streak == 0:
            load = re.search(r"(?m)^\s*(\d+\.\d+)\s", snapshot)
            print("等待桌面重绘完成，模拟器负载", load[1] if load else "未知", "可用 MiB", free, flush=True)
        time.sleep(5)
    raise RuntimeError("桌面焦点、模拟器负载或宿主内存仍不稳定，未启动应用，可用 --resume 继续")


def display_override(text, kind):
    match = re.search(rf"Override {kind}: (\d+x\d+|\d+)", text)
    return match[1] if match else "reset"


def split_dump(raw, secure):
    """提取无障碍树和同一窗口的截图。敏感页面只取无障碍树，不产生截图。"""
    start = raw.find(b"<hierarchy")
    end = raw.rfind(b"</hierarchy>")
    tree = None
    if 0 <= start < end:
        try:
            tree = ET.fromstring(raw[start:end + len(b"</hierarchy>")])
        except ET.ParseError:
            pass
    if secure:
        return tree, None
    pos = raw.find(PNG)
    if pos < 0 or len(raw) < pos + 33 or not raw.endswith(b"IEND\xaeB\x60\x82"):
        raise RuntimeError("未得到完整 PNG，可能已离开测试应用")
    return tree, raw[pos:]


class AccountNotReady(RuntimeError):
    pass


def inspect_tree(tree, label, package):
    if tree is None:
        return "", ["no-xml"]
    texts, flags = [], []
    for node in tree.iter("node"):
        if node.get("package") != package or node.get("password") == "true":
            continue
        if node.get("class", "").endswith("ProgressBar"):
            flags.append("progress")
        texts.append(node.get("text") or node.get("content-desc", ""))
    words = " ".join(" ".join(texts).split())
    if not words:
        flags.append("empty")
    if any(fragment in words for fragment in WAIT):
        flags.append("loading")
    if label in TARGET and not re.search(TARGET[label], words):
        flags.append("unexpected-page")
    if label not in PAGES["auth"] and ("暂时无法确认协议版本" in words or "不同意，退出登录" in words):
        raise AccountNotReady("账号仍停留在协议检查，请先完成隔离账号用例")
    if label not in PAGES["auth"] and "欢迎回家" in words and "注册" in words:
        raise AccountNotReady("测试账号需要重新登录")
    flags.extend(fragment for fragment in ERROR if fragment in words)
    return words, sorted(set(flags))


FORMAT_LINKS = {"/bit-pouch/tools/markup", "/bit-pouch/tools/json", "/bit-pouch/tools/format"}


VIEWPORT_TOOLS = {"/kada", "/tools/light-lab", "/tools/gba", "/tools/flash", "/wallpaper"}
CARD_LOBBIES = {"/games/guandan", "/games/baohuang", "/games/gouji"}
BOARDS = {"/games/2048", "/games/huarong", "/games/eight-ball", "/games/chinese-checkers", "/games/gomoku", "/games/mahjong"}
CONTENT_PROOF = {**{path: " card" for path in CARD_LOBBIES}, **{path: " board" for path in BOARDS},
                 "/games": " categories", "/games/web/73004": " frame", "/games/play/73002": " movie",
                 "/games/mahjong3d": " rules", "/games/embed/bubble": " menu", "/wallpaper": " clock", "/kada": " product"}
# 仅列入 WebView 中检查了具体内容的页面。普通页面仍以无障碍文字检测误跳转。
CONTENT_VERIFIED = {
    "tools-light-lab", "games-homestead", "wallpaper", "kada",
    "games-2048", "games-huarong", "games-pool", "games-eight-ball", "games-chinese-checkers", "games-gomoku", "games-mahjong",
    "games-play", "games-web", "games-flash", "games-ludo", "games-sudoku", "games-mahjong3d",
    "games-embed-space-cadet", "games-embed-bubble", "games-petlink", "games-spider",
    "games-guandan", "games-baohuang", "games-gouji",
}


def member_share_ready(mode, label, words):
    if not mode.startswith("phone-"):
        return True
    if label == "storage-callback":
        return "百度网盘授权" in words and ("返回存储设置" in words or "授权失败" in words)
    title = {"album-shared": "相册详情", "health-shared": "健康数据"}.get(label)
    return not title or (title in words and "首页" in words and "我的" in words)


def runway_painted(points):
    """核对设备截图缩略图中的墨绿底、米白棋盘、唯一圆心与掷骰按钮。"""
    ink, paper, centers, buttons = 0, 0, [], []
    for y, row in enumerate(points):
        center = button = run = 0
        for r, g, b in row:
            if abs(r - 35) <= 3 and abs(g - 60) <= 3 and abs(b - 50) <= 3:
                center += 1
            # 图例的星号和圆圈与按钮同色。同一行中分散的像素不构成一个按钮。
            if abs(r - 223) <= 3 and abs(g - 239) <= 3 and abs(b - 134) <= 3:
                run += 1
                button = max(button, run)
            else:
                run = 0
            if 18 <= y < 134:
                if abs(r - 23) <= 3 and abs(g - 37) <= 3 and abs(b - 34) <= 3:
                    ink += 1
                elif abs(r - 240) <= 3 and abs(g - 237) <= 3 and abs(b - 218) <= 3:
                    paper += 1
        if center >= 5:
            centers.append(y)
        if button >= 7:
            buttons.append(y)
    # 正常圆心和按钮各跨约 5–11 行。平板上有时只重复了棋盘上下边和右栏，
    # 圆心仍为一个，必须独立检查按钮是否存在且仅占一小段高度。
    def single_band(rows):
        return len(rows) >= 3 and rows[-1] - rows[0] <= 20

    return ink >= 1000 and paper >= 900 and single_band(centers) and single_band(buttons)


def runway_screenshot_ok(png):
    # 只在采集飞行棋时解码当前画面，不接触保险箱等其他页面。
    from io import BytesIO
    from PIL import Image

    with Image.open(BytesIO(png)) as source:
        image = source.convert("RGB").resize((160, 160), Image.Resampling.NEAREST)
    return runway_painted((image.getpixel((x, y)) for x in range(160)) for y in range(160))


def confirmed_render(log, path, mode, started):
    """只接受同进程、打开页面之后、最终路由和明暗都匹配的绘制记录。"""
    if path == PAGES["more"]["library-reader"] and mode.startswith("phone-"):
        path = "/library/reader"
    elif path not in FORMAT_LINKS and path not in VIEWPORT_TOOLS and not re.fullmatch(r"/games(?:/[a-z0-9/-]+)?", path):
        return False
    expected = {"/games/pool": "/games/eight-ball", "/games/solitaire": "/games/cards/klondike",
                "/games/spider": "/games/cards/spider"}.get(path, path)
    if path in FORMAT_LINKS:
        expected = "/bit-pouch/tools/format"
    rows = re.findall(r"(?m)^(\d+) (dawn|dusk) (/[a-z0-9/-]+) visible( card| frame| movie| rules| menu| clock| board| product| categories)?\s*$", log)
    if not rows:
        return False
    timestamp, appearance, current, proof = rows[-1]
    if proof != CONTENT_PROOF.get(expected, ""):
        return False
    return int(timestamp) >= started and current == expected and mode.endswith("-" + appearance)


def password_field(tree, package):
    if tree is None:
        return None
    return next((n for n in tree.iter("node") if n.get("package") == package
                 and n.get("password") == "true" and n.get("enabled") == "true"
                 and n.get("class", "").endswith("EditText")), None)


def password_action(tree, package, action="显示"):
    # Android 的无障碍接口可以隐藏密码正文，显示/隐藏按钮仅在输入不为空时出现。
    if tree is None:
        return None
    return next((n for n in tree.iter("node") if n.get("package") == package
                 and (n.get("text") == action or n.get("content-desc") == action + "密码")), None)


def tap_position(node):
    xy = list(map(int, re.findall(r"\d+", node.get("bounds", ""))))
    if len(xy) != 4 or xy[0] >= xy[2] or xy[1] >= xy[3]:
        raise RuntimeError("控件位置不完整")
    return f"{(xy[0]+xy[2])//2} {(xy[1]+xy[3])//2}"


class ReviewDevice:
    def __init__(self, adb_path, serial, package):
        if not re.fullmatch("emulator-[0-9]+", serial):
            raise ValueError("只允许 Android 模拟器")
        if not re.fullmatch(r"top\.ihomy\.app\.(reviews[0-9]+|qa[a-z0-9_]*)", package):
            raise ValueError("需要专用测试包名")
        self.adb = [adb_path, "-s", serial]
        self.pkg = package
        self.password_probe = False
        self.editor_probe = False
        self.activity = package + "/top.ihomy.app.nativeclient.MainActivity"
        self.guard = (
            "dumpsys window displays | grep mCurrentFocus | grep -qF "
            + shlex.quote(package + "/") + " || exit 51"
        )

    def call(self, *args, timeout=100):
        # ADB 参数可能含本机分享路径，进程异常也不应把它带入检查日志。
        try:
            return subprocess.check_output(self.adb + list(args), timeout=timeout, stderr=subprocess.PIPE)
        except subprocess.SubprocessError:
            raise subprocess.SubprocessError("ADB 未在限定时间内完成命令，或前台窗口已离开测试包") from None

    def shell(self, command):
        return self.call("shell", command).decode("utf-8", "replace").strip()

    def incidents(self):
        # 不要把 dumpsys window 的 LAST ANR 当作当前窗口。只比较本轮前后新增的系统事件。
        raw = self.shell("logcat -b events -d -s am_anr am_crash")
        return collections.Counter(
            line for line in raw.splitlines() if self.pkg in line and re.search(r"\bam_(?:anr|crash)\b", line)
        )

    def focus(self):
        return self.shell("dumpsys window displays | grep mCurrentFocus")

    def check(self, capture=False):
        if self.shell("getprop ro.kernel.qemu") != "1":
            raise RuntimeError("目标不是 Android 模拟器")
        if self.shell("getprop sys.boot_completed") != "1":
            raise RuntimeError("模拟器尚未完成启动")
        before = self.incidents()
        focus = self.focus()
        if capture:
            # 平板恢复分辨率会短暂清空焦点。只读等待，不能向其他应用发送 Home 或点击。
            for _ in range(24):
                if focus.strip() not in ("", "mCurrentFocus=null"):
                    break
                time.sleep(0.5)
                focus = self.focus()
        match = re.search(r"([a-zA-Z0-9._]+)/", focus)
        print("当前窗口", match[1] if match else "未就绪", "测试包历史事件数", sum(before.values()))
        if capture:
            if not self.shell("run-as " + self.pkg + " id -u").isdigit():
                raise RuntimeError("测试包尚未安装或不可调试")
            if not match or (match[1] != self.pkg and match[1] not in (
                    "com.android.launcher", "com.android.launcher3", "com.google.android.apps.nexuslauncher")):
                raise RuntimeError("先回到模拟器桌面或指定测试包，避免打断其他操作")
        return before

    def intent(self, path):
        if path.startswith("//") or not path.startswith("/"):
            raise ValueError("只接受站内路由")
        return (
            f"am start -W -n {self.activity} -a android.intent.action.VIEW -d "
            + shlex.quote("ihomy://" + path.lstrip("/"))
        )

    def confirm_startup(self, startup):
        # am start -W 最多等到系统启动超时。此时进程可能仍在完成首帧，不能立即 force-stop。
        if "Status: ok" in startup:
            return
        if not re.search(r"Status: timeout", startup, re.I):
            raise RuntimeError("测试应用冷启动失败")
        print("系统启动计时超时，检查进程和实际焦点", flush=True)
        for _ in range(12):
            focus = self.focus()
            if "Application Not Responding:" in focus or "has stopped" in focus:
                break
            if self.pkg + "/" in focus and "Splash Screen" not in focus:
                return
            if not self.shell(f"pidof {self.pkg} || true"):
                break
            time.sleep(2)
        raise RuntimeError("应用进程退出或冷启动后未取得焦点")

    def prepare(self, mode, theme, logged_out):
        form, light = mode.split("-")
        width, height, density = PROFILES[form]
        wait_for_cold_start()
        self.shell("am force-stop " + self.pkg)
        state = self.shell("wm size; wm density")
        size = f"{width}x{height}"
        resized = display_override(state, "size") != size or display_override(state, "density") != str(density)
        if resized:
            self.shell(f"wm density {density}; wm size {size}; input keyevent KEYCODE_WAKEUP")
        # 只写一次性调试包。正式环境手机默认关闭光影，平板开启。
        theme_xml = (
            f'<map><string name="ihomy.theme">{theme}</string><string name="ihomy.mode">{light}</string>'
            '<boolean name="ihomy.autoMode" value="false"/></map>'
        )
        enabled = "true" if form == "tablet" else "false"
        prefs = f'<map><string name="ihomy:effects">{{&quot;effectsEnabled&quot;:{enabled}}}</string></map>'
        self.shell(f"run-as {self.pkg} mkdir -p shared_prefs")
        for key, data in [("ihomy.theme", theme_xml), ("ihomy_settings", prefs)]:
            write = shlex.quote(f"cat > shared_prefs/{key}.xml")
            self.shell(f"echo {shlex.quote(data)} | run-as {self.pkg} sh -c {write}")
        wait_for_desktop(self, resized)
        startup = self.shell(self.intent("/login" if logged_out else "/home"))
        self.confirm_startup(startup)
        print(mode, " ".join(re.findall(r"(?:LaunchState|TotalTime|WaitTime): \w+", startup)), flush=True)
        time.sleep(3)
        if self.pkg + "/" not in self.focus():
            raise RuntimeError("冷启动后未停留在测试包")

    def capture(self, label, path, launch, wait, defer_capture=False):
        skip_image = path == "/vault" or defer_capture
        commands = [self.intent(path) + " >/dev/null 2>&1"] if launch else []
        commands.extend([f"sleep {wait}", self.guard, "uiautomator dump --compressed /dev/tty 2>/dev/null", self.guard])
        if not skip_image:
            commands.append("screencap -p")
        data = self.call("exec-out", "sh", "-c", ";".join(commands), timeout=125)
        tree, png = split_dump(data, skip_image)
        words, flags = inspect_tree(tree, label, self.pkg)
        # 早安页会盖住深链，必须由可访问控件确认后再检查。
        if tree is not None and "开始今天" in words and "早" in words:
            for node in tree.iter("node"):
                if node.get("package") != self.pkg or node.get("text") != "开始今天":
                    continue
                xy = list(map(int, re.findall(r"\d+", node.get("bounds", ""))))
                if len(xy) == 4:
                    self.shell(f"{self.guard}; input tap {(xy[0]+xy[2])//2} {(xy[1]+xy[3])//2}")
                    return words, png, ["morning"]
        return words, png, flags

    def probe_editor(self, label):
        """对真实弹窗做无写入的点击检查。只在已确认的控件中心点按，不提交或保存输入值。"""
        def read():
            command = f"{self.guard}; uiautomator dump --compressed /dev/tty 2>/dev/null; {self.guard}"
            tree, _ = split_dump(self.call("exec-out", "sh", "-c", command), True)
            if tree is None:
                return []
            return [n for n in tree.iter("node") if n.get("package") == self.pkg and n.get("password") != "true"]

        def labels(nodes):
            return {v for n in nodes for v in (n.get("text"), n.get("content-desc")) if v}

        def wait_for(*values, absent=()):
            end = time.monotonic() + 16
            while True:
                nodes = read()
                words = labels(nodes)
                if set(values) <= words and not words.intersection(absent):
                    return nodes
                if time.monotonic() >= end:
                    raise RuntimeError(label + " 原生编辑操作没有产生预期状态 " + values[0])
                time.sleep(0.4)

        def tap(nodes, name):
            matches = [n for n in nodes if name in (n.get("text"), n.get("content-desc")) and n.get("enabled") != "false"]
            if len(matches) != 1:
                raise RuntimeError(label + " 原生按钮不可点击或不唯一 " + name)
            self.shell(f"{self.guard}; input tap {tap_position(matches[0])}; sleep .4")

        if label == "book-new":
            start = wait_for("增加 10 元", "转账", "保存")
            tap(start, "增加 10 元")
            added = wait_for("10.00", "减少 10 元")
            tap(added, "减少 10 元")
            changed = wait_for("0.01", "转账")
            tap(changed, "转账")
            moved = wait_for("转出账户", "转入账户", "支出")
            tap(moved, "支出")
            wait_for("账户", "0.01", absent=("转出账户", "转入账户"))
        elif label == "wish-shopping":
            start = wait_for("展开分类", "移除分类购物清单", absent=("旅行",))
            tap(start, "展开分类")
            options = wait_for("旅行", "收起分类")
            tap(options, "旅行")
            chosen = wait_for("移除分类旅行", "收起分类")
            tap(chosen, "收起分类")
            closed = wait_for("移除分类旅行", "展开分类", absent=("旅行",))
            tap(closed, "移除分类旅行")
            wait_for("移除分类购物清单", "展开分类", absent=("移除分类旅行",))
        else:
            raise ValueError("未知编辑弹窗")
        self.shell(f"{self.guard}; input keyevent 4; sleep .4")

    def probe_password(self):
        def read():
            command = f"{self.guard}; uiautomator dump --compressed /dev/tty 2>/dev/null; {self.guard}"
            return split_dump(self.call("exec-out", "sh", "-c", command), True)[0]

        before = read()
        field = password_field(before, self.pkg)
        if field is None or any(password_action(before, self.pkg, s) is not None for s in ("显示", "隐藏")):
            raise RuntimeError("未找到空白密码框，停止输入检查")
        self.shell(f"{self.guard}; input tap {tap_position(field)}; sleep 1")
        field = password_field(read(), self.pkg)
        if field is None or field.get("focused") != "true":
            raise RuntimeError("密码框未获得焦点")
        # 只使用一次性样例，不提交、不保存 UI 树，切换时不截图。
        self.shell(f"{self.guard}; input text Probe83; sleep 1")
        after = read()
        show = password_action(after, self.pkg)
        if password_field(after, self.pkg) is None or show is None:
            raise RuntimeError("密码框输入后仍为空或未保持掩码")
        self.shell(f"{self.guard}; input tap {tap_position(show)}; sleep .5")
        visible = read()
        hide = password_action(visible, self.pkg, "隐藏")
        if hide is None or not any(
                n.get("package") == self.pkg and n.get("text") == "Probe83"
                and n.get("class", "").endswith("EditText") for n in visible.iter("node")):
            raise RuntimeError("样例输入未正确显示")
        self.shell(f"{self.guard}; input tap {tap_position(hide)}; sleep .5")
        masked = read()
        field = password_field(masked, self.pkg)
        if field is None or password_action(masked, self.pkg) is None or field.get("text") == "Probe83":
            raise RuntimeError("密码框未恢复掩码")
        if field.get("focused") != "true":
            self.shell(f"{self.guard}; input tap {tap_position(field)}; sleep .5")
        self.shell(f"{self.guard}; input keyevent 123 67 67 67 67 67 67 67; sleep .5; "
                   f"if dumpsys input_method | grep -q mInputShown=true; then {self.guard}; input keyevent 4; fi")
        cleared = read()
        if password_field(cleared, self.pkg) is None or password_action(cleared, self.pkg) is not None:
            raise RuntimeError("密码框无法清空")

    def review(self, mode, label, path, previous, directory):
        started = time.monotonic()
        hosted = any(label in PAGES[key] for key in ("game-pages", "standalone", "embedded", "players", "matches"))
        launch = True
        animated = self.pkg == "top.ihomy.app.reviews26" and (
            path in VIEWPORT_TOOLS or path.startswith("/games/") or
            (label == "library-reader" and mode.startswith("phone-")))
        format_link = self.pkg == "top.ihomy.app.reviews26" and path in FORMAT_LINKS
        if animated or format_link:
            launch_ms = int(float(self.shell("cat /proc/uptime").split()[0]) * 1000)
        # 壁纸有自己的太阳自动模式。测试时显式传入该页支持的晨暮参数，保持站点偏好不变。
        entry = f"{path}?mode={mode.split('-')[1]}" if path == "/wallpaper" else path
        for attempt in range(1, 4):
            wait = (3.4 if hosted else 2) if attempt == 1 else attempt + 0.6
            words, png, flags = self.capture(label, entry, launch, wait, animated or format_link)
            if not member_share_ready(mode, label, words):
                flags.append("missing-navigation")
            if format_link or animated:
                status = self.shell(f"{self.guard}; p=$(pidof -s {self.pkg}); test -n \"$p\" || exit 52; "
                                    'logcat -d --pid="$p" -v raw -s IhomyLayout:I | tail -n 4')
                if "morning" not in flags and label in CONTENT_VERIFIED and label != "games-sudoku":
                    # 图片解码、WASM 和子窗口可能晚于 WebView 外壳。只观察当前 PID，不重复启动。
                    # 对齐宿主 75 秒上限，允许最后一次绘制或明确的错误状态被取到。
                    deadline = started + 90
                    while not confirmed_render(status, path, mode, launch_ms) and time.monotonic() < deadline:
                        time.sleep(1)
                        status = self.shell(f"{self.guard}; p=$(pidof -s {self.pkg}); test -n \"$p\" || exit 52; "
                                            'logcat -d --pid="$p" -v raw -s IhomyLayout:I | tail -n 4')
                if confirmed_render(status, path, mode, launch_ms):
                    if flags == ["progress"]:
                        # 首次采集可能早于页面就绪信号，再读取一次真实 UI 确认宿主遮罩已消失。
                        words, _, flags = self.capture(label, path, False, 0.6, True)
                    if format_link:
                        # 两个旧书签都转至同一格式化页。确认新导航和编辑器后，才允许内容与上一页相同。
                        words = "format " + path + " " + words
                    elif label in CONTENT_VERIFIED:
                        # 多页可能只向无障碍树暴露同一组聊天入口。此时由当前进程的路由、主题与页面主体共同区分。
                        words = "rendered " + path + " " + words
                        if flags in (["no-xml"], ["empty"]):
                            flags = []
                    elif flags in (["no-xml"], ["empty"]):
                        words, flags = "rendered " + path, []
                else:
                    flags.append("missing-redirect" if format_link else "missing-viewport")
            launch = "morning" in flags
            if words == previous and label not in ("settings", "settings-profile"):
                flags.append("unchanged")
            if not flags:
                break
        if launch:
            raise RuntimeError("目标路由仍被早安页遮挡")
        if "missing-viewport" in flags:
            states = [state for tick, state in re.findall(r"(?m)^(\d+) waiting (frame|editor|theme|viewport|session|document|paint)\s*$", status)
                      if int(tick) >= launch_ms]
            print(mode, label, "waiting", states[-1] if states else "no-current-marker", flush=True)
        if animated or format_link:
            # 先核对当前渲染状态再保存画面，避免将仍处于淡入过程的画面记为已通过。
            data = self.call("exec-out", "sh", "-c", f"sleep .3; {self.guard}; screencap -p", timeout=60)
            _, png = split_dump(data, False)
        probed = label in ("login", "register") and not flags and self.password_probe
        if probed:
            self.probe_password()
        editor = label in ("wish-shopping", "book-new") and not flags and self.editor_probe
        if editor:
            self.probe_editor(label)
        if png is not None:
            if struct.unpack_from(">II", png, 16) != PROFILES[mode.split("-")[0]][:2]:
                raise RuntimeError("设备分辨率已变化")
            if label == "games-huarong" and not huarong_screenshot_ok(png):
                flags.append("incomplete-board")
            if label == "games-ludo" and not runway_screenshot_ok(png):
                flags.append("incomplete-board")
            (directory / (label + ".png")).write_bytes(png)
        # 绝不持久化输入值、无障碍树、受保护页面内容或账号信息。
        summary = {
            "page": label, "mode": mode, "flags": flags, "protected": png is None,
            "attempts": attempt, "passwordProbe": probed, "editorProbe": editor, "seconds": round(time.monotonic() - started, 1),
        }
        (directory / (label + ".json")).write_text(json.dumps(summary, ensure_ascii=False), encoding="utf-8")
        print(mode, label, flags or "captured", summary["seconds"], flush=True)
        return words, bool(flags)


def run(device, pages, modes, theme, output, resume):
    auth = set(pages) & set(PAGES["auth"])
    if auth and auth != set(pages):
        raise ValueError("登录前后的页面必须分批运行")
    before = device.check(capture=True)
    state = device.shell("wm size; wm density")
    if "Physical size:" not in state or "Physical density:" not in state:
        raise RuntimeError("无法保存屏幕初始状态")
    old_size = display_override(state, "size")
    old_density = display_override(state, "density")
    flagged, captured = [], 0
    try:
        for mode in modes:
            directory = output / mode
            directory.mkdir(parents=True, exist_ok=True)
            plan = list(pages.items())
            if resume:
                plan = [(name, path) for name, path in plan if not (directory / (name + ".json")).is_file()]
            if not plan:
                continue
            device.prepare(mode, theme, auth)
            last = None
            hosted_batch = any(name in PAGES["embedded"] or name in PAGES["game-pages"] or
                               name in PAGES["players"] or name in PAGES["matches"] for name, _ in plan)
            for index, (name, path) in enumerate(plan):
                if (output / "stop").exists():
                    raise RuntimeError("已按停止标记中断")
                if hosted_batch and index and index % 6 == 0:
                    # 一次运行可以包含数十个独立 WebGL 应用。释放上一批渲染进程和图形上下文后再采集。
                    if device.incidents() - before:
                        raise RuntimeError("测试包有新的 ANR 或崩溃")
                    device.prepare(mode, theme, auth)
                    last = None
                elif not hosted_batch and not auth and index and index % 7 == 0:
                    device.shell(device.intent("/home"))
                    time.sleep(2)
                if hosted_batch:
                    # Output registered page labels only, never URL parameters or contents.
                    print(mode, name, "opening", flush=True)
                for attempt in range(2):
                    try:
                        last, needs_review = device.review(mode, name, path, last, directory)
                        break
                    except (subprocess.SubprocessError, RuntimeError) as error:
                        if isinstance(error, AccountNotReady):
                            raise
                        if device.incidents() - before:
                            raise RuntimeError("测试包有新的 ANR 或崩溃") from error
                        if attempt or device.pkg + "/" not in device.focus():
                            raise
                        time.sleep(2)
                captured += 1
                if needs_review:
                    flagged.append(mode + "/" + name)
            if device.incidents() - before:
                raise RuntimeError("测试包有新的 ANR 或崩溃")
    finally:
        prior = sys.exc_info()[1]
        try:
            device.shell(f"am force-stop {device.pkg}; wm density {old_density}; wm size {old_size}")
            after = device.shell("wm size; wm density")
            if (display_override(after, "size"), display_override(after, "density")) != (old_size, old_density):
                raise RuntimeError("模拟器尺寸或密度未恢复")
        except (subprocess.SubprocessError, RuntimeError) as error:
            if prior is None:
                raise
            print("无法确认设备尺寸已恢复", type(error).__name__, file=sys.stderr)
    print("捕获数", captured, "需复核", len(flagged), *flagged)
    return 1 if flagged else 0


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sdk = os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT")
    parser.add_argument("--adb", default=str(Path(sdk) / "platform-tools/adb") if sdk else "adb")
    parser.add_argument("--serial", default="emulator-5554")
    parser.add_argument("--instance", type=Path, default=DEFAULT_INSTANCE)
    parser.add_argument("--package", default="top.ihomy.app.qa")
    parser.add_argument("--modes", default=",".join(MODES))
    parser.add_argument("--theme", choices=["warm", "guangchen", "liquid"], default="warm")
    parser.add_argument("--pages", help="分组或页面代号，逗号分隔。省略时只检查模拟器。")
    parser.add_argument("--output", type=Path, help="仅保存脱敏截图和状态的本机目录")
    parser.add_argument("--editor-probe", action="store_true", help="点按愿望分类和记账金额、转账控件，只操作临时草稿，不提交")
    parser.add_argument("--password-probe", action="store_true", help="在空白登录、注册表单检查样例输入、显示、隐藏及清空，不提交")
    parser.add_argument("--resume", action="store_true", help="仅补采缺失的页面")
    args = parser.parse_args()
    modes = args.modes.split(",")
    if not set(modes) <= set(MODES):
        parser.error("未知屏幕配置")
    device = ReviewDevice(args.adb, args.serial, args.package)
    device.password_probe = args.password_probe
    device.editor_probe = args.editor_probe
    if not args.pages:
        device.check()
        return 0
    if not args.output:
        parser.error("采集时必须指定 --output，调试包须只含虚构数据")
    pages = select(args.pages)
    if "health-shared" in pages:
        credentials = json.loads((args.instance / "accounts.json").read_text(encoding="utf-8"))
        owner_session(instance_origin(credentials), credentials, pages)
    try:
        return run(device, pages, modes, args.theme, args.output, args.resume)
    except subprocess.SubprocessError:
        if os.environ.get("GITHUB_ACTIONS") == "true" and os.environ.get("RUNNER_ENVIRONMENT") == "github-hosted":
            # 只向受控的 CI 外层脚本报告 ADB 异常。外层还须确认 QEMU 确实已退出。
            print("ADB 失去响应，检查模拟器进程", file=sys.stderr)
            return 86
        raise


if __name__ == "__main__":
    sys.exit(main())
