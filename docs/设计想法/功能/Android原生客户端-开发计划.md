# ihomy Android 原生客户端开发计划

2026-12-25 决策：Android 端采用「原生为主、Web 容器兜长尾」的混合方案（方案 B），新建独立 Kotlin + Jetpack Compose 工程 `frontend/android-native/`。核心五 Tab 与家庭日常模块原生实现；游戏、模拟器、放映厅、图书、工具、AI 等本身依赖 Web 运行时的长尾页面由内置 WebView 容器承载，不再把整站 Web 当 App 主体。本计划是该任务的跨会话唯一排期与验收源，状态与差异回写本文件。

## 0. 已拍板的边界

| 决定 | 口径 |
| --- | --- |
| 产品范围 | 完整家庭版：核心五 Tab（首页 / 相册 / 日程 / 消息 / 我的）与家庭日常原生；长尾模块进入 WebView 容器（复用站内 Web 页面） |
| 工程位置 | 新建独立工程 `frontend/android-native/`（Gradle Kotlin DSL），与现有 `frontend/android/` Capacitor 壳并行 |
| 旧通道 | 现有 Capacitor 壳、APK 站内下载、Web 热更包继续维护，不因原生版删除；原生版验收通过后再决定是否退役 |
| 回退备份 | 开工前已建本地分支 `backup/android-capacitor-v19.28`（指向 V19.28 提交 `ba52377`），并把上一份可安装 APK 备份到 `../ihomy-backups/android-capacitor-20261225/`；新工程不修改旧壳，效果不满意可直接回退 |
| 系统基线 | 最低 Android 10（API 29），compileSdk / targetSdk 36；Kotlin 2.2.20 + Jetpack Compose（Material 3） |
| 构建入口 | 本机 Windows 可直接 `gradlew assembleDebug` / `assembleRelease` 与 `testDebugUnitTest`，不依赖 macOS CI |
| 后端 | 完全复用现有 REST / WS 接口与 `{code,message,data}` 响应（成功码 0）；不改服务端业务语义 |
| 账号 | 与 Web / Capacitor 壳共用同一业务账号与家庭；access 2h、refresh 7d 使用即轮换，登录 / 续期 / 切换家庭 / 强制改密口径与 `api/request.js`、`stores/user.js` 一致 |
| 应用标识 | 默认 `top.ihomy.app`（可原地升级旧壳，沿用同一发布签名）；开发期需要同机共存时用 `local.properties` 的 `ihomy.applicationId=top.ihomy.app.native` 覆盖 |

## 1. 设计原则（Android 模式）

- **原生优先**：Jetpack Compose + Material 3，系统返回手势、`BackHandler`、Photo Picker、动态取色之外的 ihomy 三主题、下拉刷新、搜索等原生交互替代 Element Plus。只有游戏 / 模拟器 / 长尾工具等依赖 Web 运行时的内容才使用 `WebView` 容器，那是内容边界而不是 App 壳。
- **混合容器**：WebView 容器加载站内页面，文档开始前注入会话令牌（localStorage `token` / `refreshToken` / `userInfo` 与 `ihomy_at` cookie），页面内续期后的令牌回写原生会话，避免双令牌轮换冲突。
- **视觉**：沿用暖居 / 光尘 / 流动玻璃三主题与晨暮两档，token 对齐 `frontend/src/styles/main.css`；原生页在系统材质上叠 ihomy 语义色板；流动玻璃用半透卡片 + 描边 + 高光近似，不对长列表逐卡模糊。
- **安全与会话**：令牌只进 Android Keystore 加密存储（EncryptedSharedPreferences / Keystore），不落明文 `SharedPreferences` 与日志；同一时刻只允许一次续期（单飞），401 只续期重放一次；必须改密令牌只放行改密与登出；家庭 / 内容可见性继续由服务端裁决。
- **可访问性**：48dp 触控热区、48dp 返回键、系统字体缩放、深浅色分别校验、系统「减弱动态效果」降低动画。
- **版本与资源**：根目录 `VERSION` 仍是唯一来源；Gradle 直接读取 `VERSION` 生成 `versionName`（`V<主>.<次>`）与 `versionCode`（主*1000+次），与旧壳一致。

## 2. 技术架构

### 2.1 目录与分层

```
frontend/android-native/
  settings.gradle.kts / build.gradle.kts / gradle.properties
  gradle/libs.versions.toml    # 版本目录（唯一依赖版本源）
  app/
    build.gradle.kts           # applicationId、版本号读取根 VERSION、签名
    src/main/java/top/ihomy/app/native/
      IhomyApplication.kt
      MainActivity.kt          # 单 Activity；Edge-to-Edge；返回键交给 Compose
      App.kt                   # AppEnvironment 组合根
      core/
        config/AppConfig.kt    # API 基址、版本号
        net/                   # HttpClient、ApiClient、ApiEnvelope、ApiError
        auth/                  # SessionStore、KeystoreSessionStorage、Jwt、AuthModels
        theme/                 # ThemeStore、ThemePalette（三主题 × 晨暮）
        design/                # GlassSurface、按钮、输入框、加载/错误态
        models/                # 按模块的 @Serializable DTO
      features/
        auth/                  # 登录 + 图形验证码、强制改密
        main/                  # 五 Tab 主壳
        home/                  # 首页（今日日程 + 模块宫格 + 家人动态）
        album/                 # 相册列表 / 详情 / 看图 / 上传 / 新建
        schedule/              # 日程（近期 / 月历 / 当日详情 / 完成提醒）
        messages/              # 通知中心 + 聊天入口
        me/                    # 我的、主题切换、家庭切换、成员、设置
        shared/                # 占位 / 错误 / 下拉刷新 / WebView 容器
        web/                   # WebContainerScreen（令牌注入 + 回写）
      ui/                      # 主题包装、通用组件
    src/main/res/              # strings（中文）、themes、图标、网络安全配置
    src/test/java/...          # JWT / 响应包 / 会话与 401 重放 / 主题单测
```

- `AppEnvironment` 是应用级组合根，持有 `HttpClient`、`SessionStore`、`ApiClient`、`ThemeStore`；通过 Compose `CompositionLocal` 注入。
- `features/*` 只依赖 `core/*`，跨模块跳转走统一 `NativeRoute` + 简单返回栈（不引额外导航框架依赖）。
- `core/models` 用 kotlinx.serialization，统一 `ignoreUnknownKeys = true`，服务端新增字段不破坏旧客户端。

### 2.2 网络与会话

| 组件 | 职责 |
| --- | --- |
| `HttpClient` | OkHttp 传输层：拼接基址、JSON 编解码、解析 `{code,message,data}`，非 0 抛 `ApiError.business`，HTTP 错误抛 `ApiError.http`，业务失败透传服务端 `message` |
| `SessionStore` | 启动恢复、`login` / `fetchCaptcha` / `refreshAccessToken` / `changePassword` / `logout` / `switchFamily`；单飞续期；只对业务码 401 或 HTTP 401 清会话，断网保留会话 |
| `ApiClient` | 业务请求：发前经 `SessionStore.validAccessToken()` 预检续期；收到 401 时续期后重放一次；`/auth/*` 会话端点不走该流程 |
| `Jwt` | 只读载荷解 `exp`，提前 30 秒判断过期；不能解析时交给 401 流程 |
| `KeystoreSessionStorage` | 令牌写 Android Keystore 加密存储（EncryptedSharedPreferences，单条 JSON 覆盖；Keystore 不可用回落内存并给出降级）；单测用内存桩 |

- 基址从 `BuildConfig` / `local.properties` 的 `ihomy.apiBase` 读取，默认 `https://ihomy.top/api`。
- 登录响应字段：`accessToken`、`refreshToken`（强制改密时后端不签发，归一为空串）、`expiresIn`、`user{ id, username, nickname, avatar, role, familyId, presenceStatus, mustChangePassword, isOps, permissions, bookLevel }`、可选 `shareToken`。
- 图片 / 文件：与 Web 一致，登录后把 access token 同时写入 `ihomy_at` cookie，原生图片加载（Coil/自定义）带 `Authorization` 或复用 cookie。

### 2.3 主题与设计系统

- `ThemeStore` 持久化 `theme`（warm / guangchen / liquid）、`mode`（dawn / dusk）、`autoMode`，键 `ihomy.theme` / `ihomy.mode` / `ihomy.autoMode`；`autoMode` 按本地时间 06:00–18:00 为 dawn，后续接 `/public/sun-info` 对齐 Web 日出日落。
- `ThemePalette` 从 `main.css` 的 `--color-*` / `--leaf-*` 移植，六套色板与 iOS 原生工程同值。
- `GlassSurface`：流动玻璃主题用半透卡片 + 描边 + 顶部高光；其余主题用系统表面色；系统「减弱动态效果 / 关闭动画」时退化为实色。

## 3. 信息架构与模块映射

原生底部五个 Tab：**首页 / 相册 / 日程 / 消息 / 我的**。首页与「我的」提供全部模块入口，入口 code 沿用 `navModules.js`；原生已实现模块进原生页，其余进 WebView 容器。

| 模块 | 现有 Web 路由 | 原生阶段 | 实现方式 |
| --- | --- | --- | --- |
| 登录 / 验证码 / 强制改密 | `/login` | 0 | 原生 |
| 我的（资料 / 三主题 / 家庭切换 / 退出 / 设置） | `/settings` | 0（主题 / 退出） / 1（家庭切换、成员、设置） | 原生 |
| 首页（今日日程 + 模块宫格 + 动态流） | `/home` | 0（宫格与问候） / 1（日程与动态） | 原生 |
| 相册 / 照片 / 上传 / 回收站入口 | `/album` | 1 | 原生（回收站走容器） |
| 日程 / 提醒 / 计划 / 纪念日 / 任务 | `/plan` `/task` | 1（日程聚合与完成提醒、任务列表） | 原生（复杂编辑走容器） |
| 成员 / 家庭 / 邀请 | `/member` | 1 | 原生（列表 / 家庭切换） / 容器（改角色、邀请） |
| 消息 / 通知中心 / 聊天 | `/notification` `/chat` | 1（通知中心） / 2（聊天） | 通知原生 / 聊天先容器 |
| 博客 / 日记 / 记账 / 物品 / 健康 / 智能家居 / 保险箱 / 亲友圈 / 愿望 / 厨房 | 各对应路由 | 2–3 | 先容器，逐模块替换原生 |
| 音乐 / 放映厅 / 图书 / 工具 / AI | 各对应路由 | 3–4 | 原生容器（Web 运行时）；高频页再原生 |
| 游戏 / 模拟器 / 瓦舍炊烟 / 家圃时光 | `/games/*` | 4 | WebView 容器（本身即 Web 运行时） |
| 运维 / 独立产品下载 | `/ops` | — | 原生版不做运维入口 |

## 4. 分阶段排期与验收

| 阶段 | 内容 | 完成标志 | 状态 |
| --- | --- | --- | --- |
| 0 · 工程与基础 | Gradle + Compose 工程、配置 / 网络 / 会话（Keystore + 单飞续期 + 401 重放）、三主题、登录 + 图形验证码 + 强制改密、五 Tab 主壳、首页与「我的」、WebView 容器骨架、单元测试 | 本机 `gradlew testDebugUnitTest` 与 `assembleDebug` 通过；安装后完成 登录 → 首页 → 切主题 → 退出 闭环 | 已完成（登录与验证码已在模拟器冒烟，登录后闭环待真机账号验证） |
| 1 · 家庭核心 | 首页聚合与动态流、日程（近期 / 月历 / 当日 / 完成提醒 / 任务列表）、相册（列表 / 详情 / 看图 / 上传）、成员与家庭切换、设置、通知中心 | 核心家庭日常（看今天、看日程、看/传照片、切家庭、收通知）全部原生完成，与 Web 同账号数据一致 | 已完成（代码、单测与构建通过；登录后各页待真机账号验证） |
| 2 · 系统入口与消息 | 聊天原生（WS 复用鉴权与重连）、Widgets / 磁贴 / 分享收件 / 通知渠道等原生能力从旧壳迁移、深链 | 通知、桌面卡片、分享收图在真机验收 | 原生实现已落盘（2026-12-26，真机项待验收） |
| 3 · 生活模块 | 记账 / 贷款 / 愿望、物品 / 房屋 / 智能家居、健康（Health Connect / 华为 Health 读取器迁移）、博客 / 日记 / 亲友圈 | 逐模块口径与需求 §4 一致 | 原生实现已落盘（2026-12-26，真机项待验收） |
| 4 · 娱乐与工具 | 音乐 / 放映厅 / 图书 / 厨房、游戏与模拟器容器、工具、AI 助手 | 容器内游戏与控制台正常 | 原生实现已落盘（2026-12-26，容器项待验收） |
| 5 · 上架与切换 | 包体 / 权限 / 隐私合规、旧壳升级替换验证、签名与发布脚本接入 | 真机升级旧版 APK 数据兼容；发布脚本可出原生包 | 未开工（保持 V19.28 未升版、未出交付包） |

### 阶段 0 具体任务（本会话）

- [x] 备份：本地分支 `backup/android-capacitor-v19.28` + APK 备份副本。
- [x] 计划文档与 §9.1 登记。
- [x] `frontend/android-native/` Gradle Kotlin + Compose 工程、版本目录、签名沿用旧发布 keystore、根 `VERSION` 版本号。
- [x] Core：`AppConfig`、`HttpClient`、`ApiClient`、`ApiError`、`ApiEnvelope`、`Jwt`、`KeystoreSessionStorage`、`SessionStore`、`AuthModels`、`ThemeStore`、`ThemePalette`、设计系统组件。
- [x] Features：登录（账号 / 密码 / 图形验证码）、强制改密、五 Tab 主壳、首页、我的（资料 / 三主题 / 退出）。
- [x] WebView 容器：文档开始注入令牌、cookie 与令牌回写。
- [x] 单测：JWT 过期判断、响应包解包与错误码、登录 / 续期 / 401 重放的会话行为、主题自动晨暮。
- [x] 本机单测 + APK 构建通过。

### 阶段 1 具体任务（本会话）

- [x] 首页聚合（今日日程 + 动态流）与模块宫格按 `navModules.js` 映射。
- [x] 日程聚合（近期 / 月历 / 当日详情 / 提醒完成）、任务列表。
- [x] 相册（列表 / 详情 / 看图 / 上传 / 新建）。
- [x] 成员列表、家庭切换、通知中心、设置页。
- [x] 以上模块单测与构建验收。

### 实施差异与验证记录（阶段 0–1，2026-12-25）

- **包名差异**：`top.ihomy.app.native` 中 `native` 是 Java 关键字，Kotlin/AGP 拒绝作包名，实际 package 与 namespace 统一为 `top.ihomy.app.nativeclient`；源码目录仍是 `app/src/main/java/top/ihomy/app/native/`（Windows 目录改名受限，Kotlin 不要求包与目录一致），`applicationId` 仍为 `top.ihomy.app`。
- **存储类名**：计划的 `SecureSessionStorage` 实际实现为 `KeystoreSessionStorage`（`core/auth/SessionStorage.kt`，`EncryptedSharedPreferences` + Android Keystore，Keystore 不可用回落进程内存）。
- **401 语义**：`SessionStore.refreshAfterUnauthorized(sentToken)` 在收到 401 时强制续期（即便本地看未过期），单飞排队期间若别的请求已换新则复用；续期失败或重放仍 401 才清会话，非 401 失败保留登录态。
- **WebView 容器**：`WebContainerScreen` 文档开始前注入 `localStorage` 的 `token` / `refreshToken` / `userInfo` 与 `ihomy_at` cookie，通过 `window.__ihomyNative` 桥轮询回写页面内续期后的令牌；`/auth` 路径不在容器内打开。
- **阶段 1 复用的后端接口**：`/home/dashboard`、`/home/feed`、`/schedule/upcoming`、`/schedule/events`、`/schedule/category-events`、`/reminder/{id}/toggle-done`、`/album/list`、`/album/{id}`、`/album/{id}/photos`（multipart 上传）、`/task/list`、`/task/{id}/{action}`、`/notification/list`、`/notification/unread-count`、`/notification/{id}/read`、`/notification/read-all`、`/member/list`、`/member/presence`、`/auth/families`、`/auth/family/switch`；均未新增或改动后端。
- **页面范围**：首页=问候 + 今日/近期日程 + 动态流 + 模块宫格（按 `NavCatalog` 排序过滤，天气/帮助为虚拟入口，原生已实现模块走原生页，其余进 WebView 容器）；日程=近期（7 天）/ 月历 / 纪念日三档 + 提醒任务完成切换；相册=列表 / 新建 / 详情 / 看图 / 上传；消息=通知中心与聊天入口（聊天先容器）；我的=资料 / 在线状态切换 / 家庭列表与切换 / 主题与晨暮 / 成员 / 设置 / 退出；任务=列表 / 完成 / 新建；设置=主题晨暮 / 账号与安全入口（容器）/ 关于 / 退出。复杂编辑（日程新建、相册管理、改角色邀请等）按计划走容器。
- **单测与构建**：`./gradlew testDebugUnitTest` 51 例通过（`JwtTest` 7、`ApiEnvelopeTest` 13、`ThemeStoreTest` 8、`SessionStoreTest` 17、`NavCatalogTest` 6）；`assembleDebug`（36,476,728 字节）与 `assembleRelease`（27,458,389 字节，复用 `../android/keystore.properties` + `ihomy-release.jks` 签名，`validateSigningRelease` 通过）均成功，APK 位于 `frontend/android-native/app/build/outputs/apk/{debug,release}/`，均为构建产物不入库。
- **模拟器冒烟（`ihomy34`，Android 14）**：安装并启动 debug APK，登录页渲染正常（版本号读根 `VERSION`，显示 V19.28），图形验证码从生产 `https://ihomy.top/api/auth/captcha` 加载成功；空提交提示「请输入邮箱」、缺验证码提示「请输入图形验证码」、非法邮箱提交命中生产后端并回显「email: 邮箱格式不正确」且验证码自动刷新。
- **尚未验证**：登录后的完整闭环（首页 / 相册 / 日程 / 消息 / 我的 / 切家庭 / WebView 容器 / 退出）未在模拟器实测——本会话没有使用真实账号登录；需维护者用测试账号在模拟器或真机按 §5 走一遍。阶段 2–5 仍未开工。

### 设备适配与 Web 样式还原（2026-12-25 下午）

- **设备口径**：`core/design/DeviceLayout.kt` 的纯函数 `classifyDeviceLayout` 对齐 Web `utils/platform.js`：屏幕短边 ≥600dp 且当前窗口宽 >768dp 走平板桌面外壳，其余（手机、平板分屏 / 窄窗 ≤768dp）走手机外壳；`pagePadding` 24/16dp、`moduleColumns` 6/4、`feedColumns` 2/1、`albumColumns` 4/2。新增 `DeviceLayoutTest` 5 例覆盖手机竖横屏、平板横屏与分屏回落。
- **样式与素材**：`ThemePalette` 补 Web token、阴影与叶子强调色；`Components.kt` 以 `ShaderBrush(ImageShader(TileMode.Repeated))` 叠 `paper_grain.webp` 纸纹与 `album_bookcloth.webp` 布纹；卡片、按钮、输入框、分区标题、页头、空态/错误态按 Web 口径重做并适配暖居 / 光尘 / 流动玻璃与晨暮两档；登录、首页、相册、日程、消息、成员、我的、设置、任务页同步改版。
- **手机壳**：半透页头 + 底部五槽（首页 / 相册 / 居中拍摄圆钮 / 日程 / 我的）与 3dp 指示条；槽位 2 拍摄圆钮走 `QuickCapture`（系统多选相册选择器上传到「随手拍」相册）。修掉 `TAB_*` 常量与槽位错位、`MeRow` 尾随 lambda 误绑 `trailing` 导致进入「我的」立即跳 WebView、`MeScreen` `100000.dp` 约束崩溃，以及 `/auth/families` 的 `isDemo` tinyint 解析失败（`JsonElement` + `isDemoFamily`）。
- **平板壳**：顶栏（家庭名 / 描述 / 通知 / 设置）+ 230dp 可折叠侧栏（用户行 / 首页 / 分组导航）+ 主区（WebView 容器在侧栏旁打开并带返回与标题）；窗口变化实时切换外壳。
- **验证**：`./gradlew testDebugUnitTest` 56 例通过（新增 `DeviceLayoutTest` 5），`assembleDebug` 与 `assembleRelease`（27,689,523 字节，沿用旧发布 keystore 签名）成功；`ihomy34` 手机 AVD 实测首页 / 相册 / 日程 / 我的 / 消息 / 通知 / 拍摄入口，`wm size 2560x1600` + `wm density 320` 实测平板顶栏、侧栏、6 列宫格、侧栏打开博客容器、折叠与我的（测后已 reset 回 1080x2340@440）。临时 cleartext debug 清单与截图已删除，clean APK 合入清单为 `usesCleartextTraffic=false` 且默认生产 API。

### Web 源码 1:1 移植校准（2026-12-25 晚）

- **范围**：对阶段 0–1 的全部原生页面按 Web Vue 模板 + CSS 源码逐页重写，放弃截图近似；新增 `core/design/WebLayout.kt`、`core/design/WebGlyphs.kt`、`features/home/HomeFeed.kt`，重写 `MainShell.kt`、`AuthScreens.kt`、`MeScreen.kt`、`HomeScreen.kt`（分派 `PhoneHomeScreen.kt` / `TabletHomeScreen.kt`）、`AlbumScreens.kt`（含 `PhotoViewer` 沉浸查看器）、`ScheduleScreen.kt`、`MembersScreen.kt`、`TasksScreen.kt`、`MessagesScreens.kt`、`SettingsScreen.kt`、`WebContainerScreen.kt`，并补 `drawable-nodpi/ihomy_icon.png`。
- **设备口径**：手机（≤768dp 或短边 <600dp）走半透页头 + 底部五槽（首页/相册/居中拍摄/计划/我的）；平板（>768dp 且短边 ≥600dp）走顶栏 + 230dp 侧栏 + 最大 1180dp 主区；相册列表/照片墙 2/4 列、日程 ≥900dp 双栏（62/38）、设置平板 190dp 侧栏等与 Web 媒体查询一致。
- **已知边界**：长尾模块（媒体/游戏/工具、部分管理弹窗）继续使用 WebView 容器；消息页已按 `Chat.vue` 校准但当前主壳未暴露独立聊天入口；平板未做逐子页面截图级目检；生产账号登录后全链路仍待真机终验。
- **验证**：`./gradlew testDebugUnitTest` 56 例通过；`assembleDebug`（40,001,532 字节）与 `assembleRelease`（29,183,486 字节，旧发布 keystore）成功；`ihomy34` 手机 AVD 实测生产 clean 包首页、相册列表/详情/看图/返回；本地 API 临时 debug 包（已删 `app/src/debug/`）登录后实测手机首页/我的/设置/成员/相册/日程/任务/通知；`wm size 1600x2560` + `wm density 320` 实测平板首页/侧栏/相册/通知与提醒入口（测后已 reset）。

### 阶段 2–4 实施记录（2026-12-26）

- **范围与原则**：按 Web Vue/JS/CSS 源码逐页翻译到 Compose，不再走截图近似；手机与平板分派保留（`phone` / `tablet` 壳、桌面、长辈、暖居分派，`WarmHomeScreen` / `DesktopHomeScreen` / `ElderHomeScreen` / `PhoneHomeScreen` / `TabletHomeScreen`）；业务页走原生，只有游戏 / 模拟器 / Flash / 工具长尾等真实 Web 运行时页面保留 `WebContainerScreen`。`/ops` 虚拟入口按 §3 不提供（`NavCatalog` 不再追加）。
- **阶段 2**：聊天原生（`features/chat/`，WS 鉴权与重连，AI 助手入口，WebRTC 通话屏与媒体引擎接线），深链（`DeepLinks.kt`），通知渠道、桌面小组件、快捷磁贴、分享收件等旧壳能力接入原生壳；旧壳能力清单迁移为原生实现（更新中心 `AppUpdateManager` + `AppUpdateDialog`、权限与设备状态 `SettingsDevicePanel`、游戏缓存、系统日历导出 `CalendarSyncManager`、相册备份 `PhotoBackupManager`、保险箱指纹门与应用锁 `BiometricPromptManager`、触觉反馈、诊断导出、设备日历、大字号偏好全局生效）。
- **阶段 3**：记账 / 贷款 / 愿望单 / 物品房屋与智能家居 / 健康（Health Connect + 华为 Health 原生同步、健康报表、只读快照分享）/ 博客 / 日记 / 亲友圈、公告、积分、成就、回收站、帮助、家庭树、厨房等生活模块原生页与数据层完成；`Navigation.kt` 的 `NativeRoutes` 覆盖全部业务路由。
- **阶段 4**：音乐（含播放会话与通知）、放映厅、图书、厨房、工具（含 AI 游乐场）、AI 助手、游戏与模拟器 WebView 容器兜底；`NativeRoutes` 仅对长尾 / 深层子路由回落 Web。
- **清理与版本**：删除临时 `app/src/debug/AndroidManifest.xml` 与 `network_security_config.xml`；仍保持 `VERSION` V19.28 未升版、未打 tag、未 push，未生成交付 APK（按用户要求编译与冒烟通过后再考虑打包）。
- **已知差异**：① 游戏缓存仅扫描原生 `ihomy-game-assets` 目录，不清 Emulator IndexedDB 缓存；② 「减少动态效果」已持久化并遵循系统动画缩放，但 Compose 自身动画未全量读取该偏好；③ 应用锁未按 Web `meta.standalone` 跳过独立产品页（原生无独立路由标记）；④ `/login` 已登录壳内的极端回落仍可能进入 Web 容器；⑤ Vault 生物识别在无活动宿主或设备不支持时自动关闭开关并放行。
- **验证**：`./gradlew :app:compileDebugKotlin`、`./gradlew testDebugUnitTest`、`assembleDebug -Pihomy.apiBase=http://10.0.2.2:8080/api` 均通过；`ihomy34`（Android 14）实测平板 2560x1600@320 与手机 1080x2340@440 两种布局：手机首页、我的、设置 → 手机客户端（更新 / 游戏缓存 / 提醒 / 相册备份 / 指纹与应用锁 / 诊断）、权限与设备（权限状态 + 原生能力）、保险箱、聊天室均正常渲染，logcat 无 FATAL；测后已 `wm size reset` / `wm density reset`。WebRTC 通话、桌面小组件 / 磁贴 / 分享收件与真机升级替换仍待真机验收。

### V19.31 对照修订（2026-12-27）

- 原生工程继续使用独立 Compose 入口。图书阅读、影视详情、记账、日记、脑图等页面以当前路由实现为准。WebView 保留项目内已有的在线内容与工具，按主页面来源传递临时会话、界面语言和主题。
- 将启动工作移出主线程。首次初始化网页内核前先绘制返回控件，设置视口与父布局同高，避免 `100vh` 被测成零。网页绘制成功、会话失败和渲染进程丢失分别处理。重试会废弃原来的视图，过期回调不能覆盖新页面。
- 安卓的账本金额边界、借款信息、数字视频来源、EPUB 正文、日记笔画与照片、脑图首屏及保存顺序都要和 Web 对读。日记按四张照片一组分页。脑图修改排队提交，提交失败保留本机修改，冲突时由用户决定是否覆盖。
- 日期、提醒时间和生日入口复用 `EpDateTimeField`，分别带日历或时钟图标。选择、清空和上下限校验保留在业务页。个人资料里的选择标签和新建操作在窄屏或大字号下分行。
- 编辑时保留窗影并阻止自动屏保。阅读器同时识别 `/library/{id}/read` 和旧路径。飞行棋的棋盘与回合栏由内嵌页面分层绘制，Android 负责验证按钮命中与屏幕上的实际内容。
- 个人资料按设备图片方向裁剪头像，支持生日清空及独立的家庭标签。心愿分类支持搜索、新建、移除与保存未确认的输入。账本输入、分类、日期与弹窗遮罩对齐当前主题，平板并排显示字段，大字体改回单列。
- 照片瀑布打开时先展示首批照片，系统关闭动画时改用可滚动的静态网格。切换房屋与楼层时丢弃迟到的旧图，加载失败可以重试，预览和编辑使用同一份楼层信息。
- 前台消息服务按登录状态与可见性启动。连续打开外部链接或回到前台时合并已发起的启动请求。退出时阻止迟到的启动回调继续订阅。排查时同时核对 `dumpsys activity services` 的启动编号、`am_anr` 记录和前台窗口响应。
- 登录后打开相册和健康分享链接，保留主导航与原返回栈。健康分享仅在确认链接失效后提示过期。接收分享使用系统选择器或拖入照片，在后台读取文件属性，切换账号后丢弃旧操作结果。
- 系统桌面没有焦点、应用输入分发超时、WebView 只有白色画布是三类故障。先用 `scripts/start-android.ps1` 核对宿主资源和设备稳定性，再切换屏幕尺寸并验证应用。检查 `am_anr`、`am_crash` 的新增记录，保留原应用数据。
- [对照测试与复现](../../../test/ui-automation/README.md)列出了专用调试包、四种模式、可见控件检查和离线签名流程。模拟器的合成家庭页面不能证明实体设备的相册授权、系统通话、指纹、定时提醒与待机唤醒可靠。

## 5. 验证与测试

- 单测：`cd frontend/android-native && ./gradlew testDebugUnitTest`（JVM 单测，不依赖模拟器）。
- 构建：`./gradlew assembleDebug`；发布包 `./gradlew assembleRelease`（签名沿用 `../android/ihomy-release.jks` 与 `keystore.properties`，不入库）。
- 真机冒烟：登录 → 首页 → 相册 → 日程 → 消息 → 我的 → 切主题 → 切家庭 → WebView 容器 → 退出。
- 验收口径：业务码 0 为成功；业务失败保持 HTTP 200 + 非 0 码；仅 401 清会话；断网保留登录态并给可重试提示；强制改密用户未改密前不能进入主壳。

## 6. 回退说明

- 旧 Capacitor 壳源码未改动，仍可用 `frontend/android` 按原脚本出包。
- 需要整体回退时以 `backup/android-capacitor-v19.28` 分支（`ba52377`，V19.28）为准；本机安装过的旧 APK 备份在 `../ihomy-backups/android-capacitor-20261225/ihomy-android-capacitor-backup.apk`。
- 原生版若与旧壳同机共存，使用 `top.ihomy.app.native` 包名；正式替换前同一签名、同一 `applicationId` 才能原地升级。
