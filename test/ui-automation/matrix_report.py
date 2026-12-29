"""生成本机页面对照索引。只引用本地测试图片，不复制接口响应、URL 参数或账号。"""
import argparse
from datetime import datetime
import html
import json
import os
from pathlib import Path
import re
from urllib.parse import quote

from android_matrix import ERROR, MODES, PAGES


REVIEW_FLAGS = {"empty", "no-xml", "progress", "loading", "unexpected-page", "unchanged", "morning",
                "overflow", "redirect", "theme", "consent", "http", "javascript",
                "missing-redirect", "missing-viewport", *ERROR}


GROUPS = {
    "auth": "登录和注册", "primary": "首页和日程", "family": "家庭与协作", "content": "内容和媒体",
    "panels": "设置面板", "toolkit": "工具和设置", "more": "详情与快捷入口", "standalone": "产品页",
    "embedded": "共用工具", "game-pages": "游戏入口", "players": "播放器和嵌入页", "matches": "房间与对战",
    "links": "分享与回调",
}
TITLES = {
    "login": "登录", "register": "注册家庭", "join": "加入家庭", "privacy": "隐私协议",
    "forgot": "找回密码", "reset": "设置新密码", "home": "家庭首页", "weather": "天气",
    "book": "账本", "plan": "家庭计划", "agenda": "日程", "anniversary": "纪念日",
    "reminder": "提醒", "task": "悬赏任务", "wish": "心愿", "points": "积分", "achievements": "成就",
    "loan": "贷款计算器", "announcement": "家庭公告", "member": "家庭成员", "tree": "家庭树",
    "shared": "分享", "chat": "聊天室", "notification": "消息通知", "recycle": "回收站",
    "health": "健康数据", "vault": "保险箱", "iot": "智能家居", "item": "物品定位", "storage-files": "文件浏览",
    "touch": "一碰即达", "touch-receive": "一碰即达接收",
    "kitchen": "厨房", "kitchen-ingredients": "食材", "recipe-new": "添加菜谱", "recipe-edit": "编辑菜谱",
    "recipe-view": "菜谱详情", "album": "相册", "album-view": "相册详情", "cascade": "照片瀑布流",
    "blog": "博客", "blog-view": "博客详情", "blog-new": "写博客", "blog-edit": "编辑博客",
    "diary": "日记", "diary-book": "日记本", "diary-new": "写日记", "diary-edit": "编辑日记",
    "library": "图书", "library-new": "添加图书", "library-edit": "编辑图书", "music": "背景音乐",
    "cinema": "放映厅", "tools": "工具箱", "tools-mindmap": "脑图", "tools-ai-playground": "AI 测试台",
    "tools-pdf": "PDF 转换", "tools-image": "图片工具", "tools-file": "文件工具", "tools-color": "颜色工具",
    "tools-unit": "单位换算", "tools-world-time": "世界时间", "tools-almanac": "黄历",
    "tools-markdown": "Markdown", "settings": "设置", "help": "帮助", "ops": "运维管理",
    "album-shared": "公开相册", "health-shared": "步数快照", "storage-callback": "取消网盘授权",
    "book-new": "新增记录", "book-loan": "贷款", "member-tree": "成员关系",
    "mindmap-edit": "编辑脑图", "library-reader": "阅读器", "cinema-item": "视频详情",
    "health-detail": "活动详情", "item-map": "物品平面图", "share": "分享收件箱", "wish-shopping": "购物清单",
    "schedule-new": "新建日程", "schedule-record": "记录", "schedule-date": "指定日期", "schedule-task": "日程任务",
    "app": "获取应用", "kada": "咔哒下载", "bit-pouch": "比特口袋下载", "wallpaper": "屏保与壁纸", "games": "游戏大厅",
    "bit-pouch-tools": "比特口袋工具箱", "bit-pouch-tools-json": "JSON 格式化旧入口",
    "bit-pouch-tools-markup": "标记语言格式化旧入口", "bit-pouch-tools-format": "格式化工具",
    "bit-pouch-tools-time": "时间工具", "bit-pouch-tools-markdown": "比特口袋 Markdown",
    "tools-gba": "掌机模拟器", "tools-flash": "Flash 播放器", "tools-light-lab": "光影实验室",
    "tools-json": "JSON 工具旧链接", "tools-codec": "编码解码", "tools-base": "进制转换",
    "tools-packet": "报文解析", "tools-subnet": "子网计算", "tools-hash": "摘要工具",
    "tools-generator": "生成器", "tools-time": "时间工具旧链接", "tools-regex": "正则表达式",
    "tools-text": "文本处理", "tools-ops": "运维工具", "tools-jwt": "JWT 工具", "tools-bit-pouch": "比特口袋入口",
    "games-petlink": "宠物连连看", "games-sudoku": "数独", "games-arrow-escape": "箭头出逃",
    "games-huarong": "华容道", "games-2048": "2048", "games-minesweeper": "扫雷", "games-cards": "纸牌大厅",
    "games-solitaire": "经典纸牌", "games-spider": "蜘蛛纸牌", "games-tetris": "方块游戏",
    "games-snake": "贪吃蛇", "games-homestead": "瓦舍炊烟", "games-pool": "台球旧入口",
    "games-chinese-checkers": "跳棋", "games-gomoku": "五子棋", "games-eight-ball": "八球台球",
    "games-mahjong": "麻将", "games-mahjong3d": "三维麻将", "games-ludo": "飞行棋",
    "games-doudizhu": "斗地主", "games-guandan": "掼蛋", "games-baohuang": "保皇", "games-gouji": "够级",
    "games-play": "掌机游戏播放", "games-flash": "Flash 游戏播放", "games-desktop": "桌面游戏",
    "games-web": "网页游戏", "games-freecell": "空当接龙", "games-embed-xiangqi": "中国象棋",
    "games-embed-reversi": "黑白棋", "games-embed-match3": "消消乐", "games-embed-bubble": "泡泡龙",
    "games-embed-trex": "小恐龙快跑", "games-embed-space-cadet": "三维弹球",
    "games-match": "游戏对局", "games-room": "游戏房间", "games-snake-match": "贪吃蛇对局",
}
TITLES.update({"settings-" + key: title for key, title in {
    "profile": "个人资料", "health": "健康设置", "privacy": "账号与家庭安全", "family": "家庭设置",
    "pointsRule": "积分规则", "ai": "AI 设置", "backup": "备份", "content": "首页内容", "media": "媒体设置",
    "storage": "存储管理", "appearance": "外观与显示", "features": "功能开关", "capabilities": "设备能力",
    "client": "客户端", "daily": "每日内容", "weather": "天气设置", "theme": "主题", "light": "光影",
    "display": "显示模式",
}.items()})


def cell(folder, report_dir, mode, name, ios=False):
    if folder is None:
        return None
    directory = folder / mode
    sidecar, image = directory / (name + ".json"), directory / (name + ".png")
    protected = name == "vault"
    flags = []
    if ios and protected:
        if image.exists() or not sidecar.is_file() or sidecar.is_symlink():
            return None
        if sidecar.read_bytes() != b'{"protected":true,"checked":true}':
            return None
        return {"flags": [], "protected": True}
    if not ios:
        if not sidecar.is_file():
            return None
        record = json.loads(sidecar.read_text(encoding="utf-8"))
        if record.get("mode") != mode or record.get("page") != name:
            raise ValueError(f"{mode}/{name} 元数据不匹配")
        flags = [v if v in REVIEW_FLAGS else "复核" for v in record["flags"]]
        protected |= bool(record.get("protected"))
    if protected:
        return {"flags": flags, "protected": True} if not ios else None
    if not image.is_file():
        return None
    target = image.resolve()
    if not target.is_relative_to(folder.resolve()):
        raise ValueError("证据路径不能指向采集目录之外")
    # 相对链接便于一起移动目录。文件地址不能指向远程主机。
    url = quote(Path(os.path.relpath(target, report_dir)).as_posix(), safe="/")
    return {"flags": flags, "url": url}


def comparison_grid(web, android, ios, webkit, parent, key):
    groups = []
    for mode in MODES:
        apple = mode.replace("phone-", "iphone-").replace("tablet-", "ipad-")
        row = [cell(web, parent, mode, key), cell(android, parent, mode, key)]
        if webkit:
            row.append(cell(webkit, parent, apple, key))
        if ios:
            proof = cell(ios, parent, mode, key, True)
            # 兼容早期不检查保险箱的归档，仅收到有效状态时标为已检查。
            row.append({"excluded": True, "flags": []} if key == "vault" and not proof else proof)
        groups.append(row)
    if webkit:
        for shade in ("dawn", "dusk"):
            groups.append([cell(web, parent, "desktop-" + shade, key), cell(webkit, parent, "mac-" + shade, key)])
    return groups


def generate(web, android, ios, output, webkit=None):
    output.parent.mkdir(exist_ok=True, parents=True)
    rows = []
    for group, pages in PAGES.items():
        for key in pages:
            if not re.fullmatch(r"[a-zA-Z0-9-]+", key):
                raise ValueError("页面代号无效")
            grid = comparison_grid(web, android, ios, webkit, output.parent, key)
            rows.append({"title": TITLES.get(key, key), "id": key, "group": GROUPS[group], "grid": grid})
    stamp = html.escape(datetime.now().strftime("%Y-%m-%d %H:%M"))
    payload = json.dumps(rows, ensure_ascii=False, separators=(",", ":")).replace("<", r"\u003c")
    page = TEMPLATE.replace("__STAMP__", stamp).replace("__IOS__", json.dumps(ios is not None))
    page = page.replace("__WEBKIT__", json.dumps(webkit is not None)).replace("__ROWS__", payload)
    output.write_text(page, encoding="utf-8")
    print("本机对照索引", output, len(rows), "页")


TEMPLATE = r"""<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src 'self' file:; base-uri 'none'; form-action 'none'">
<title>ihomy · 多端页面对照</title>
<style>
*{box-sizing:border-box} :root{font:14px/1.5 system-ui,"PingFang SC","Microsoft YaHei",sans-serif;
--base:#f3f1ea;--card:#fdfcf8;--ink:#35332b;--muted:#6d685a;--line:#e1ded2;--leaf:#496447;--wash:#e5eddf;--mark:#9b520f}
body{margin:0;background:var(--base);color:var(--ink)}button,select,input{font:inherit;color:inherit}
button,select{cursor:pointer}button,input,select{padding:7px 11px;background:var(--card);border-radius:8px;border:1px solid var(--line)}
button:not(:disabled):hover{background:var(--wash);color:var(--leaf)}button:disabled{opacity:.5;cursor:default}
button[aria-pressed=true]{color:var(--card);background:var(--leaf);border-color:var(--leaf)}
:focus-visible{outline:2px solid var(--leaf);outline-offset:2px}
aside{position:fixed;inset:0 auto 0 0;width:230px;background:var(--card);padding:22px 14px;display:flex;flex-direction:column;border-right:1px solid var(--line)}
strong{font-size:20px;letter-spacing:-.7px;color:var(--leaf);padding-left:9px}strong span{color:var(--ink);font-weight:550;font-size:15px;letter-spacing:0;margin-left:10px}
aside input{margin:20px 2px 6px}aside select{margin:0 2px 8px}label,small,p,output{color:var(--muted);font-size:12px}
label{display:flex;gap:6px;align-items:center;margin-bottom:12px;cursor:pointer}input[type=checkbox]{accent-color:var(--leaf)}
nav{overflow:auto;flex:1;padding-right:2px;scrollbar-width:thin}nav h3{margin:16px 9px 5px;color:var(--muted);font-size:12px;font-weight:500}
nav button{display:flex;align-items:center;gap:5px;border:0;text-align:left;width:100%;margin-bottom:2px;overflow-wrap:anywhere;line-height:1.55}
nav button[aria-current=page]{background:var(--wash);color:var(--leaf);font-weight:650}nav button i{margin-left:auto;color:var(--mark);font-style:normal;font-weight:700;font-size:13px}
main{margin-left:230px;padding:24px clamp(14px,2.1vw,38px)}header,.modes,.controls,figcaption,.title{display:flex;align-items:center;gap:8px;flex-wrap:wrap}
header{justify-content:space-between;margin-bottom:16px}h1{font-weight:640;font-size:24px;letter-spacing:-.4px;margin:0}code{color:var(--muted);font-size:12px}
.controls{margin:8px 0 0;border-top:1px solid var(--line);padding:11px 0 6px}.controls output{margin-right:auto}.controls button{padding:5px 12px}
section{display:grid;grid-template-columns:repeat(var(--cols),minmax(0,1fr));gap:16px;align-items:start}
figure{margin:0}figcaption{font-weight:620;font-size:15px;height:auto;min-height:40px;padding:8px 0}figcaption small{margin-left:auto;font-weight:430}
figure .note{color:var(--mark)}figure img{display:block;width:100%;height:auto;border-radius:10px;box-shadow:0 1px 5px #34200016}
figure a{display:block}figure div{border:1px dashed var(--line);text-align:center;min-height:180px;padding:58px 9px 12px;border-radius:10px;color:var(--muted)}
main>p{margin-top:22px;max-width:980px;line-height:1.8}aside>small{margin:13px 10px 0}p b{font-weight:610;color:var(--ink)}
@media(max-width:980px){aside{width:192px}main{margin-left:192px}.tablet{grid-template-columns:1fr}section:not(.tablet){grid-template-columns:repeat(2,minmax(0,1fr))}}
@media(max-width:690px){aside{position:relative;width:auto;padding:12px 14px}nav{max-height:155px}aside input{margin-top:9px}main{margin-left:0;padding:14px}section,section:not(.tablet){grid-template-columns:1fr}figure img{max-width:560px}}
@media(prefers-color-scheme:dark){:root{--base:#1a1d1b;--card:#242825;--ink:#ece8dd;--muted:#b7b4ab;--line:#404840;--leaf:#b8d6a5;--wash:#344331;--mark:#f2bd78}}
</style></head>
<body><aside><strong>ihomy<span>页面对照</span></strong>
<input type="search" aria-label="搜索页面" placeholder="查页面或代号" id="search">
<select id="group" aria-label="页面分组"><option value="">全部分组</option></select>
<label><input type="checkbox" id="pending">只看需复核项</label><nav aria-label="页面清单"></nav>
<small>报告生成 · __STAMP__</small></aside>
<main><header><div class="title"><h1></h1><code></code></div><div class="modes" aria-label="设备与配色"></div></header>
<div class="controls"><output aria-live="polite"></output><button id="prev">上一页</button><button id="next">下一页</button></div>
<p id="scope" hidden></p><section></section><p><b>检查范围</b>　浏览器与 Android 使用隔离测试家庭。iPhone、iPad 应用在 Apple 模拟器中运行，采用固定响应。WebKit 列使用相应设备的视口和输入方式，不代表真机 Safari。各端包含各自的系统栏和安全区，平板方向可能不同。保险箱不留图。采集状态不代表已完成全部交互测试。点击图片打开原图，用左右方向键翻页。</p>
</main><script>
const data=__ROWS__, hasWebKit=__WEBKIT__, hasIos=__IOS__;
const $=s=>document.querySelector(s), modes=['手机 · 浅色','手机 · 深色','平板 · 浅色','平板 · 深色'];
if(hasWebKit)modes.push('桌面 · 浅色','桌面 · 深色');
const saved=location.hash.slice(1).split('/');
let mode=Math.max(0,Math.min(modes.length-1,Number.parseInt(saved[0],10)||0)),
    selected=data.find(d=>d.id===saved[1])||data.find(d=>d.id==='home'), list=[];
const el=(type,text)=>{const a=document.createElement(type);a.textContent=text;return a};
const flagged=row=>row.grid[mode].some(record=>!record||record.flags.length);
for(const s of new Set(data.map(d=>d.group)))$('#group').add(new Option(s,s));
modes.forEach((s,i)=>{const b=el('button',s);b.onclick=()=>{mode=i;render(true)};$('.modes').append(b)});
function render(scroll){
  const q=$('#search').value.toLowerCase(),group=$('#group').value;
  list=data.filter(d=>(!group||d.group===group)&&(!$('#pending').checked||flagged(d))&&
     (d.title+' '+d.id).toLowerCase().includes(q));
  if(!list.includes(selected))selected=list[0];
  const nav=$('nav'),section=$('section'),index=list.indexOf(selected);
  const old=nav.scrollTop;nav.replaceChildren();section.replaceChildren();
  $('.modes').querySelectorAll('button').forEach((b,i)=>b.setAttribute('aria-pressed',String(i===mode)));
  let last='';
  list.forEach(row=>{
    if(last!==row.group){last=row.group;nav.append(el('h3',row.group))}
    const b=el('button',row.title);
    if(row===selected)b.setAttribute('aria-current','page');
    if(flagged(row))b.append(el('i','!'));
    b.onclick=()=>{selected=row;render(false)};
    nav.append(b);
  });
  nav.scrollTop=old;
  if(scroll)nav.querySelector('[aria-current]')?.scrollIntoView({block:'nearest'});
  $('h1').textContent=selected?.title||'没有匹配项';$('code').textContent=selected?.id||'';
  $('#prev').disabled=index<=0;$('#next').disabled=!selected||index>=list.length-1;
  $('output').textContent=(index+1)+' / '+list.length+'　当前列表需复核 '+list.filter(flagged).length+' 项';
  const notes={
    'settings-capabilities':'设备能力仅在原生应用中开放。浏览器沿用常规设置页。',
    'settings-client':'客户端设置仅在原生应用中开放。浏览器沿用常规设置页。',
    'kada':'咔哒独立记忆外观。这里分别核对像素 CRT 的浅色和深色。',
    'app':'入口根据平台显示安装指引、安装状态或安卓安装包。',
    'wallpaper':'壁纸有独立的自动配色。检查时固定为当前明暗模式。',
    'vault':'仅记录页面是否进入了保护状态。没有采集保险箱内容。'
  };
  const note=selected ? notes[selected.id] : '';
  $('#scope').hidden=!note;$('#scope').textContent=note||'';
  if(!selected)return;
  const device=mode<2?'iPhone':'iPad',rows=selected.grid[mode];
  const names=mode>=4?['PC · Chromium','Mac · WebKit']:['Web · Chromium','Android'];
  if(mode<4&&hasWebKit)names.push(device+' · WebKit');
  if(mode<4&&hasIos)names.push(device+' · 应用');
  section.className=mode>=2?'tablet':'';
  section.style.setProperty('--cols',mode>=2?2:names.length);
  const mark='#'+mode+'/'+selected.id;
  if(location.hash!==mark){
    try{history.replaceState(null,'',mark)}catch{/* 某些本机文件浏览器禁止修改地址。 */}
  }
  names.forEach((s,i)=>{
    const rec=rows[i],fig=el('figure',''),caption=el('figcaption',s);
    const status=el('small',rec?.flags.length?rec.flags.join(' · '):rec?.excluded?'不采集':rec?(rec.protected?'仅检查状态':'已采集'):'未采集');
    if(!rec||rec.flags.length)status.className='note';caption.append(status);fig.append(caption);
    if(rec?.url){
      const a=el('a','');a.href=rec.url;a.target='_blank';a.rel='noopener';
      const img=el('img','');img.alt=s+' '+modes[mode]+' '+selected.title;img.src=rec.url;
      img.onerror=()=>a.replaceWith(el('div','本机截图已移走'));a.append(img);fig.append(a);
    }else fig.append(el('div',rec?.protected||rec?.excluded?'受保护页面，不保存截图':'暂无对应截图'));
    section.append(fig);
  });
}
function step(n){const item=list[list.indexOf(selected)+n];if(item){selected=item;render(true)}}
$('#search').oninput=()=>render(false);
$('#group').onchange=$('#pending').onchange=()=>render(true);
$('#prev').onclick=()=>step(-1);$('#next').onclick=()=>step(1);
document.addEventListener('keydown',e=>{if(/INPUT|SELECT/.test(e.target.tagName)||e.altKey||e.ctrlKey||e.metaKey)return;
  if(e.key==='ArrowRight')step(1);if(e.key==='ArrowLeft')step(-1)});
render(true);
</script></body></html>"""


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--web", type=Path, required=True)
    parser.add_argument("--android", type=Path, required=True)
    parser.add_argument("--ios", type=Path, help="可选，按 phone-dawn 等模式整理的 iOS 截图目录")
    parser.add_argument("--webkit", type=Path, help="可选，WebKit 手机、平板与桌面目录，配合 Web 下的 desktop-dawn 和 desktop-dusk")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    generate(args.web, args.android, args.ios, args.output, args.webkit)
