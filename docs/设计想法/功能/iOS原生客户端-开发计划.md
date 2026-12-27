# ihomy iOS 原生客户端开发计划

2026-12-25 决策：付费 Apple Developer 已就绪，iOS 端从 Capacitor WebView 壳转向独立原生 SwiftUI 客户端，目标是「完整家庭版全量原生」，不再把 Web 页面当作 iOS App 的主体。本计划是该任务的跨会话唯一排期与验收源，状态与差异回写本文件。

## 0. 已拍板的边界

| 决定 | 口径 |
| --- | --- |
| 产品范围 | 完整家庭版全量原生，按模块分期；不复刻商店首发的精简范围（精简版只约束 App Store 公开上架时的功能收窄，见 [iOS 上架与原生体验](iOS上架与原生体验-开发计划.md) §A2） |
| 工程位置 | 新建独立工程 `frontend/ios-native/`（XcodeGen 描述，App + 后续 Widgets / Share 扩展），与现有 `frontend/ios/` Capacitor 工程并行 |
| 旧通道 | `frontend/ios` 的个人试装、Web 热更、Android 共用 Web 包继续维护，不因原生版删除；原生版覆盖并上架后再决定是否退役 |
| 系统基线 | 最低 iOS 17.0；Xcode 26 / iOS 26 SDK 构建；iOS 26 直接用系统 Liquid Glass，iOS 17–25 用 `ultraThinMaterial` 近似，系统「降低透明度 / 减少动态效果」生效 |
| 后端 | 完全复用现有 REST / WS 接口与 `{code,message,data}` 响应（成功码 0）；不改服务端业务语义，只补原生需要的接口细节（如推送绑定） |
| 账号 | 与 Web / Android 共用同一业务账号与家庭；登录、续期、切换家庭、强制改密口径与 `frontend/src/stores/user.js`、`api/request.js` 一致 |
| 构建入口 | 本机 Windows 不能跑 Xcode，编译验收走 macOS GitHub Actions（`ios-native-check.yml`，仅手动触发）或有 Mac 时本地 Xcode |

## 1. 设计原则（Apple 模式）

- **原生优先**：SwiftUI + `NavigationStack` / `TabView`，系统导航手势、转场、上下文菜单、`PhotosPicker`、`ShareLink`、`Form`、`.searchable`、`.refreshable` 等原生交互替代 Element Plus 组件。只有游戏 / 模拟器等本身就是 Web 运行时的内容才使用 `WKWebView` 容器，那是内容边界而不是 App 壳。
- **系统入口是一等公民**：WidgetKit（今日 / 提醒 / 纪念日）、App Intents / 快捷指令、Live Activities（通话、厨房计时）、APNs 推送、Share Extension 收图、Universal Links、Keychain、Face ID / 系统密码填充、HealthKit（仅本人）按阶段接入。
- **视觉**：沿用三主题（暖居 / 光尘 / 流动玻璃）与晨暮两档，token 对齐 `frontend/src/styles/main.css`；原生壳层优先系统材质，流动玻璃在 iOS 26 直接调用 `glassEffect`，内容卡片用乳白半透 + 描边 + 高光，不对长列表逐卡模糊。**2026-12-25 调整**：先按 Web 暖居主题 1:1 复刻并保留手机 / 平板 / PC 的设备布局限制，流动玻璃主题暂缓，见 §4「暖居主题 1:1 复刻与设备布局」。
- **安全与会话**：access 2h、refresh 7d 使用即轮换；令牌只进 Keychain（`AfterFirstUnlockThisDeviceOnly`），轮换结果先落盘再继续；同一时刻只允许一次续期（单飞），401 只续期重放一次；必须改密令牌只放行改密与登出；家庭 / 内容可见性继续由服务端裁决，客户端不自行放宽。
- **可访问性**：动态字体、VoiceOver 标签、48pt 触控热区、减弱动效、降低透明度、深浅色分别校验。
- **版本与资源**：根目录 `VERSION` 仍是唯一来源；`Config/App.xcconfig` 的 `MARKETING_VERSION` 跟它同步并由 CI 校验；图片走 Assets 资源目录，不引入未登记依赖。

## 2. 技术架构

### 2.1 目录与分层

```
frontend/ios-native/
  project.yml                 # XcodeGen 工程描述（唯一工程源，生成 IhomyNative.xcodeproj）
  Config/App.xcconfig         # 版本号、API 基址、App Group、Bundle ID
  Ihomy/
    App/                      # IhomyApp、AppEnvironment、RootView
    Core/
      Config/AppConfig.swift
      Networking/             # HTTPClient、APIClient、APIEnvelope、APIError
      Auth/                   # SessionStore、KeychainStore、JWT、AuthModels
      Theme/                  # ThemeStore、ThemePalette
      DesignSystem/           # GlassSurface、PrimaryButton 等原生组件
      Models/                 # 按模块的 Codable DTO
    Features/
      Auth/                   # 登录、验证码、强制改密
      Main/                   # 五 Tab 主壳
      Home/                   # 首页聚合
      Me/                     # 资料、主题切换、退出登录
      Album/ Schedule/ Task/ Chat/ Ledger/ Health/ ...  # 按阶段落地
    Resources/                # Info.plist、权益文件、Assets、PrivacyInfo.xcprivacy
  IhomyTests/                 # 单元测试（不依赖 UI）
```

- App 层只做组合根：`AppEnvironment` 持有 `HTTPClient`、`SessionStore`、`APIClient`、`ThemeStore`，通过 SwiftUI `environment` 注入。
- Features 层按模块独立目录（View + Model），只依赖 Core，不互相直接引用；跨模块跳转走统一路由 / 深链。
- Core 层与原 `frontend/ios/App/App/IhomyShared.swift` 里与 Capacitor 无关的纯 Swift 逻辑（API 路径、共享容器读写、Widget 模型）可逐步移植，不编译 Capacitor 插件。

### 2.2 网络与会话

| 组件 | 职责 |
| --- | --- |
| `HTTPClient` | 无状态传输层：拼接基址、JSON 编解码、解析 `{code,message,data}`，非 0 抛 `APIError.business(code:message:)`，HTTP 错误抛 `.http`，业务失败透传服务端 `message` |
| `SessionStore`（`@MainActor @Observable`） | Keychain 读写、启动恢复、`login` / `fetchCaptcha` / `refreshAccessToken` / `changePassword` / `logout`；单飞续期 `refreshTask`；只对业务码 401 或 HTTP 401 清会话，断网保留会话 |
| `APIClient`（`@MainActor`） | 业务请求：发前经 `SessionStore.validAccessToken()` 预检续期；收到 401 时 `refreshAfterUnauthorized` 后重放一次；`/auth/*` 会话端点不走该流程 |
| `JWT` | 只读载荷解 `exp`，提前 30 秒判断过期；不能解析时交给 401 流程 |

- 基址从 Info.plist `IHOMY_API_BASE` 读取（xcconfig 注入，默认 `https://ihomy.top/api`），本地调试可在 `Config/Local.xcconfig` 覆盖。
- 文件 / 图片访问：后端 `/files/**` 既认 Cookie 也认 `Authorization`；原生图片加载统一走带 `Authorization` 的 `URLRequest`（后续实现自定义 `ImageLoader`，不把登录令牌拼进 URL）。
- 登录响应字段：`accessToken`、`refreshToken`（强制改密时后端不签发，归一为空串）、`expiresIn`、`user{ id, username, nickname, avatar, role, familyId, presenceStatus, mustChangePassword, isOps, permissions, bookLevel }`、可选 `shareToken`。
- 密码与令牌不进 UserDefaults / 日志 / 崩溃上报；错误提示只用 `BizException` 的 `message`。

### 2.3 主题与设计系统

- `ThemeStore` 持久化 `theme`（warm / guangchen / liquid）、`mode`（dawn / dusk）、`autoMode`，键为 `ihomy.theme` / `ihomy.mode` / `ihomy.autoMode`；`autoMode` 先按本地时间 06:00–18:00 为 dawn，后续接 `/public/sun-info` 对齐 Web 的日出日落。
- `ThemePalette` 从 `main.css` 的 `--color-bg / --color-card / --color-text / --color-brand / --color-danger / --color-warning / --color-green / --color-border / --leaf-*` 移植，深浅色按 `dawn / dusk` 切换。
- `GlassSurface`：iOS 26 `glassEffect(.regular, in: RoundedRectangle(...))`；旧系统 `.ultraThinMaterial` + 顶部高光描边；`accessibilityReduceTransparency` 时改实色底。
- 原生控件默认跟随系统，不自造下拉 / 键盘 / 日期选择器。

## 3. 信息架构与模块映射

原生底部五个 Tab：**首页 / 相册 / 日程 / 消息 / 我的**。首页与「我的」内提供全部模块入口（沿用 `navModules.js` 的 code → 路由映射，原生侧落成统一 `NativeRoute` 枚举 + `NavigationStack` 目的地映射；后续接 `sys_home_module` 远端顺序）。

| 模块 | 现有 Web 路由 | 原生阶段 | 关键接口 / 依赖 |
| --- | --- | --- | --- |
| 登录 / 验证码 / 强制改密 | `/login` | 0 | `GET /auth/captcha`、`POST /auth/login`、`PUT /profile/password`、`POST /auth/logout` |
| 我的（资料 / 主题 / 家庭切换 / 退出） | `/settings` 个人部分 | 0（资料 / 主题 / 退出）/ 1（家庭切换） | `GET /profile`、`POST /auth/families`、`POST /auth/family/switch` |
| 首页聚合 | `/home` | 1 | 首页聚合接口（对外公开+登录态两套） |
| 日程 / 提醒 / 计划 / 纪念日 / 任务 | `/reminder` `/plan` `/anniversary` `/task` | 1 | 日程与任务接口、`ScheduleSourceProvider` 口径一致 |
| 相册 / 照片 / 回收站 | `/album` | 1 | 相册/照片分页、上传（multipart）、回收站 |
| 成员 / 家庭 / 邀请 | `/member` | 1 | 成员与邀请接口 |
| 聊天 | `/chat` | 2 | WebSocket 复用鉴权与重连语义，前台 WS + 切后台断连 |
| 通知中心 / APNs | `/announcement` 等 | 2 | 站内 `family_notification` + 新增安装绑定接口 |
| 记账 / 贷款 / 愿望 | `/book` `/wish` | 3 | 账本档位 `bookLevel`、`BookPermissionService` 口径 |
| 物品 / 房屋 / 智能家居 / 健康 | `/item` `/iot` `/health` | 3 | 健康仅本人；跨家庭协作显式授权 |
| 博客 / 日记 / 树 / 亲友圈 | `/blog` `/diary` `/tree` | 3 | 富文本需原生渲染（Markdown） |
| 音乐 / 放映厅 / 图书 / 厨房 | `/music` `/cinema` `/library` `/kitchen` | 4 | 媒体播放与转码流；后台音频需额外能力 |
| 游戏 / 模拟器 / 瓦舍炊烟 / 家圃时光 | `/games/*` | 4 | 本身就是 Web 运行时，原生里用 `WKWebView` 容器承载 |
| 工具 / AI 助手 | `/tools` `/ai` | 4 | 纯前端工具可原生重写，长尾先用容器 |
| 运维 / 独立产品下载 / 回收站 | `/ops` 等 | 5 | 原生版不做运维入口；回收站随对应模块 |

## 4. 分阶段排期与验收

| 阶段 | 内容 | 完成标志 | 状态 |
| --- | --- | --- | --- |
| 0 · 工程与基础 | XcodeGen 工程、App 入口与组合根、主题 / 设计系统、HTTPClient / APIClient / SessionStore / Keychain、登录 + 图形验证码 + 强制改密、主 Tab 壳、首页与「我的」最小可用、单元测试、macOS CI 编译检查 | macOS CI 无签名模拟器编译 + 单测通过；真机 / 模拟器完成 登录 → 首页 → 切主题 → 退出 闭环 | 代码完成，待 macOS 编译验证：骨架、登录链路、主壳与单测已写入并通过静态校验与独立复核 |
| 1 · 家庭核心 | 首页聚合、日程 / 提醒 / 计划 / 纪念日 / 任务、相册（列表 / 查看 / 上传 / 回收站）、成员与家庭切换、设置 | 核心家庭日常（看今天、加日程、传照片、切家庭）全部原生完成；与 Web 端同账号数据一致 | 原生页面已写入，待 macOS 编译与真机对照：首页聚合、相册 / 照片 / 上传 / 回收站、日程 / 提醒 / 计划 / 纪念日 / 任务、成员 / 家庭 / 家庭切换、设置 / 资料 / 账号与数据 |
| 2 · 系统入口 | APNs 与通知中心、WidgetKit 四张卡、App Intents / 快捷指令、Share Extension 收图、Live Activities（通话 / 计时）、Deep Link | 真实设备验收通知、桌面卡片、分享收图、锁屏活动；扩展共用 App Group 与最小必要快照 | 客户端基础能力已写入，待真机与服务端补齐：WidgetKit 四张卡、Share Extension 收图、App Intents / 快捷指令、Live Activities（通话 / 厨房计时）、Deep Link 与通知路由、后台刷新、本地通知与每日天气；APNs 设备绑定接口与真实推送验收未做 |
| 3 · 生活模块 | 记账 / 贷款 / 愿望、物品 / 房屋 / 智能家居、健康（HealthKit 本人）、博客 / 日记 / 亲友圈 | 逐模块验收口径与需求 §4 一致，健康数据只读本人 | 原生页面已写入，待编译与逐模块验收：记账 / 贷款 / 愿望、物品 / 智能家居、健康（本人概览 / 睡眠 / 报告分享 / 敏感授权 / 导入令牌）、博客 / 日记 / 家族树 / 亲友圈；房屋与 HealthKit 原生写入未做 |
| 4 · 娱乐与工具 | 音乐 / 放映厅 / 图书 / 厨房、游戏与模拟器（Web 容器）、工具、AI 助手 | 原生容器内游戏正常；其余高频页原生 | 已接入鉴权 Web 容器：音乐 / 放映厅 / 图书 / 厨房 / 游戏 / 瓦舍炊烟 / 家圃时光 / 工具 / AI 助手 / 运维经 `WebModuleView` 承载并支持文件选择器；这些模块未逐个原生重写 |
| 5 · 上架 | 商店实例收窄、账号注销与家庭移交、隐私清单、TestFlight、提审材料 | 按 [iOS 上架与原生体验](iOS上架与原生体验-开发计划.md) §5 检查表通过 | 未开工 |

### 阶段 0 具体任务（本会话）

- [x] 计划文档与 §9.1 登记。
- [x] `frontend/ios-native/` XcodeGen 工程（`Ihomy` App + `IhomyTests`）、xcconfig、Info.plist、权益文件、Assets、PrivacyInfo。
- [x] Core：`AppConfig`、`HTTPClient`、`APIClient`、`APIError`、`APIEnvelope`、`JWT`、`KeychainStore`、`SessionStore`、`AuthModels`、`ThemeStore`、`ThemePalette`、`GlassSurface`。
- [x] Features：`LoginView`（账号 / 密码 / 图形验证码 / 错误提示）、`ForcePasswordChangeView`、`MainTabView`、`HomeView`、`MeView`（资料 / 三主题切换 / 退出）、占位模块页。
- [x] 单测：JWT 过期判断、响应包解包与错误码、登录 / 续期 / 401 重放的 `SessionStore` 行为（用 URLProtocol 桩）。
- [x] `.github/workflows/ios-native-check.yml`：macOS 26 + XcodeGen 生成 + 模拟器单测 + 真机架构无签名编译，仅 `workflow_dispatch`。
- [ ] 首次 macOS 编译通过并修完编译问题（需用户推送分支后在 Actions 手动触发，或到 Mac 上执行 `cd frontend/ios-native && xcodegen generate && xcodebuild ...`）。

### 阶段 1–4 实施记录与差异（2026-12-25，未升版，待 macOS 编译验证）

- **阶段 1**：`Features/Home` 首页聚合；`Features/Album` 相册列表 / 详情 / 上传 / 回收站；`Features/Schedule` 日程聚合、提醒、计划、纪念日、任务与编辑器；`Features/Member` 成员、家庭、邀请与家庭切换；`Features/Settings` 设置、资料、家庭成员标签、修改密码、账号与数据（注销 / 导出 / 协议）。支持端由 `Core/Routing`（`NativeRoute` 34 个目的地 + 深链）与 `MainTabView` 五 Tab 装入。
- **阶段 2**：`Shared/IhomyShared.swift` 提供 App Group、共享快照与 Widget / Live Activity 模型；`IhomyWidgets` 四张 WidgetKit 卡片；`IhomyShare` 分享扩展收图并写入 App Group 收件箱；`Core/System` 提供 `BackgroundRefresh`、`NotificationRouter`、`LiveActivityController`、本地通知与每日天气、快捷指令（App Intents）。`Info.plist` 已声明 URL Scheme、后台刷新、Live Activity、麦克风 / 本地网络用途。**差异**：APNs 服务端设备绑定与真实推送、HealthKit 原生采集与写入、App Intents 真机快捷指令验收未完成；Widget 数据依赖 App Group 快照，首次冷启动后才有内容。
- **阶段 3**：`Features/Book` 记账；`Features/Loan` 贷款；`Features/Wish` 愿望；`Features/Item` 物品；`Features/IoT` 智能家居；`Features/Health` 健康概览 / 睡眠 / 报告分享 / 敏感数据授权 / 导入设备令牌；`Features/Blog` 博客列表 / 详情 / 编辑 / 分类；`Features/Diary` 日记；`Features/Tree` 家族树；`Features/Circle` 亲友圈。**差异**：房屋（`house`）模块未单独成页；健康仅展示与分享服务端已导入数据，HealthKit 原生采集留待后续。
- **阶段 4**：`Core/Web/WebModuleView` 以带 Authorization 的 `WKWebView` 承载音乐、放映厅、图书、厨房、游戏 / 模拟器、瓦舍炊烟、家圃时光、工具、AI 助手与运维等 Web 运行时模块，注入主题与令牌，支持 Cookie 同步、下拉刷新、返回手势与系统文件选择器（`runOpenPanelWith`）。游戏、工具等高频页仍为 Web 运行时，未逐个原生重写。
- **阶段 5（上架）**：未开工，按《iOS 上架与原生体验-开发计划》§5 与商店实例收窄要求执行。
- **通用差异**：当前工作机为 Windows，所有 Swift 代码尚未经 Xcode / Swift 工具链编译，只做了括号配对、类型 / 调色板成员核对、后端接口字段对照、`project.yml` 解析等静态校验；`MARKETING_VERSION` 保持 `19.28` 与根 `VERSION` 一致，待首次 macOS 编译通过后再按版本规则升版。媒体播放、聊天与 WebSocket 的外网 / 真机行为、系统分享、Widget 与 Live Activity 刷新、健康与相册权限弹窗均需真机矩阵验收。

### 暖居主题 1:1 复刻与设备布局（2026-12-25，未升版，待 macOS 编译验证）

- **当前口径**：原生壳先对照 Web 暖居（warm）主题做 1:1 复刻，流动玻璃（liquid）主题暂缓；复刻时保留 Web 按设备与视口宽度分流的布局限制，不把桌面栅格直接塞进手机壳。
- **设备与视口限制**：
  - 手机（`idiom == .phone`）或窗口宽度 `≤768`：对应 Web `MobileLayout`，原生走 `MobileShellView`（按 `utils/mobileTabs.js` 解析五格、可自定义五槽与 72% 配置抽屉、半透页头 + 居中拍摄圆钮 + 3pt 指示条，游戏 / `route.meta.immersive` / 登录类隐藏底栏；根页 `home / more / me` 保活，子页走统一 `MobileNavigation` 路由与页头标题 / 叶绿定位点）。
  - 平板 / PC（`idiom != .phone` 且宽度 `>768`）且主题为暖居：对应 Web `WarmLayout` + `WarmHome`，原生走 `WarmDesktopShellView`（顶栏 + 230pt 侧栏 + 最大 1180pt 主区）与 `WarmHomeView`；其他主题仍走原五 Tab `legacyTabView`。
  - 暖居首页内部再按宽度分流：视口 `≤880` 对应 Web `@media (max-width: 880px)` 的堆叠态（单列全宽卡片、自然高度、小卡 `min-height 72`）；`>880` 为 12 列稀疏网格（`grid-auto-rows: 80`、`gap: 16`，默认布局 photos 8×6 / reminder 4×3 / feed 4×3 / anni 4×3 / finance 8×3 共 9 行）。
- **已落地（2026-12-25 续作，按 Web 源码逐段翻译）**：新增 `Core/DesignSystem/WarmTheme.swift`（暖居晨暮 token、纸纹 / studio / 纸面 / 书布承托面、`warmShadow`、纸卡九宫格与原生按钮样式）、`Core/DesignSystem/WarmHomeStore.swift`、`Core/System/DeviceLayout.swift`、`Features/Warm/`（`WarmHomeModels` / `WarmHomeModel` / `WarmHomeGrid` / `WarmHomeView` / `WarmHomeWidgets` / `WarmDesktopShellView`）与 `Features/Mobile/`（`MobileShellView` / `MobileTabBarView` / `MobileTabEditorView` / `MobileNavigation` / `MobileTabsStore` / `MobileQuickCapture` / `MobileHomeFeedView` / `MobileMeView` / `MobileMoreGridView` / `MobileFamilyCoverBanner`）；`Components.ihomyPageBackground` 在手机暖居下统一铺 Web `.mobile-sub-content` 的 studio 纸底，`RemoteImage` 对外部域名图片不带站内 Bearer，`ThemeStore` / `RoutingStore` / `AppEnvironment` 补齐主题主色、统一 `mobilePath`、移动端重置缓存与全局 toast；新增 `Morning*` 场景位图与预缩放 `PaintedCard*` 九宫格素材。暖居首页模型层补齐组件目录、游客隐藏、纸面材质、理财持仓汇总与户型图解析；组件逐项对照 `WeatherWindow.vue` / `PhotoCarousel.vue` / `FeedCards.vue` / `AnniCards.vue` 及收支、寻物（搜索 / 语音 / 户型图预览）、任务、愿望、今日、每日一图 / 知识、快捷入口等 SFC 重写；编辑态支持拖拽排序、右下角调整大小、点击组件切换同基样式菜单、移除、托盘添加与恢复默认。手机壳按 Web `MobileLayout.vue` / `MobileTabBar.vue` / `MobileTabEditor.vue` / `MobileHeader.vue` / `MobileHomeFeed.vue` / `MobileMePage.vue` / `MobileMoreGrid.vue` / `FamilyCoverBanner.vue` 与 `navModules.js` / `mobileTabs.js` / `mobileNav.js` 重写：默认五格与自定义保存、五槽预览互换、拍摄圆钮与加载态、底栏指示条 / 隐藏规则、根页保活与回首页回落、页头标题与未固定底栏时的叶绿定位点、动态流 / 我的 / 更多宫格 / 家庭封面与暖居纸面层次均按 CSS 数值对齐。继续保留本地 `ihomy:guangchen:home:v3` + 服务端 `/user-pref` 的 `home.warm.v3` 同步。
- **后端口径核对与修复**：对照源码核对了 `/public/home`、`/book/summary`、`/book/ledger`、`/public/daily-image`、`/public/daily-knowledge`、`/notification/unread-count`、`/user-pref`、`/plan/today` 的响应结构；修复 `WarmHomeStats.todayEvent` 误按 `Int?` 解码（后端为空或今日纪念日对象，会导致整包 `/public/home` 解码失败），改为可空 `WarmTodayEvent`。`RemoteImage` 对外部域名图片（如 Bing 每日一图）改用不带站内 Bearer 的 `env.http.rawData`，避免令牌外泄。
- **未做 / 已知差异**：①手机壳页头仍由系统导航栏承担（44pt、纯 `cardSecondary` 底），Web 页头为 48pt 高自绘组件 + 书布贴图 + 按压反馈，图标仍用 SF Symbols 近似 Element Plus 线性图标；②手机壳尚未复刻灵动岛品牌条、`LastDoingCard`「上次在…」、回顶按钮、PWA 安装提示、左右滑动切换根 Tab、语言切换行（原生日前固定中文）与日光效果行；快速拍摄直接调系统相机 / 相册而非 Web 取景弹层；聊天室未锁整屏高度，沿用原生滚动页；③暖居首页天气活窗使用 `Morning*` 位图近似 Web `WeatherWindow` 的日月光影动效，部分图形与页面切换过渡动画未逐条复刻；④除暖居首页、手机壳根页与列表外，下钻业务页（相册、日程、记账、成员等）只统一了暖居 studio 纸底、手机壳页头 / 底栏与基础卡片表面，页面内部仍按既有原生控件而非逐页对照 Web SFC 重写；⑤游客隐藏组件口径已补 `GuestHidden` / `canReadBook`；原生播放 / 阅读器不写 `recent.doing`，暖居桌面侧栏 `LastDoing` 仅能读取 Web 同款本机缓存；⑥流动玻璃主题暂缓。
- **验证（2026-12-25 续作）**：Windows 无 Xcode / Swift 工具链，未编译、未运行、未截图；本轮静态校验：`frontend/ios-native` 全部 87 个 Swift 文件去字符串 / 注释后括号配对 0 错误、顶层类型重名扫描仅命中嵌套 `CodingKeys` 等误报、UTF-8 无 BOM 且 LF、`git diff --check -- frontend/ios-native` 无空白错误、`project.yml` YAML 解析通过、已删除的 `QuickCaptureSheet` / 旧页头视图无残留引用、新增符号引用可解析。需在 macOS 上用 Xcode / CI 编译并通过模拟器 / 真机按 iPhone 与 iPad 视口逐屏对照 Web 暖居截图验收。

### 全量页面原生翻译补完、AI 助手与壁纸页（2026-12-26，未升版，待 macOS 编译验证）

- **当前口径与真实范围**：继续按 Web 暖居（warm）主题 1:1 翻译剩余业务页面，不新增占位页或 WebView 冒充原生。`Core/Routing/WebRouteResolver.swift` 统一解析 Web 路径与旧路径重定向，`RouteDestination.swift` 68 个原生目的地全部有对应视图（`Features/Shared/ModulePlaceholderView.swift` 已删除）；工程现为 246 个 Swift 文件（Ihomy + Shared）。游戏 / 模拟器入口、瓦舍炊烟（`/games/homestead`）、家圃时光（`/games/garden`）、工具长尾页与 BitPouch 在线工具等仍按既定 Web 运行时边界走 `WebModuleView`（带 Authorization 的 WKWebView），并非原生重写。
- **AI 助手**：新增 `Features/Chat/AssistantModels.swift`、`AssistantSupport.swift`、`AssistantStore.swift`、`AssistantConversationView.swift`，并在 `ChatRootView.swift` 接线：联系人栏顶部「AI 助手」入口（资格判定与待确认角标）、选中态、会话标题 / 状态、`/chat?target=assistant` 深链消费、离开时清理助手会话；接口接 `/ai/assistant/status`、`/conversation`、`/actions/pending`、`/confirm`、`/cancel`、`/chat`、`/transcribe`（multipart `file` 上传 `voice.wav`，独立 150s 超时与 401 续期重放），动作确认卡、Markdown 复用 `BlogMarkdownParser/Inline`，语音用原生 AVAudioRecorder 录 16kHz / 16bit / 单声道 WAV（上限 60 秒）。
- **壁纸页 `/wallpaper`**：新增 `Features/Standalone/WallpaperView.swift`，按 Web `Wallpaper.vue` 翻译独立沉浸页：独立主题偏好 `ihomy:wallpaper:theme:v1`（默认暖居）、时钟 + 日期 + 家庭成员 / 天气环境层、天气 AI 生图底图（`WeatherBackgroundStore`）、照片 6 秒轮播（左右导航、圆点 / 计数、说明、暖居纸册页书脊造型）、10 个可启停并拖拽的小组件（照片轮播、纪念日、待办、家庭动态流、家庭计划、提醒事项、本月收支、积分签到、今日菜谱、健康）、组件面板与 `/user-pref` 的 `wallpaper.widgets` 同步、位置键 `ihomy:wallpaper:widget-pos:v1`、角落控件 2.2 秒自动淡出 / 面板打开 15 秒、未登录一次性登录卡（图形验证码刷新）与登录后 10 分钟刷新；在 `RouteDestination.swift` 中手机壳隐藏系统导航栏，由角落控件提供返回。
- **已知差异（务必如实）**：
  - Windows 无 Xcode / Swift 工具链，本轮未编译、未运行、未截图；仅做静态校验（见下），不能宣称 1:1 已验收成功。
  - 壁纸页自动晨暮暂按本地 06:00–18:00 近似，未接 `/public/sun-info` 日出日落；界面固定中文，无 Wallpaper Engine 查询 / 属性桥 / 令牌 hash 交换；未接 Web `SunLightLayer` 日光光影层；照片 / 头像等由 SwiftUI 重绘近似，未逐像素比对；小组件窄屏与矮视口采用固定像素定位并仅做边界 Clamp，真机上可能重叠，待调；登录卡用原生 SecureField 与验证码图，非 Web 弹层样式。
  - AI 助手：语音为按住录音、松手结束的混合交互，长按自动发送、键盘 Return 拦截、Markdown 细节、长列表滚动锚点、按钮开关粒度与浮球右侧内边距与 Web 存在差异；AVAudioRecorder 权限与后端语音兼容性未真机验证；除转写外其他接口沿用默认 20 秒超时。
  - 2026-12-25 已记录的差异（手机壳页头权限系统导航栏、灵动岛品牌条 / 上次在做 / 回顶 / 左右滑动切 Tab、下钻页内部细节、流动玻璃主题暂缓等）仍成立。
- **未完成 / 待办**：需在 macOS 上 `xcodegen generate` + `xcodebuild` 修复编译错误，模拟器 / 真机按 iPhone 与 iPad 逐页对照 Web 暖居验收并截图，之后再按版本规则升版、打 tag 与打包；APNs/HealthKit 原生写入、ChatFloat 浮球、通话等既有待办未完成。

### V19.31 对照修订（2026-12-27）

前两天的“未编译、未截图”是对应日期的历史记录。本轮已在 GitHub 的 macOS 执行器上生成 Xcode 工程并构建模拟器目标。原生页面和内嵌页面有两条独立的运行路径。按实际构建号核对结果，签名、上传和实体设备验收分别记录。

- iPhone 与 iPad 使用同一份 SwiftUI 工程，暖居主题按各自安全区和导航布局呈现。天气图标直接引用仓库内的和风字体，主题预览使用晨暮交替的色值，设置菜单与 Web 图标对齐。家谱按可导入成员显示操作。
- 原生测试使用固定的合成家庭和对应媒体。登录后挂载与主应用相同的 `AutomaticDisplayModifier`。iPad 提供固定午后时隙，在单位换算页确认日表请求，取色页停用光影。EPUB 用 Web 示例文件核对章节正文、翻页与目录。日记共用照片路径、手绘数据和跨页规则。共享链接校验可接受的标记并保持路径段原样。保险箱只核对受保护的入口和脱敏请求，禁止留图。
- 壁纸页用实际可用高度给时钟、纪念日、待办和照片分配空间，超长列表在卡片内滚动。分享页同时支持系统照片选择器和图片拖入，离开页面或切换家庭后不接收旧加载结果。
- 个人资料支持系统照片选择、缩放和裁剪。生日清空后会明确提交空值。编辑心愿时保留尚未按回车的分类，记账在切换转账和收支时更新账户选项与金额预览。
- 健康设置通过独立的 `/settings/health/import` 页面复用站点解析器。选择 ZIP/XML 后在本机预览，再由用户发起分批提交。关闭导入窗口、切换家庭和退出都会丢弃未提交的记录。导入不要求 HealthKit 直连权限，站点和客户端需要同步升级。
- 内嵌页面使用 WKWebView 加载同一分支构建的 Web 文件和本地回放响应。等到指定路由、实际控件和可见画面满足条件再留证。首次启动慢时显示重试操作。工具、游戏和健康导入只在首次加载卡住且尚未进入页面、没有返回历史时允许自动重建一次。账号变化、退出和重新加载使旧回调失效。
- 在 [跨端验证说明](../../../test/ui-automation/README.md) 查看数据边界。原生测试检查设置各项能否进入和返回。宿主启动失败可按条件重试，页面断言不自动重跑。证书与描述文件只由签名流程处理。仅导出安装归档时关闭上传，实体设备需使用对应的正式分发方式。

## 5. 验证与测试

- 日常改动用例：`cd frontend/ios-native && xcodegen generate && xcodebuild -scheme Ihomy -destination 'platform=iOS Simulator,name=iPhone 17' test CODE_SIGNING_ALLOWED=NO`。
- CI（`ios-native-check.yml`）：校验 `MARKETING_VERSION` 与根 `VERSION` 一致 → 安装 / 生成 XcodeGen 工程 → 模拟器单测 → `generic/platform=iOS` 无签名 Release 编译。
- [iOS 签名流程](../../../.github/workflows/ios-native-testflight.yml)只接受手动触发。一次性执行器归档时使用本地临时签名以保留应用权限，导出时使用 Apple Distribution 证书，避免反复创建开发证书。默认只导出并核对 IPA，显式选择 `upload=true` 才上传。
- 真机人工矩阵：iPhone 带岛 / 无岛、iPad、iOS 17 / 18 / 26、深浅色、动态字体、VoiceOver、弱网与断网、令牌过期与 401、强制改密、切家庭、后台与冷启动。
- Web / Android 原有测试与构建不受影响；`frontend/ios` 的 `ios-ipa`、`ios-store-check` 工作流保持原样。

## 6. 与现有 iOS 计划的关系

- [iOS 上架与原生体验-开发计划](iOS上架与原生体验-开发计划.md) 里的账户删除、隐私与权限、内容治理、商店实例隔离、审核资料等要求继续有效；本计划负责把客户端本体从 WebView 壳换成原生，阶段 5 与那份计划的 E 阶段合并执行。
- 商店通道的 `frontend/store` 与 `scripts/build-ios-store.py` 在原生版接管上架前保持可用；原生版上架时不携带任何 Web 包下载 / 热更通道。
- 权限与能力（App Group、HealthKit、Associated Domains、APNs）在 Apple Developer 后台的配置步骤沿用那份计划 §A3，不在仓库里保存证书或密钥。

## 7. 风险与待确认

- **编译验证受限于环境**：当前工作机是 Windows，没有 Xcode / Swift 工具链，阶段 0–4 的 Swift 代码尚未经过编译器验证；需要一次 macOS 构建（CI 或本机 Mac）并修完编译问题后再进入真机验收与阶段 5。
- **工作量**：全量原生是多期工程，阶段 1–4 每个模块都要独立验收；游戏 / 模拟器等 Web 运行时内容按内容边界保留 WKWebView。
- **系统差异**：iOS 26 的 Liquid Glass API 仅在 Xcode 26 SDK 可用，旧的 Xcode 打不开该工程；低版本系统走材质降级分支，需要在真机分别验收。
- **推送 / 实时活动 / 小组件**：需要付费团队的 capability、描述文件和 App Group，配置在 Apple Developer 后台完成后再进入阶段 2。
- **设计还原**：当前优先级为 Web 暖居主题 1:1 复刻（含各设备布局限制），流动玻璃暂缓；其余主题与页面的原生控件仍按 Apple HIG 与现有三主题 token 逐页对照验收。

## 8. 收尾约定

- 版本号随仓库 `VERSION`，阶段完成时同步 `Config/App.xcconfig` 的 `MARKETING_VERSION`；CI 步骤会校验不一致。
- 每次会话完成后按 `.agents/skills/archive/SKILL.md` 轻量收尾并回写本文件的阶段状态与实施差异。
