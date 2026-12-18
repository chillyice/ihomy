# ihomy iOS 客户端(Capacitor 8 壳)

把 `frontend/` 的 Web 产物装进 iOS 容器,并把 Android 侧已有的原生能力在 iOS 上补齐。
编译需要 macOS 和 [Xcode 26 或更高版本](https://capacitorjs.com/docs/v8/getting-started/environment-setup)。使用 Windows 时可通过下方的 GitHub Actions 打包。

```bash
cd frontend
npm run ios:sync   # app 模式构建前端 + npx cap sync ios(同步 Web 产物与 SPM 依赖)
npm run ios:open   # 用 Xcode 打开 ios/App/App.xcodeproj
```

依赖走 **SPM**(`App/CapApp-SPM/Package.swift`),**没有 CocoaPods / Podfile**。

## 个人 iPhone 试装

[`iOS personal IPA`](../../.github/workflows/ios-ipa.yml) 在包含此工作流的 `codex/ios-ipa` 或 `main` 分支收到前端、打包脚本或工作流变更时自动运行，跳过仅 Android 的改动。工作流进入默认分支后也能在 Actions 页面手动触发。

1. 在 GitHub 的 Actions 页面打开对应提交的 **iOS personal IPA**，下载 Artifacts 里的 `ihomy-ios-<序号>-unsigned`。解压 ZIP 一次，保留里面的 `.ipa` 和 `.sha256`。产物保存 7 天。
2. 在 Windows 上用 `Get-FileHash -Algorithm SHA256 <IPA路径>` 和校验文件核对。安装前确认产物来自自己信任的提交。
3. [Sideloadly](https://sideloadly.io/) 是第三方本地签名工具。用数据线连接并信任电脑，选中自己的设备与 IPA，在本机完成 Apple 账户签名安装。不要把密码或验证码提交到仓库或云端构建。
4. 按 iPhone 提示在“设置 → 通用 → VPN 与设备管理”中信任自己的开发者身份。iOS 16 及以上如有提示，在“设置 → 隐私与安全性 → 开发者模式”开启并重启确认。[免费个人签名](https://developer.apple.com/help/account/basics/about-your-developer-account)有效期为 7 天，到期需重新签名。更新时沿用同一账户和应用标识。

个人版使用仓库 `VERSION` 和正式 API，云端不需要 Apple 证书或业务令牌。脚本在临时工程中仅构建 Release 主应用，关闭 App Group 访问，省略小组件和分享扩展。它检查真机 arm64、网页资源和包结构。签名及启动仍需在自己的手机上验证。

在仓库根执行 `python scripts/build-ios-ipa.py --check` 可检查目标依赖。macOS 上先在 `frontend` 安装依赖并执行 `npm run ios:sync`，再回到根目录运行 `python3 scripts/build-ios-ipa.py /tmp/ihomy-ipa`。

## 三个 target

| target | Bundle ID | 产物 | 说明 |
|--------|-----------|------|------|
| `App` | `top.ihomy.app` | App.app | Capacitor WebView 壳 + 13 个本地插件 |
| `IhomyWidgets` | `top.ihomy.app.IhomyWidgets` | .appex | WidgetKit 四张卡(今日/提醒/纪念日/记账),`@main IhomyWidgetsBundle` |
| `IhomyShare` | `top.ihomy.app.IhomyShare` | .appex | 分享扩展,收图/视频/文件/文本/URL 落 App Group 收件箱 |

App Group 统一 `group.top.ihomy.app`,三 target 共用同一份 `App/App.entitlements`(只有 App Group 一项)。
共享代码在 `App/App/IhomyShared.swift`(App Group 读写、`IhomyAPI`、`IhomyWidgetStore`、`IhomyWeather`、
`IhomyNotify`、`IhomyBackground`、`IhomyShareStore`、`IhomyCrashStore`),**两个扩展是独立进程,不加载 Capacitor**,
靠 `SWIFT_ACTIVE_COMPILATION_CONDITIONS = IHOMY_EXTENSION` 把主 App 专属代码挡在外面。

部署目标 iOS 15.0 / Swift 5.0;iOS 16、17 的 API(`requestFullAccessToEvents`、`containerBackground`、
`Button(intent:)`、`AppIntent`)全部 `#available` 包裹,低版本走退化分支。

## 13 个插件 ↔ 前端调用点

插件**必须**与 `frontend/src/native/*.js` 的 `registerPlugin('...')` 同名同参,并且在
`MainViewController.capacitorDidLoad()` 里 `bridge.registerPluginInstance(...)` —— 壳里没有插件清单,
少注册一个就是「JS 调用直接 rejected」。

| 插件(jsName) | Swift 文件 | 前端入口 | 能力 |
|--------------|-----------|---------|------|
| `IhomyBiometric` | IhomyPluginsLite | `native/biometric.js` | Face ID / Touch ID 校验 |
| `IhomyHaptics` | IhomyPluginsLite | `native/haptics.js`、`utils/haptics.js` | 触感五档(`UIImpactFeedbackGenerator` 等) |
| `IhomyScreen` | IhomyPluginsLite | `native/screen.js` | 防截屏(切后台/录屏遮罩)、常亮 |
| `IhomyCall` | IhomyPluginsLite | `native/call.js` | 麦克风/摄像头权限 |
| `IhomySpeech` | IhomyPluginsLite | `native/speech.js` | 语音识别(`SFSpeechRecognizer`) |
| `IhomyCamera` | IhomyPluginsLite | `native/camera.js` | 拍照(`UIImagePickerController`) |
| `IhomyCalendar` | IhomyPluginsData | `native/calendarExport.js` | EventKit 导出/清理/读事件 |
| `IhomyPhotoBackup` | IhomyPluginsData | `native/photoBackup.js` | PhotoKit 增量备份 |
| `IhomyShare` | IhomyPluginsData | `native/shareInbox.js` | 分享扩展收件箱 |
| `IhomyDiagnostics` | IhomyPluginsData | `native/diagnostics.js` | 崩溃日志列表/读取/清理 |
| `IhomyWidgets` | IhomyPluginsSystem | `native/widgets.js`、`native/live.js` | 卡片令牌/缓存刷新/常驻卡片/天气推送设置 |
| `IhomyUpdater` | IhomyPluginsSystem | `native/updater.js` | App Store 模式:`canInstall` 恒 false,下载安装一律 `not-supported` |
| `IhomyPip` | IhomyPluginsSystem | `native/pip.js` | 画中画(JS 注入 `webkitSetPresentationMode`) |

## 与 Android 的三处差异(不要「补齐」)

1. **应用内自更新 → App Store**:iOS 不允许 App 自己装包,设置页在 iOS 只显示「去 App Store」;
   `IhomyUpdater` 保留同名方法只为 JS 分支不炸。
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

`AppIcon.appiconset` 与 `Splash.imageset` 使用 `frontend/src/assets/brand/` 下的 `ihomy-window.png` 和 `ihomy-window-dark.png`。
左扇叶始终为牛油果绿。浅色图标为棕底、米白右扇，深色图标为米白底、棕色右扇。
桌面图标以 1024×1024 RGB 格式铺满画布，由 iOS 裁切圆角。iOS 18 起可选用深色桌面图标。
启动图按系统外观选图，在 2732×2732 画布中央显示圆角图标，浅色画布为米白，深色画布为棕色。

## 验证范围

个人版主应用已在 [GitHub Actions](https://github.com/chillyice/ihomy/actions/runs/50226190915) 用 Xcode 26.6 完成真机 arm64 Release 编译和未签名 IPA 校验。完整版的扩展仍需单独编译验证。

签名安装、启动、Face ID、EventKit 授权、PhotoKit 增量、后台刷新是否真被调度、四张卡片、
分享扩展、画中画这几条只能上机走查。架构、方法与参数已与 `frontend/src/native/*.js` 逐一对齐,
`IhomyShared.swift` 里打点用的接口字段也已与后端核对(`/schedule/occurrences`、`/public/calendar`、
`/public/weather`、`/book/summary`、`/notification/unread-count`、`/chat/unread`、
`/reminder/{id}/toggle-done`)。

⚠ 一个待实测的链接风险:`IhomyWidgets` 用了 `AppIntents`(iOS 16+ 的框架,交互勾选那段是 17+),扩展的
`IPHONEOS_DEPLOYMENT_TARGET` 跟着主工程设成 15.0。若 iOS 15 上加载该扩展时因 `AppIntents` 强链接失败,
两条路二选一:给 `IhomyWidgets` 加 `OTHER_LDFLAGS = ("-weak_framework", AppIntents)` 做弱链接,
或把该扩展的部署目标单独提到 16.0(App 仍保持 15.0)。实编后第一时间在 iOS 15 模拟器上确认一次。
