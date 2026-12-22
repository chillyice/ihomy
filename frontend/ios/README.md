# ihomy iOS 客户端(Capacitor 8 壳)

把 `frontend/` 的 Web 产物装进 iOS 容器,并把 Android 侧已有的原生能力在 iOS 上补齐。
编译需要 macOS 和 [Xcode 26 或更高版本](https://capacitorjs.com/docs/v8/getting-started/environment-setup)。使用 Windows 时可通过下方的 GitHub Actions 打包。

```bash
cd frontend
npm run ios:sync   # app 模式构建前端 + npx cap sync ios(同步 Web 产物与 SPM 依赖)
npm run ios:open   # 用 Xcode 打开 ios/App/App.xcodeproj
```

依赖走 **SPM**(`App/CapApp-SPM/Package.swift`),**没有 CocoaPods / Podfile**。

## 商店版无签名检查

此通道使用独立的日程、相册、计时及账号页面。后端商店接口默认关闭，仅在隔离测试实例显式启用。不会创建可安装 IPA 或上传 App Store Connect。现有 `npm run ios:sync`、个人 IPA 流程和 Android 继续使用常规 app 构建。

在仓库根执行以下命令。前端依赖需按锁文件安装。

```sh
python3 scripts/build-ios-store.py --check
python3 frontend/ios/Tests/store_checks.py
npm --prefix frontend run ios:store:web
python3 scripts/build-ios-store.py --check-web
```

- 商店页面写入 `frontend/dist-ios-store`，仅复制品牌图标，不生成游戏资源包。保持 app API 基址，不注册 PWA。打包时检查更新模块未进产物，随后核对通道、VERSION 和脚本。常规 dist 和 dist-game-assets 不参与本通道。
- 在具备 Xcode 的 Mac 上运行 `python3 scripts/build-ios-store.py --build`。该命令自行构建商店页面，复制到临时工程后执行 Capacitor 同步，以 [Store.xcconfig](Store.xcconfig) 构建模拟器和真机架构 Release，核验三份可执行文件、两个嵌入扩展、版本和原生目录锁。工作副本的 iOS public、配置和 SPM 工程不变。[独立工作流](../../.github/workflows/ios-store-check.yml) 仅手动触发，无需签名密钥。
- 仅商店构建定义 `IHOMY_IOS_STORE`，主程序通过新的 InstanceDescriptor 保持内置目录，忽略其他通道遗留的页面与持久化路径。WebView 目录锁继续生效。禁止把商店前端单独混装到个人版壳中。
- 设备验证时先在隔离测试环境准备有待切换页面的旧安装，再覆盖安装同标识商店包。冷启动、断网重开、返回前台及打开设置，核对版本始终来自包内，不访问更新清单、个人 IPA 或 Web ZIP，不出现更新按钮。个人版需复测原更新和回滚。无签名构建不能替代签名真机、App Group 和隐私报告验收。

参见[上架计划](../../docs/设计想法/功能/iOS上架与原生体验-开发计划.md)、[数据与权限清单](../../docs/设计想法/功能/iOS数据与权限清单.md)、[账号注销与家庭移交设计](../../docs/设计想法/功能/iOS账号注销与家庭移交设计.md)。

## 个人 iPhone 试装

[`iOS personal IPA`](../../.github/workflows/ios-ipa.yml) 仅在 Actions 页面手动触发。先执行本地检查，合并原生变更后按需要打包，普通提交、PR 和页面修改均不占用 macOS 构建时间。

1. 在 GitHub 的 Actions 页面打开对应提交的 **iOS personal IPA**，下载 Artifacts 里的 `ihomy-ios-<版本>-<序号>-resign`。解压 ZIP 一次，保留里面的 `.ipa` 和 `.sha256`。产物保存 7 天。
2. 在 Windows 上用 `Get-FileHash -Algorithm SHA256 <IPA路径>` 和校验文件核对。安装前确认产物来自自己信任的提交。
3. [Sideloadly](https://sideloadly.io/) 是第三方本地签名工具。用数据线连接并信任电脑，选中自己的设备与 IPA，在本机完成 Apple 账户签名安装。不要把密码或验证码提交到仓库或云端构建。
4. 按 iPhone 提示在“设置 → 通用 → VPN 与设备管理”中信任自己的开发者身份。iOS 16 及以上如有提示，在“设置 → 隐私与安全性 → 开发者模式”开启并重启确认。[免费个人签名](https://developer.apple.com/help/account/basics/about-your-developer-account)有效期为 7 天，到期需重新签名。更新时沿用同一账户和应用标识。

个人版使用仓库 `VERSION` 和正式 API，云端不需要 Apple 证书或业务令牌。脚本在临时工程中仅构建 Release 主应用，关闭 App Group 访问，省略小组件和分享扩展。它检查真机 arm64、网页资源和包结构。云端用临时签名携带 HealthKit 权限，不包含个人证书或描述文件。请在电脑上重新签名安装，确认签名工具保留了这项权限。

个人试装包只携带 HealthKit 权限，不携带 Associated Domains，因此登录页的「面容/指纹填充」在个人试装包中自动隐藏。要使用 Apple 密码自动填充，需用支持 Associated Domains 的开发者证书与描述文件打包，并按下一节配置站点 AASA。

在仓库根执行 `python scripts/build-ios-ipa.py --check` 可检查目标依赖、备用图标配置和图标资源。macOS 上先在 `frontend` 安装依赖并执行 `npm run ios:sync`，再回到根目录运行 `python3 scripts/build-ios-ipa.py /tmp/ihomy-ipa`。

## 同步 Apple 健康

- 登录自己的账号，在「设置 → 健康数据」点「请求读取权限」。系统只会询问是否允许读取，具体项目由本人选择。iOS 对拒绝读取和没有记录可能返回同样的空结果。可在「健康」App 的个人头像下调整权限。
- 「同步最近 7 天」读取含今天的 7 个本地自然日。只有非空批次才会上传，按 2,000 条分批。心率按小时聚合，跑步步频由跑步期间的步数和有效时长推算。未开通生殖健康读取，也不会把样本写回手机。
- 「自动同步最近 7 天」默认关闭。开启时自动创建限权上报令牌，存入设备钥匙串。启动、回前台和系统允许的后台刷新可触发同步，自动尝试间隔至少一小时。系统锁屏保护、低电量或关闭后台刷新都可能延迟同步。
- 关闭自动同步会清除本机凭证并请求吊销令牌。退出登录或切换账号会清除本机凭证。若需清理服务器上的旧令牌，可在设置中手动吊销。原生层在上报前通过 `/health/ping` 核对账号，只向 `https://ihomy.top/api/health/ingest` 提交数据，页面只收到本机统计摘要。
- 若签名工具未保留 `com.apple.developer.healthkit`，主应用仍可使用快捷指令和导出包导入。请勿同时用多个渠道上报同一时段的数据。

## 系统密码自动填充(面容 / 触摸 ID)

登录页通过系统密码管理器保存与填充账号密码，App 内不另存登录密码：

- Android 使用 AndroidX Credential Manager，登录/注册/改密成功后弹出系统保存提示；点「面容/指纹填充」由系统密码记录器完成面容、指纹或锁屏校验后回填。
- iOS 使用 `ASAuthorizationPasswordProvider` 读取 iCloud 钥匙串，`SecAddSharedWebCredential` 保存。主 App 的 `HealthApp.entitlements` 已声明 `webcredentials:ihomy.top`。
- 启用 iOS 填充还需要：Apple Developer 中为 `top.ihomy.app` 打开 Associated Domains 并更新描述文件；站点 `https://ihomy.top/.well-known/apple-app-site-association` 返回无跳转的 `application/json`，内容至少包含：

```json
{
  "webcredentials": {
    "apps": ["<TeamID>.top.ihomy.app"]
  }
}
```

- 将 `<TeamID>` 换成 Apple 团队 ID 后放入 `frontend/public/.well-known/apple-app-site-association`（构建后进入发布目录，或由 nginx 对该路径直接返回）。nginx 需为该无扩展名路径设置 `default_type application/json`，参考[部署指导](../../docs/部署指导-Linux.md)。
- 个人试装包与免费签名不携带 Associated Domains，插件 `available()` 会返回 false，登录页不显示填充按钮；页面提交仍保留 `username` / `current-password` / `new-password` 语义属性，可供系统密码填充识别。
- 商店版打包会改用 `App.entitlements`；若商店版也要启用，需要另行为主 App 配置 Associated Domains 权限。

## 检查个人试装包更新

在「设置」的客户端更新区可手动检查，或关闭「自动检查新版 IPA」。默认在打开应用和回前台时匿名访问 GitHub 公开接口，每 24 小时最多自动检查一次。仅提示本仓库指定分支已成功构建且未过期的较新版本。确认后打开 GitHub 构建页。新包仍须在电脑上签名并覆盖安装。签名续期时可以复用原 IPA，无需重新打包。

## 灵动岛与通话实时活动

- iPhone 竖屏首页按 WebView 上报的顶部安全区适配。达到 54 CSS 像素时，在安全区下方显示当前图标和 ihomy，点击返回页首。浏览器未上报安全区时不显示。
- 完整版需安装带 IhomyWidgets 的新包。iOS 16.2 起，在系统允许实时活动时，语音或视频通话接通后显示实时活动。紧凑态右侧显示默认窗口图标和 ihomy，左侧显示电话、摄像或静音图标。展开与锁屏显示通话类型、时长和静音状态，最小态只显示图标。展示位置由系统决定。
- 个人版省略扩展，保留首页品牌栏。此功能不提供后台保活。真机验收时从前台接通，返回桌面后长按展开，再验证静音、挂断和重新启动后的清理。关闭系统实时活动后通话仍应正常。

## iOS 与 Android 共用 Web 更新

首次分别安装 V18.2 或以上的个人版 IPA 和 Android APK。两端默认开启「设置 → 手机客户端 → 自动更新页面」，启动或回前台时每小时最多检查一次，也可点「检查页面更新」。下载可能使用移动数据。更新不会打断当前页面，完全退出后重新打开即可启用。若试运行期间未在前台约 20 秒内确认首屏就绪，或确认前进程退出，系统会回到可用版本，并跳过该故障版本。

仅调整现有功能的页面、样式或前端逻辑时，将根目录 `VERSION` 提升到高于现有页面及目标安装包的版本。在保有发布密钥和服务器 SSH 权限的 Windows 用户下，从仓库根执行一次下列命令。

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\release-web.ps1
```

- 脚本构建 app 模式产物并本地签名，上传一份 ZIP 和签名清单。源站核对哈希后切换 `/files/app/web/latest.json`，脚本再回验公开地址和兼容接口。网页与 PWA 仍单独部署。
- 追加 `-PackageOnly` 仅生成并验证本机产物，默认目录为 `frontend/android/app/build/outputs/web`。追加 `-VerifyOnly` 用已生成的同版本产物回验线上状态。修复已发布的错误版本时提高版本号，勿覆盖原包。
- `scripts/web-release.json` 的 `minShell` 和 `minIOS` 分别限制 Android 和 iOS 的最低安装版本。可用 `-MinShell`、`-MinIOS` 提高门槛，发布时沿用线上更高值。改动原生插件、权限或 HealthKit 要先更新对应安装包。Web 发布不延长 Apple 个人签名有效期。
- 两端内置相同的 ECDSA P-256 公钥，独立校验清单签名、版本、ZIP 长度、SHA-256 和解压路径。私钥由当前 Windows 用户的 CNG 密钥容器 `ihomy.web.release.v1` 保管，设为不可导出。更换电脑或重装系统前需规划公钥轮换、清单迁移和两个新安装包。仅复制仓库无法恢复发布权限。

## 三个 target

| target | Bundle ID | 产物 | 说明 |
|--------|-----------|------|------|
| `App` | `top.ihomy.app` | App.app | Capacitor WebView 壳和本地插件 |
| `IhomyWidgets` | `top.ihomy.app.IhomyWidgets` | .appex | WidgetKit 四张卡(今日/提醒/纪念日/记账),`@main IhomyWidgetsBundle` |
| `IhomyShare` | `top.ihomy.app.IhomyShare` | .appex | 分享扩展,收图/视频/文件/文本/URL 落 App Group 收件箱 |

App Group 统一 `group.top.ihomy.app`,完整版主应用采用 `App/HealthApp.entitlements` 并额外启用 HealthKit。两个扩展只使用 `App/App.entitlements`。
共享代码在 `App/App/IhomyShared.swift`(App Group 读写、`IhomyAPI`、`IhomyWidgetStore`、`IhomyWeather`、
`IhomyNotify`、`IhomyBackground`、`IhomyShareStore`、`IhomyCrashStore`),**两个扩展是独立进程,不加载 Capacitor**,
靠 `SWIFT_ACTIVE_COMPILATION_CONDITIONS = IHOMY_EXTENSION` 把主 App 专属代码挡在外面。

部署目标 iOS 15.0 / Swift 5.0;iOS 16、17 的 API(`requestFullAccessToEvents`、`containerBackground`、
`Button(intent:)`、`AppIntent`)全部 `#available` 包裹,低版本走退化分支。

## 本地插件与前端调用点

插件**必须**与 `frontend/src/native/*.js` 的 `registerPlugin('...')` 同名同参,并且在
`MainViewController.capacitorDidLoad()` 里 `bridge.registerPluginInstance(...)` —— 壳里没有插件清单,
少注册一个就是「JS 调用直接 rejected」。

| 插件(jsName) | Swift 文件 | 前端入口 | 能力 |
|--------------|-----------|---------|------|
| `IhomyBiometric` | IhomyPluginsLite | `native/biometric.js` | Face ID / Touch ID 校验 |
| `IhomyPasswordAutofill` | IhomyPluginsLite | `native/passwordAutofill.js` | 系统密码记录器读取/保存(面容/指纹填充) |
| `IhomyHaptics` | IhomyPluginsLite | `native/haptics.js`、`utils/haptics.js` | 触感五档(`UIImpactFeedbackGenerator` 等) |
| `IhomyAppIcon` | IhomyPluginsLite | `native/appIcon.js` | 查询和切换桌面图标 |
| `IhomyScreen` | IhomyPluginsLite | `native/screen.js` | 防截屏(切后台/录屏遮罩)、常亮 |
| `IhomyCall` | IhomyPluginsLite | `native/call.js` | 麦克风/摄像头权限 |
| `IhomySpeech` | IhomyPluginsLite | `native/speech.js` | 语音识别(`SFSpeechRecognizer`) |
| `IhomyCamera` | IhomyPluginsLite | `native/camera.js` | 拍照(`UIImagePickerController`) |
| `HealthData` | IhomyHealthPlugin / IhomyHealthReader | `native/appleHealth.js` | 只读授权、同步、自动上报和本机摘要 |
| `IhomyCalendar` | IhomyPluginsData | `native/calendarExport.js` | EventKit 导出/清理/读事件 |
| `IhomyPhotoBackup` | IhomyPluginsData | `native/photoBackup.js` | PhotoKit 增量备份 |
| `IhomyShare` | IhomyPluginsData | `native/shareInbox.js` | 分享扩展收件箱 |
| `IhomyDiagnostics` | IhomyPluginsData | `native/diagnostics.js` | 崩溃日志列表/读取/清理 |
| `IhomyWidgets` | IhomyPluginsSystem | `native/widgets.js`、`native/live.js` | 卡片令牌/缓存刷新/常驻卡片/天气推送设置 |
| `IhomyUpdater` | IhomyPluginsSystem | `native/updater.js` | 双端签名 Web 包由 `native/webUpdate.js` 检查，个人版 IPA 由 `native/iosUpdate.js` 检查 |
| `IhomyPip` | IhomyPluginsSystem | `native/pip.js` | 画中画(JS 注入 `webkitSetPresentationMode`) |

## 与 Android 的三处差异(不要「补齐」)

1. **原生安装包**。个人版检查 GitHub 构建，确认后由用户在电脑上重签安装。两端的 Web 页面更新共用一份签名资源包。
2. **下拉栏磁贴 → 无对应物**:不实现,iOS 没有等价入口。
3. **30 秒常驻前台服务 → `BGAppRefresh`**:`top.ihomy.app.refresh` 由系统按使用习惯调度,**不保证频率**;
   标识必须与 `Info.plist` 的 `BGTaskSchedulerPermittedIdentifiers` 一致,否则 `register()` 直接崩。
   每次退后台都会 `IhomyBackground.schedule()` 重新排一次(系统跑完一轮不会自动续排)。

另:防截屏在 iOS 上**做不到真正拦截**,`setSecure` 只在切后台/录屏时盖遮罩。
本地通知待触发上限是 **64** 条(Android 是 500),`native/reminders.js` 按 60 排。

## 深链 / 快捷方式(改之前先看这段)

统一链路:`ihomy://...` → **Capacitor 原生通知 `CapacitorOpenURLNotification`** → App 插件
`notifyListeners('appUrlOpen', retainUntilConsumed: true)` → `native/deeplink.js` 的 `App.addListener`。

- **别用 `bridge.triggerJSEvent('appUrlOpen', target: 'window')`**:前端监听走 App 插件的原生通道,
  打 window 事件收不到(踩过一次)。
- 外链/`widgetURL`/分享回跳:URL 打开由 `SceneDelegateProxy` 接,冷启动会延到
  `capacitorViewDidAppear`(插件就绪)后再 post。
- 桌面长按快捷方式(8 条,见 `Info.plist` 的 `UIApplicationShortcutItems`)与通知冷启动:
  `AppDelegate`/`SceneDelegate` → `IhomyLaunch.capture()` 暂存,`MainViewController.capacitorDidLoad()`
  交出桥后再投递;`retainUntilConsumed` 保证 JS 监听晚注册也能补发。
- `AppDelegate` **不再**接 `launchOptions[.url]`,URL 型深链只走 `SceneDelegateProxy`,避免双投递。

## 工程文件注意事项

- `npx cap sync ios` 只重写 `App/CapApp-SPM/Package.swift` 和 `App/App/capacitor.config.json`(后者与本目录
  `App/App/config.xml`、`App/App/public/` 一起被 `ios/.gitignore` 忽略),**不会碰 `project.pbxproj`**。
  所以扩展 target、`Embed App Extensions` 构建阶段、扩展的 `INFOPLIST_FILE` / Bundle ID / `SKIP_INSTALL` /
  `IHOMY_EXTENSION` 编译条件全是手工写进 pbxproj 的:新增 Swift 文件也得手工加 `PBXBuildFile` + `PBXFileReference`
  + `Sources` 阶段,别指望 Xcode 之外的工具帮你同步。
- `Info.plist` **不声明** `UIMainStoryboardFile` / `UISceneStoryboardFile`:根视图控制器只由
  `SceneDelegate` 编程创建(`MainViewController`),这样插件注册点唯一。仓库里那份 `Base.lproj/Main.storyboard`
  是 `cap add ios` 的模板残留,已不被引用;**别把它接回去**,否则会多出来一个没注册插件的 `CAPBridgeViewController`。
- 不设 `server.iosScheme`:iOS origin 就是 `capacitor://localhost`,后端 `AuthCookie` 与 CORS 白名单都已同时
  接受它与 Android 的 `https://localhost`。
- 后台同步的接口基址读 `Info.plist` 的 `IHOMYApiBase`(默认 `https://ihomy.top/api`);扩展里
  `Bundle.main` 是扩展自己的 plist,读不到就落回 `IhomyAPI.defaultBase` 兜底。
- `App/App/public/` 是 `npm run ios:sync` 拷进来的 Web 产物,**不入库**;改前端后必须重新 sync 才会进包。

## 图标与启动图

在「设置 → 外观与显示 → 应用图标」切换窗户或叶片的深、浅两款图标。旧版 IPA 需先覆盖安装带图标插件和备用资源的新版 IPA。验收时依次切换三款备用图标，再切回深色窗户，每次返回主屏幕核对图标，重启应用后检查设置页选中项。

主图标 `AppIcon` 对应深色窗户 `window-dark`。按照 [Apple 备用图标配置说明](https://developer.apple.com/documentation/xcode/configuring-your-app-to-use-alternate-app-icons)，主应用的 Debug 和 Release 通过 `ASSETCATALOG_COMPILER_ALTERNATE_APPICON_NAMES` 声明 `window-light`、`leaf-dark` 和 `leaf-light`。打包时检查 IPA 内 `Info.plist` 的 `CFBundleAlternateIcons`。每款图标使用独立的 1024×1024 RGB 资源，由 iOS 裁切圆角。两款叶片沿用 `scripts/art/export-web-app-icons.py` 中的母图和底色搭配。

启动图按系统外观选图，在 2732×2732 画布中央显示圆角图标，浅色画布为米白，深色画布为棕色。

## 验证范围

个人版主应用已在 [GitHub Actions](https://github.com/chillyice/ihomy/actions/runs/50239370882) 用 Xcode 26.6 完成真机 arm64 Release 编译、模拟健康数据分批测试、Web 清单验签与解压及回滚测试和临时签名 IPA 校验。已核对主程序的 HealthKit 权限，个人重签后仍须在设备上验证。完整版的扩展仍需单独编译验证。

签名安装、启动、Face ID、EventKit 授权、PhotoKit 增量、后台刷新是否真被调度、四张卡片、
分享扩展、画中画这几条只能上机走查。架构、方法与参数已与 `frontend/src/native/*.js` 逐一对齐,
`IhomyShared.swift` 里打点用的接口字段也已与后端核对(`/schedule/occurrences`、`/public/calendar`、
`/public/weather`、`/book/summary`、`/notification/unread-count`、`/chat/unread`、
`/reminder/{id}/toggle-done`)。

⚠ 一个待实测的链接风险:`IhomyWidgets` 用了 `AppIntents`(iOS 16+ 的框架,交互勾选那段是 17+),扩展的
`IPHONEOS_DEPLOYMENT_TARGET` 跟着主工程设成 15.0。若 iOS 15 上加载该扩展时因 `AppIntents` 强链接失败,
两条路二选一:给 `IhomyWidgets` 加 `OTHER_LDFLAGS = ("-weak_framework", AppIntents)` 做弱链接,
或把该扩展的部署目标单独提到 16.0(App 仍保持 15.0)。实编后第一时间在 iOS 15 模拟器上确认一次。
