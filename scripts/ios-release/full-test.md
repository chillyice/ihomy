# ihomy 全功能家庭测试与 Apple Watch

**V19.54 源码验收单**　2026-12-29。Windows 可以检查接口、授权规则、工程输入和 Web 构建。以下 13 项的 Apple SDK 编译、实际签名、真机运行和商店审核均待验证。已有 TestFlight 记录对应其他构建。

## 如何选择测试包

| 选择 | 工程与内容 | 验收方法 |
| --- | --- | --- |
| 手机和平板 | [project.yml](../../frontend/ios-native/project.yml) 保留主应用、组件、分享和两组测试。含 P1–P8 与 W0。手机最低 iOS 17。 | 在没有手表或手表签名未就绪时可先测。iOS 18 起增加系统控制和腕上紧凑布局。 |
| 配对手表 | [project-watch.yml](../../frontend/ios-native/project-watch.yml) 叠加 watchOS 10 起的伴侣 App 与表盘。主应用定义 `IHOMY_WATCH`，同时保留手机版全部入口。 | 同一台 iPhone 与配对手表安装。登录日常测试家庭，在「设置 → 手机客户端 → Apple Watch」打开「连接当前家庭」。需要时分别打开两种表盘显示项。 |

推荐以**含手表的工程**做一次完整配对验证。两份工程共用主应用 ID，不能同机并存。V19.54 原标签的工作流只生成手机工程。后续构建准备提交增加了默认关闭的 `with_watch`，选择手表时请核对实际提交与[Apple 后台清单](apple-setup.md)。不要在现有家庭成员的手机上覆盖安装未经验证的版本。

### 13 项逐项验收

准备两个相互独立的日常测试家庭、两个合成成员和一个独立审核实例。在隔离环境内完成以下检查。进场时记录提交、构建号、系统版本和设备，离场时逐项记录通过、失败或受阻原因。只留脱敏结果。

| 项目 | 从哪里开始 | 操作与预期 |
| --- | --- | --- |
| P1 通知 | [本地提醒](../../frontend/ios-native/Ihomy/Core/System/ReminderNotice.swift) | 创建今天可完成的提醒或任务。在锁屏检查通用文案。解锁后点完成，核对内容并确认，多次点只完成当日一次。稍后提醒使用原标识，10 分钟后须仍在当天 06–22 时段。切家、改期、只读分享和失效提醒不写入。日常 APNs 仍只负责通用提示与打开。 |
| P2 快捷指令 | [家庭操作](../../frontend/ios-native/Ihomy/Core/System/FamilyActionIntents.swift) | 试「添加采购项」和「查看今天的安排」。核对家庭名和编号，归属有误就取消并回手机切家。重复添加先读待购项。语音回复只读数量与下一项时间。「预填账目」核对账本、账户及金额，取消不记账，换号和超时不能取回旧草稿。 |
| P3 系统控制 | [控制中心入口](../../frontend/ios-native/IhomyWidgets/FamilyControls.swift) | 把扫一扫、记一笔、厨房计时加入控制中心、锁屏或支持的操作按钮，分别测冷启动、锁定和前台。取消不写入。iOS 17 使用原入口。 |
| P4 照片 | [备份队列](../../frontend/ios-native/Ihomy/Core/System/PhotoBackupManager.swift) | 在测试相册开启备份，观察文件传输和服务器已确认数量。测试断网、切后台、暂停、继续、单项重试和重复分享。暂停后未确认文件可能从头传。旧回执不得计入新家庭。保留系统分享收件和主应用确认导入。 |
| P5 识别和搜索 | [设备识别](../../frontend/ios-native/Ihomy/Core/System/FamilyScanView.swift) | 用收据核对合计、实付、冲突数字和取消。识别后仅预填。扫码只接受受支持的家庭标签，点选后进入已有一碰即达。物品关键词经确认才查询。Spotlight 只查扫一扫、厨房计时、今日安排、购物清单，退出后检查清理。 |
| P6 iPad | [相册拖放](../../frontend/ios-native/Ihomy/Features/Album/AlbumDropTarget.swift) | 从照片或文件拖入可写相册，确认目标与数量。一次最多 12 张、合计 48 MiB，测试超限、非图片、取消、切家、失败和部分成功。试窄分栏、⌘U、方向键、Esc、回到原照片、放大字体、VoiceOver 和减少动态效果。 |
| P7 健康 | [本人七日回顾](../../frontend/ios-native/Ihomy/Features/Health/PersonalWeekReview.swift) | 本人展开步数与睡眠的七日变化。检查缺日、零值、来源和同日多设备。活动取最新记录，睡眠按天及来源汇总后取最长来源，保留其午睡。该规则避免跨来源直接累加，不能推断不同来源互补的睡眠区间。分享快照不加本人来源明细，不触发表盘展示或 AI 发送。 |
| P8 通话和播放 | [网页状态桥](../../frontend/src/native/callDisplay.js) | 从原生聊天进入通话，验证接通、静音、挂断、网络中断、关闭页面和退出后的实时活动。只接纳受信任的通话主页面。普通网页、子框架和审核实例不触发。保留原播放器，逐项试画中画、AirPlay、音频中断和恢复，尚无设备结论。 |
| W0 腕上实时活动 | [紧凑布局](../../frontend/ios-native/IhomyWidgets/AdaptiveTimerFace.swift) | iOS 18 与 watchOS 11 起用厨房计时和用餐提醒检查智能叠放、抬腕、到时、取消与点按返回。小尺寸只显示类型和计时。与伴侣 App 的 W1–W4 分开验收。 |
| W1 今天 | [手机代理](../../frontend/ios-native/Ihomy/Core/System/FamilyWatchPanel.swift) | 看下一项，确认完成。检查同日可操作项目、修改标题或时刻、重复点按、跨天、退出及移除成员。超出 48 项在手机查看。 |
| W2 采购 | [购物清单](../../backend/src/main/java/com/ihomy/service/WishService.java) | 手表听写并确认新增，两位成员同时标为已买。刷新其他客户端，已有、已买、已放弃、改名、私密或跨家项目不得被重新覆盖。旧服务未提供购买接口时提示核对，不转普通编辑。 |
| W3 跟做 | [手机跟做窗口](../../frontend/ios-native/Ihomy/Features/Kitchen/KitchenRecipeFollow.swift) | 手机打开菜谱，手表切上一步或下一步、加一分钟、确认结束。换菜、换步骤或换计时器后再点旧页不得误操作。无跟做时可调节当前独立倒计时。核对手机状态与响铃次数。 |
| W4 表盘 | [表盘时间线](../../frontend/ios-native/IhomyWatchGlance/IhomyWatchGlance.swift) | 初始只显示打开入口。分别授权数量、时间和两者，打开手表「今天」更新。测试圆形、单行和矩形、点按返回、时间已过、锁定、关闭与离线。表盘不写家庭名或事项正文。 |

## 隔离与保留范围

1. 日常家庭默认打开。试普通成员、只读分享、锁定、未同意新协议、换号和切家。快捷写入在续期及 401 重试后仍须检验会话。已送达服务器而未收到回执时，先刷新查结果，禁止自动重放。采购新增按手机本次操作和现有待购项去重，两台手机恰好同时新增同名内容仍可能产生两条。
2. 手表设置只保存在本次手机进程和家庭会话内，换号、切家或进程重启后需要重新开启。手机端检查配对、可达、数据保护和应用锁。新授权时间须由手表原样回传，旧读取不继承新授权。首次同步或撤权时可能需稍后点刷新。详情只留在内存，最长 90 秒并受跨日限制。写入使用一次性页面和行标识，手机不可达时不排队。
3. 表盘只在手表本地共享可选数字、时间及用于判断有效性的时间戳。有效期最多 15 分钟且不跨日。退出、锁定或切家清理时要测断连与重连。离线时清除消息和系统已渲染的画面可能延迟，不能承诺即时消失。手表不持有手机长期凭证，不独立访问日常或审核 API。
4. 从日常进入审核，断开审核服务，检查原生入口与独立网页演示均不回退到日常。反向切回再检查日程、照片、记账草稿、AI 授权、搜索、通知、通话活动和表盘。审核仅用合成数据，禁止真实家庭通知或审核数据进入另一实例。实际隔离验收按[工作区](workspaces.md)与[审核实例](isolation.md)执行。
5. 保留家庭协作、日程、记账、相册分享、厨房、健康、物品、智能家居、书影音、游戏、聊天与 AI 的既有准入。在手机按真实权限测试每个模块的进入、操作、返回和恢复。AI 复测普通授权、单独敏感授权与全部撤回，不把并行会话尚未提交的工作台计为交付。原游戏大厅及模拟器、部分游戏和工具、通话、安排一餐等按既有原生或网页路径测试，网页内容需要匹配版本。`ai-playground` 须实测网页接续。原有限制的家圃时光入口维持原规则。
6. Web 和 Android 使用原日程、愿望单及七日卡片，按原权限刷新核对结果。手机控制、Apple Watch 与表盘仅在 Apple 端提供。任何跨家访问、审核串联、未授权发送、重复记账、误上传、启动崩溃都阻止分发。W5 及其他可选项未排入。

## 如何复测

### Windows 和离线 Swift

每次从同一提交的干净副本复测，避免把别的会话带入候选。以下命令从仓库根执行。最后一条在有 Swift 及 Python 的 Linux 环境或 Mac 运行，使用临时 SwiftPM 目录，不依赖 Apple SDK。

```text
python -B -m unittest discover -s scripts/ios-release -p "test*.py"
python -B scripts/ios-release/check.py
python -B scripts/ios-release/system_capabilities.py
python -B scripts/ios-release/rehearse_push.py
node scripts/check-native-colors.mjs
python3 -B scripts/ios-release/verify-swift-logic.py
```

- Redis 演练沿用本机已缓存镜像和禁网容器。Web 在 `frontend` 内串行执行格式与 ESLint 检查、通话相关单测和 `npm run build`。同一时间只跑一次 Web 构建。
- Java 在 `backend` 内运行 `.\mvnw.cmd -B -o "-Dtest=HealthIngestJsonTest,HealthIngestServiceTest,HealthWeekTest,PushDispatchTest,PushRegistryTest,ReminderServiceTest,ScheduleServiceTest,ScheduleSourceProvidersTest,WishServiceTest" test`。新增购买操作复用原表和家庭角色，本批无数据库迁移。
- 已核对合并目标、图标、工程引用、隐私清单与模拟签名结构。Linux 上的纯逻辑 XCTest、Swift 语法解析和模拟连接不覆盖 UIKit、WidgetKit、App Intents、WatchConnectivity 或实际设备调度。

### Apple 后台与签名

- 核对既有 `top.ihomy.app`、手机组件、分享扩展和 `group.top.ihomy.app`。拟新增 `top.ihomy.app.watchkitapp` 及 `top.ihomy.app.watchkitapp.glance`，仅手表与表盘使用 `group.top.ihomy.app.watch`。需确认标识可用并配套签名与描述文件。伴侣标识须与实际手机主包一致。
- 默认签名配置未启用 APNs。按[推送与关联链接](push-links.md)单独核对 Push Notifications、Associated Domains、站点文件与 NFC 能力。启用推送时保留 `IHOMY_WATCH` 和 Release 的 `IHOMY_PUSH_FLAG=IHOMY_DAILY_PUSH`，核对 `IHOMY_RELEASE_ENTITLEMENTS`。只在日常环境启用远程推送。
- 版本以 `VERSION` 为准。五个交付包的市场版本和构建号须分别一致。实际构建号按 App Store Connect 已用记录核对。本地占位值不代表可上传号。

### 实际服务与阿里云

- 在获准后先准备隔离测试服务，配套 `PUT /wish/{id}/purchase`、本人健康报表附加字段和通话网页更新。原提醒完成及购物新增沿用已有接口。旧服务下不得以普通编辑替代购买操作。NFC、二维码、同号接续仍需对应网页、站点文件与以前版本的迁移。
- 核对日常与审核实例的数据源、文件、Redis、网络出口、通知通道和独立域名，审核实例禁止日常推送凭证与队列。App 备案、公安备案适用性及信息、存储地域、备份期限、隐私与支持网址需据实确认。上述事项不由本地脚本代办。

### Xcode 与配对设备

1. 在具备 iOS 与 watchOS 平台、运行时、Xcode 26 及 XcodeGen 的 Mac 上固定同一提交。优先从仓库根运行 `bash frontend/ios-native/verify.sh --with-watch`，无签名检查模拟器单测、设备 Release 编译和各层嵌入。模拟器单测使用回环测试地址。单测不覆盖手表界面。若只具备手机环境，运行不带参数的脚本。
2. 手工生成时在 `frontend/ios-native` 内执行 `xcodegen generate --spec project-watch.yml`。直接执行 `xcodegen generate` 会切回默认工程。核对 `Ihomy.app/Watch/IhomyWatch.app/PlugIns/IhomyWatchGlance.appex` 与手机的两个扩展。先用配对模拟器，再在指定隔离测试服务和设备上走上表。验证用安装包须先核对实际 API 配置，不能把默认域名当作测试服务。
3. 只有另行批准导出后才在 Mac 使用 `verify-distribution.py`。参数依次为已有导出目录、团队标识、市场版本、构建号及可选证书 SHA-1。含手表加 `--with-watch` 验五个包，普通模式验三个包。需要验收日常推送或关联域时分别加 `--apns`、`--app-prefix <实际前缀>`。统一收集设备问题再集中修复，不为每项单独发起构建。

依据可查 [Apple 系统控制](https://developer.apple.com/documentation/widgetkit/creating-controls-to-perform-actions-across-the-system)、[腕上实时活动](https://developer.apple.com/videos/play/wwdc2024/10098/)、[配对标识](https://developer.apple.com/documentation/bundleresources/information-property-list/wkcompanionappbundleidentifier)、[连接可达性](https://developer.apple.com/documentation/watchconnectivity/wcsession/isreachable)、[表盘组件](https://developer.apple.com/documentation/widgetkit/creating-accessory-widgets-and-watch-complications) 和 [XcodeGen 工程合并规则](https://github.com/yonaskolb/XcodeGen/blob/2.49.1/Docs/ProjectSpec.md)。
