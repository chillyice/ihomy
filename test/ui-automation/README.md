# UI 自动化(ui-automation)

这里保存 Web 与原生端的页面对照方法、采集脚本和脑图交互用例的历史截图。多端检查使用[本机隔离实例](../automation/README.md)的虚构账号。本机批量结果放在 Git 忽略的目录或临时目录。GitHub Actions 只为合成数据生成短期对照产物。不得上传账号文件、真实照片、认证信息或无障碍树。

## 目录

```
ui-automation/
├── README.md                 # 本文件:方法 + 证据规范
├── native_pages.json         # 各端共用的页面、参数和别名
├── matrix_fixture.py         # 仅允许回环地址的虚构实例及步数分享样本
├── android_matrix.py         # ADB 前台校验、无障碍树、屏幕恢复和新增 ANR 检查
├── check_android_live.py     # 反复切换前后台，检查进程、启动编号与应用异常
├── emulator_ready.py         # 模拟器开机后的连续响应检查
├── matrix_report.py          # 生成本机逐页对照索引
├── web_matrix.py             # 以 Chromium 和 WebKit 采集 Web 基准
├── editor_flows.py           # 交互、失败恢复、冲突和写请求检查
├── check_pwa.py              # 断开网络后复查前端缓存
├── ci_*.py、ci_*.sh          # GitHub 临时实例、模拟器与跨端响应回放
├── test_*.py                 # 离线回归
└── gui-test-screenshots/     # 脑图 GUI 自验证截图证据(23 张,MM-101~133)
```

## 手机和平板的浅色、深色对照

在仓库根执行。准备 Python 3、Playwright 的 Chromium、JDK 21、Android SDK 和 `ihomy34` AVD。默认本机实例的账号文件位于 Git 忽略的 `data/automation`。其他隔离实例用 `--instance` 指向相应目录，同时把命令中的端口替换为该实例的端口。测试脚本只允许 `127.0.0.1`、独立调试包和官方模拟器。

先完成本机实例初始化和检查，再编译调试包。编译和浏览器采集都结束后启动模拟器，避免在宿主内存不足时并发执行 Gradle、Vite 和冷启动。

```powershell
python -m pip install Pillow==12.3.0  # 安卓棋盘与跨平台色块检查
python -X utf8 -B -m unittest discover -s test/ui-automation -p 'test_*.py'
node scripts/check-native-colors.mjs
node scripts/check-native-tools.mjs
node frontend/ios-native/settings-icons.mjs --check
$pages = 'primary,family,content,toolkit,panels,more,standalone,embedded,game-pages,matches,players,links'
$qa = Join-Path $env:TEMP 'ihomy-ui'
python -X utf8 test/ui-automation/web_matrix.py --pages auth --output "$qa/w"
python -X utf8 test/ui-automation/web_matrix.py --pages $pages --output "$qa/w"

Push-Location frontend/android-native
.\gradlew.bat --max-workers=1 --no-parallel '-Pihomy.apiBase=http://127.0.0.1:15173/api' '-Pihomy.applicationId=top.ihomy.app.qa' :app:assembleDebug :app:testDebugUnitTest
Pop-Location
.\scripts\start-android.ps1 -RecoverSystemDialog
adb -s emulator-5554 reverse tcp:15173 tcp:15173
adb -s emulator-5554 install -r -t frontend/android-native/app/build/outputs/apk/debug/app-debug.apk
python -X utf8 test/ui-automation/android_matrix.py --pages auth --password-probe --output "$qa/a"
```

- 启动器在冷启动 AVD 前检查前台构建、CPU、分页和可用内存，连续三次满足条件才继续。本机 `ihomy34` 即便请求 2048 MiB，实测虚拟机仍使用 2560 MiB，渲染和虚拟化另占约 768 MiB，因此启动前至少预留 5376 MiB 可用内存。新开设备还要连续三次满足模拟器 CPU 负载要求。已经运行的设备直接检查实际响应，避免电脑繁忙时把可操作的模拟器误报为超时。不载入快照，也不清除 AVD 数据。Windows 采集脚本在切换尺寸前等待至少 1536 MiB 可用内存。冷启动应用前，确认桌面实际获得焦点、系统负载低于虚拟核数的 75%、ADB 在 2.5 秒内响应，且宿主可用内存连续三次至少 2048 MiB。只在已确认宿主容量足够时使用 `-SkipLoadCheck`。连续 65 秒满足开机完成、焦点有效、ADB 响应正常且没有新 ANR 或崩溃，才进入应用验证。可选的 `-RecoverSystemDialog` 仅对当前聚焦、来源核实的系统进程无响应框点「等待」。历史 `LAST ANR` 不代表当前卡死。
- Android 加 `--editor-probe` 后，在 `wish-shopping` 点按分类的展开、选择、收起与移除，在 `book-new` 检查金额加减和转账账户切换。操作只改本次未提交的表单，验证后按返回，记录中仅保留操作是否通过。
- 脚本默认打开交互式模拟器。只需要后台采集时再加 `-Headless`。登录前的测试从空白调试包开始，`--password-probe` 只输入临时样例，检查登录和注册的掩码、显示、隐藏及清空，不提交。使用本机清单中的虚构家长登录，首登按页面完成协议用例，然后执行下列命令。切换账号前退出调试包，保留正式应用的所有数据。
- 复现后台消息服务问题时，先在本机回环包 `top.ihomy.app.reviews26` 登录虚构家庭并开启后台消息提醒。保留 `adb reverse tcp:19482 tcp:19482` 端口映射，在应用前台运行 `python -X utf8 test/ui-automation/check_android_live.py`。默认 15 轮，每轮打开 11 次链接，隔轮回一次桌面。旧的系统服务事件不计入应用。要求进程与 `LiveService` 的 `lastStartId` 均保持不变，并且没有新增应用无响应或崩溃。`am start -W` 时间只表示系统处理导航的等待时间，页面内容仍要通过截图和可见控件复核。
- `--pages` 可填分组或单个页面，例如 `settings-storage,loan`。`--modes` 默认覆盖 `phone-dawn,phone-dusk,tablet-dawn,tablet-dusk`，手机 393×851、平板 1280×800 是逻辑尺寸。两端主题均默认暖居。`--resume` 跳过已经生成状态文件的项，重测失败项时指定其代号并省略该参数。在输出目录建立 `stop` 文件可在下一页前中断。
- Web 禁止访问外站、下载和播放音频。Android 采集前确认前台为目标包，离开后恢复原屏幕尺寸与密度。保险箱只记录检查状态。出现登录或协议拦截会中止业务页采集，应用有新增 ANR 或崩溃时报错。每页状态只描述本次采集结果，需继续并排核对内容、层次、滚动区、按钮、颜色及实际操作。
- iOS 的模拟器检查使用 `frontend/ios-native/IhomyTests/NativeLayoutTests.swift` 和本地模拟响应。GitHub Actions 分别运行 iPhone 与 iPad，将截图作为临时产物。对照同名页面时预留系统状态栏和安全区，明确区分模拟响应与联机验证。iPad 原生测试使用固定午后日表并启用窗影，iPhone 关闭该层。取色时单独检查工具样本，选择其他工具后应按设备恢复。自动屏保和光影的开关互相独立。

```powershell
python -X utf8 test/ui-automation/android_matrix.py --pages $pages --output "$qa/a"
python -X utf8 test/ui-automation/matrix_report.py --web "$qa/w" --android "$qa/a" --output "$qa/report.html"
# 仅移除本次测试创建的反向端口和专用测试包
adb -s emulator-5554 reverse --remove tcp:15173
adb -s emulator-5554 uninstall top.ihomy.app.qa
```

打开 `report.html` 查看同名页面。索引按分组、设备与模式筛选，左右方向键翻页。加上 `--ios "$qa/i"` 可并排显示 iOS 图，目录格式与 Android 相同，例如 `i/phone-dawn/login.png`。索引使用相对链接，转移证据时一起移动整组目录。

### 扩充浏览器、应用与桌面对照

当前清单包含 165 个页面入口，含同页不同参数和旧链接。手机、平板各有浅深两种模式。桌面对比 Chromium 和 WebKit 的 1440×900 视口。WebKit 的 iPhone、iPad 视口分别是 402×874 和 1032×1376。浏览器测试能检查 Web 的 Safari 兼容性，不能代替 macOS 安装 PWA、系统权限和实体设备验收。

还可在 GitHub Actions 的 **iOS Native compile check** 选择 `macOnly` 单独运行 macOS 系统 WebKit。勾选 `hosted` 时同批运行 Mac 和 iOS 内嵌页。Mac 任务使用同次构建的 Web 产物，仅连接回环地址，不更改浏览器标识。分别在浅色和深色下检查登录页、安装引导与折叠按钮、⌘K 打开与 Esc 关闭命令面板、帮助页和屏保登录。图形检查从 `/games/embed/space-cadet` 进入，让页面按实际流程加载并处理图形上下文中断。该步用 `--mac-desktop` 指定的本机虚构资料和协议响应，身份占位符无法用于登录。检查 Web Audio、交互落点和画布明暗像素分布，不保存采样值。键盘事件由脚本发送，产物 `ihomy-mac-webkit` 包含八张访客截图。真实 Safari 的“添加到程序坞”和系统授权仍需在 Mac 上验收。

在安装 Playwright 两个引擎且本机隔离实例就绪后，可在启动 AVD 前继续运行。登录前页面必须与业务页分开。编辑测试会拦截页面写操作，并检查提交内容和顺序，不向站外发送请求。

```powershell
$mobile = 'phone-dawn,phone-dusk,tablet-dawn,tablet-dusk'
$desktop = 'desktop-dawn,desktop-dusk'
$apple = 'iphone-dawn,iphone-dusk,ipad-dawn,ipad-dusk,mac-dawn,mac-dusk'
foreach ($group in @('auth', $pages)) {
    python -X utf8 test/ui-automation/web_matrix.py --pages $group --modes $desktop --output "$qa/w"
    python -X utf8 test/ui-automation/web_matrix.py --pages $group --engine webkit --modes $apple --output "$qa/w"
}
python -X utf8 test/ui-automation/editor_flows.py --modes "$mobile,$desktop"
python -X utf8 test/ui-automation/editor_flows.py --engine webkit --modes $apple
python -X utf8 test/ui-automation/check_pwa.py --instance data/automation
# 先把同一候选版本的 iOS 原生与内嵌截图按设备和明暗归入 i 目录
python -X utf8 test/ui-automation/matrix_report.py --web "$qa/w" --android "$qa/a" --ios "$qa/i" --webkit "$qa/w" --output "$qa/report.html"
```

- `editor_flows.py` 在 Chromium 和 WebKit 各运行三种设备视口，分别切换浅色、深色。每种组合覆盖下表 23 项，完整执行共 276 项。写请求在隔离环境中拦截并检查请求体，不能据此推断生产数据已落库。光影实验台优先通过 `WEBGL_lose_context` 触发真实丢失，缺少该扩展时会在日志标为 `event`。

| 入口 | 单项参数 | 主要检查 |
| --- | --- | --- |
| 个人资料 | `--pages settings-profile` | 模拟加载失败后重试、在线状态保存失败后回滚，核对头像裁剪、移除和标签写入失败提示。 |
| 健康导入 | `--pages settings-health` | 拒绝截断的 XML，预览 ZIP 中的 2,001 天合成数据，暂停后只重发未确认批次，关闭时中断请求。 |
| 健康分享 | `--pages health-shared` | 分别检查暂时无法访问时的重试，以及链接到期后的提示。 |
| 记账 | `--pages book-new` | 固定上海凌晨的时间，检查本地记账日期、金额步进和普通账目与周期模板的保存。账户和预算另查负余额、格式错误、清空字段、失败重试与保存后只重读。 |
| 购物清单 | `--pages wish-shopping` | 新增、去重和删除自定义分类，确认保存带上尚未回车的输入和选定的分享家庭。 |
| 物品定位 | `--pages item` | 首次请求失败后重试，在一楼和无底图的地下室之间切换，复核房间位置及比例。 |
| 脑图编辑 | `--pages mindmap-edit` | 检查首屏不写入，连续修改按版本顺序保存，遇到版本冲突时保留本地编辑。 |
| 日记编辑 | `--pages diary-edit` | 检查多图预览、涂鸦撤销以及图文编辑后的保存内容。 |
| 日记本 | `--pages diary-book` | 翻到照片页，验证四张照片的顺序、解码和显示尺寸。 |
| 博客编辑 | `--pages blog-edit` | 封面上传时禁用保存，移除封面后核对正文与可见性保持不变。 |
| 相册详情 | `--pages album-view` | 检查真实文件选择器、孤立短片、空回执、错误归属、重复记录、实况配对成功和共享只读状态。使用合成文件并拦截上传。 |
| 照片瀑布 | `--pages cascade` | 模拟首次请求失败，重试后点开照片、查看大图并返回，再检查减少动态效果时的静态布局。 |
| 影视详情 | `--pages cinema-item` | 请求播放地址，检查内嵌播放器和控制条，按退出键关闭。 |
| 接收分享 | `--pages share` | 拒绝不支持的文件后重新选择图片，预览期间不发起上传。 |
| 安装引导 | `--pages app` | 从登录进入安装页，检查不同平台的安装提示、Android 下载重试及计数地址。 |
| 光影实验台 | `--pages tools-light-lab` | 连续两次初始化失败后加载真实场景，模拟绘图上下文丢失，恢复后核对开窗角度和手动控制。 |
| 华容道 | `--pages games-huarong` | 选关后移动棋子，撤销、重做、演示和提示，第一关按提示实走到四步通关。 |
| 2048 | `--pages games-2048` | 检查首局保存、规则弹窗和快捷键隔离、键盘与滑动、撤销、刷新和不同规格独立存档。 |
| 俄罗斯方块 | `--pages games-tetris` | 核对 200 格棋盘、六个按键、暂存与落块，暂停后刷新再继续。 |
| 扫雷 | `--pages games-minesweeper` | 插旗和取消，首点安全，切换三种难度并确认最后一格可点击。 |
| 立体麻将 | `--pages games-mahjong3d` | 规则页不提前创建画布，初始化失败后保留选项，重试再检查手牌、渲染帧和视角切换。 |
| 内嵌画面恢复 | `--pages games-embed-space-cadet` | 用模拟画布检查能力提示、复制链接去掉查询参数、首次加载失败和绘图上下文丢失的重试，以及用户操作后的手动重载。 |
| Flash 播放器 | `--pages games-flash` | 加载失败后重试，确认只保留一个可用播放器。 |

- 2048 和扫雷在手机上额外创建 320 × 568 的独立视口。先等字体就绪、聊天按钮出现，再单独计时 6 秒检查布局。标题必须完整，返回、规格、新游戏、规则和聊天入口应保持同一行，中心点能命中各自控件。超时时查看日志中的实际坐标、宽高和命中结果，区分页面冷启动慢与按钮换行。另检查打开并收起聊天后棋盘仍可操作。
- 安卓使用[标题栏测量脚本](../../frontend/android-native/app/src/main/assets/game-chat-slot.js)给原生聊天按钮留位。浏览器可以用测试账号的宿主响应检查 `.gs-chat-slot` 的位置、旋转、规则弹窗与释放。`GameChatSlotTest` 覆盖窗口偏移、尺寸和路由边界。原生点击、长按录音、拖开、旧页面回退和系统返回仍需单独在安卓设备验证。
- [棋盘检查脚本](probes/board-ready.js)由浏览器、iOS、Mac 和安卓回环调试包共用。2048 检查格数、数字块、分数和操作按钮，华容道检查棋子、头像解码、出口和操作区。另用 [像素检查](board_pixels.py)识别华容道只显示木纹底板的截图。用旧图回放时单独标注版本与来源。
- `check_pwa.py` 使用 Chromium 的 Service Worker 和 CDP。先确认页面由 Service Worker 接管，再同时切断请求并覆盖浏览器联网状态，检查手动重试、离线返回缓存首页和恢复网络后重开原始路径。未加载过的登录页要显示提示，已输入内容的页面不能因此强制重载。
- 内嵌画面需报告引擎就绪、显式调整画布大小且真实绘制内容。Windows 上部分无头 WebKit 不提供 Web Audio，能力提示可单独验证，但不能把提示页计为可玩。正式对照依赖有音频接口的 WebKit，测试环境维持静音。
- 咔哒下载页的 CRT 主题与系统外观独立。浏览器和 Android 检查真实主题开关、主下载按钮与四项统计，iOS 在临时测试中设置两种 CRT 偏好后恢复原值。
- 壁纸使用本机独立明暗偏好。分别指定两种模式，检查时钟和三张卡片互不遮挡、相片实际解码、光影页面主控按钮露出且中心可点。iOS 原生布局测试临时设置壁纸偏好，测试结束恢复原值。
- Android 飞行棋单人页的 DOM 就绪后，另从设备截图检查墨绿桌面、米白棋盘、唯一圆心和单个掷骰按钮。手机棋盘重影、平板侧栏重复或画面残缺都标记为 `incomplete-board`，仍保留原图用于定位。
- 报告中的「已采集」只表示有对应图片或元数据。浏览器和安卓的异常需单独复查。保险箱只允许状态证明，iOS 保存固定的 `{"protected":true,"checked":true}`。不采集画面、标题、保险箱内容和密码，旧版缺少状态的结果显示「不采集」。
- 安卓宿主在 12 秒未绘制时提供手动重试，普通页面使用页头操作，75 秒未收到有效回调则终止本次加载。小游戏首页还要等本次绘制完成，核对分类名称、数量及首张卡片与“一起玩”按钮的点击落点。测试要确认本次进程、本次导航、最终路径、明暗、可见视口和指定控件。仅专用回环调试包 `top.ihomy.app.reviews26` 对 `http://127.0.0.1:19482` 发出这些检查信号。常规 `.qa` 包用于本机界面检查。正式包不暴露调试信号。
- 一致性脚本逐项核对 Web 色值、计量单位、城市、天气码和字体文件。改动和风天气字体时，同时检查 Android 字体、iOS 的 `UIAppFonts` 与 XcodeGen 资源路径。请保留对应授权文件。

### 截图取色

颜色工具的初始值是 `#4F8CFF`。采集完 `tools-color` 后可一次核对 Web、WebKit、Android 和 iOS 的 20 张原图，也可以只传要检查的平台目录。下面的 `w` 目录同时放有两种浏览器的结果。

```powershell
python -X utf8 test/ui-automation/check_screen_colors.py --web "$qa/w" --webkit "$qa/w" --android "$qa/a" --ios "$qa/i"
```

脚本只读首屏上方 35% 的区域，按原图 ICC 转为 sRGB，无配置时按 sRGB 读取。在缩略图中寻找连续 5×5 的实色色块，每个通道与目标值最多相差 2。缺图、读图失败、找不到色块均返回非零。它只核对预览用的基准蓝，无法判断所有主题色和布局是否正确。若数值异常，先排除转场、遮罩与窗影。再输入 `hsl(120 100% 50% / 0.5)`，确认原输入保留，HEX 行显示 `#00ff0080`。回到工具箱后进入单位换算，核对环境光影遵循原有设置。

### GitHub 上的验证与打包

| 工作流 | 可选项与检查范围 | 结果与边界 |
|---|---|---|
| `android-native-check.yml` | `layouts` 运行安卓和 Web，叠加 `webkit` 补齐 WebKit 与桌面。原生及内嵌组分开，开机后先检查系统响应 | 回环 APK 只用于隔离实例。`release` 额外生成未签名正式 APK，交付前离线签名并和已安装包核对证书 |
| `ios-native-check.yml` | 默认在 iPhone、iPad 运行原生布局与设置入口，iPhone 另跑单元测试、设备 Release 编译。`hosted` 单独运行同版本 Web 构建和合成接口回放 | 保留各模式截图。布局采集和设置点击之间重启一次模拟器。只有 XCTest 启动前的系统建连失败可重启同一台模拟器一次。断言、已启动的测试和应用崩溃都保留失败 |
| `ios-native-testflight.yml` | 手动触发，默认 `upload=false`。归档时在临时构建机本地签名，导出时由 Xcode 使用分发证书与 App Store 描述文件 | 下载前核验正式签名、三个组件的 App Group、版本与构建号。选择 `upload=true` 会直接向 App Store Connect 上传，需要独立授权 |

GitHub 验证使用临时 MySQL、Redis 和后端，只有前端绑定回环端口。iOS 的内嵌流程通过本机回放服务读取同一版本的合成响应，原生页使用固定测试数据。比较前核对提交号、运行号和产物摘要。除专用重试外，漏页、错误页、错误重定向、宿主无响应或应用崩溃都应查明原因。完整原图、屏幕方向、相同业务数据与视觉判断要分开记录。

## 脑图截图证据规范

- **命名**:`<模块前缀>-<用例号>_<要点>.png`,如 `m117_bold_applied.png`(模块=脑图,用例 MM-117,要点=加粗已应用)。
- **对应关系**:每张截图对应 `cases/功能测试用例.md` §32 的一条 MM 用例,用例号见文件名前缀。
- **入库要求**:证据截图是位图资产,归档即可,不需压缩(非 `frontend/src/assets` 装饰性资源,不入前端 bundle)。

## 用例与证据对照

| 用例段 | 用例号 | 证据 |
|--------|--------|------|
| 脑图 MM | MM-101~133 | `gui-test-screenshots/m1xx_*.png`(22 项通过 + 6 项留人工,详见 `cases/功能测试用例.md` §32.1) |

> 完整执行结果(API 15/15、GUI 22 过 / 6 留人工)与发现缺陷(BUG-5/6/7/8)见 `cases/功能测试用例.md` §32.1 及 `docs/变更归档.md`「脑图第四批」小节。

## 方法说明(如何做 UI 自动化)

1. **黑盒 GUI 驱动**:内置浏览器(IAB)1280×720 视口 + 截图管线,模拟真实点击/输入/滚动;无法覆盖的场景(原生文件选择框、原生确认框、下载文件内容核验、全屏 API、中文 IME 合成输入、beforeunload 原生框)一律**留人工点验**,在结果中显式标注,不在工具上死磕。
2. **API 先行**:可走接口的断言先用 API 自动化覆盖(见 `automation/`),GUI 只验证「渲染/交互可见效果」。
3. **证据必留**:每条 GUI 用例通过/失败都保留截图,文件名标注用例号,方便回归比对。

## 约定

- 新增模块的 GUI 截图,按模块建子目录或沿用 `<模块前缀>-<用例号>_<要点>.png` 命名,并在本 README「用例与证据对照」登记。
- 截图随用例走:用例改动/删除时同步增删对应证据。
