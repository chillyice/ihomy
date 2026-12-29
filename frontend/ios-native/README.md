# ihomy iOS 原生客户端（SwiftUI）

独立原生工程，与现有 `frontend/ios/` 的 Capacitor 壳并行。目标、排期与阶段状态见 [iOS 原生客户端开发计划](../../docs/设计想法/功能/iOS原生客户端-开发计划.md)。

## 环境

- Xcode 26（iOS 26 SDK 才能编译 `glassEffect` 分支）
- [XcodeGen](https://github.com/yonaskolb/XcodeGen)：`brew install xcodegen`
- 最低系统 iOS 17.0，Swift 5 语言模式（`SWIFT_VERSION = 5.0`）

`.xcodeproj` 由 XcodeGen 生成且不入库。手机工程用 `project.yml`，配对手表和表盘用 `project-watch.yml` 合并生成。先核对[Apple 后台操作清单](../../scripts/ios-release/apple-setup.md)。

## 构建与测试（macOS）

在仓库根执行以下命令。

```bash
bash frontend/ios-native/verify.sh
```

如需手表伴侣和表盘，改用 `bash frontend/ios-native/verify.sh --with-watch`。脚本检查所选平台的 SDK 26 及仓库版本，用 XcodeGen 生成工程，在已启动或首个可用的 iPhone 模拟器上运行方案中的测试，再做无签名真机 Release 编译。核对三包或五包的标识、版本、扩展类型、隐私清单及可执行文件。测试宿主使用本机回环地址，避免启动时请求线上 API。不会签名或上传。可通过 `IHOMY_SIMULATOR_UDID` 指定设备，用 `IHOMY_DERIVED_DATA` 指定构建目录。

单独执行模拟器测试时使用以下命令。

```bash
cd frontend/ios-native
xcodegen generate
xcodebuild -project IhomyNative.xcodeproj -scheme Ihomy \
  -destination 'platform=iOS Simulator,name=iPhone 17' \
  'IHOMY_API_BASE=https://127.0.0.1:1/api' test CODE_SIGNING_ALLOWED=NO
```

真机架构无签名编译：

```bash
xcodebuild -project IhomyNative.xcodeproj -scheme Ihomy \
  -configuration Release -destination 'generic/platform=iOS' \
  CODE_SIGNING_ALLOWED=NO build
```

Windows 可以跑纯 Swift 用例和工程预检。Apple SDK 编译需要 Mac。获准使用 **iOS Native compile check** 时，手机保持默认，含手表选择 `with_watch=true`。要验设备 Release 保持 `macOnly=false` 和 `hosted=false`。

## 真机验收

模拟器测试和无签名编译无法验证签名、扩展共享容器、后台调度和真实权限弹窗。用签名匹配的 iPhone、测试服务、两户测试账号和非私人样本执行。先在 `Config/Local.xcconfig` 指向测试后端，检查扩展的请求也使用测试地址。

- 在设置中打开健康数据，选择仅含虚构记录的 ZIP 或 XML，在预览时取消并确认没有提交。重新选择，开始后暂停再继续。切家、退出、关闭窗口后检查文件名和记录数均已清空。内嵌导入依赖同版本站点的 `/settings/health/import`，无需为导入开启 HealthKit。
- 主程序打开站内 Web 页面，验证短期凭证过期后自动续期、站外跳转和切家。切家时延迟返回的请求不能覆盖新家庭。开启应用锁后检查冷启动、返回前台、取消验证及退出登录。检查跟随太阳的明暗切换和手动模式。
- 在设置中验证 Wi-Fi 自动检查开关、24 小时内抑制重复成功查询以及断网启动。仅查询本仓库主分支成功的原生构建，构建成功不能证明已上架。导出诊断文本并检查其中仅有版本、后台刷新状态与分类计数，清空后再导出核对。没有采集完整崩溃堆栈或网页报错。
- 从桌面添加小组件，在应用内切换家庭，再点旧提醒。小组件只能操作当前家庭当日未完成的提醒。退出或凭证失效后旧内容应消失。用系统分享扩展传入一项测试内容，回到应用核对接收结果。
- 在设置中打开日程通知，检查未来 30 天内的事项、重复提醒、23 点至次日 6 点的顺延、已完成和他人分享的过滤。撤回权限、关闭通知、切家后核对待投递列表。本地提醒默认可用。日常远程推送需单独准备签名和服务端配置，见[推送及关联链接](../../scripts/ios-release/push-links.md)。
- 分别测试手机日历只读展示与未来 90 天导出。打开同步前确认目标账户，系统没有本地日历源时会使用默认日历账户。重复同步不应增加副本。切家或清空导出时保留用户手动新建的同名事项。撤回完整访问后无法清理已有条目，恢复权限后再清空。
- 用完整和有限照片权限各测一轮。检查近 90 天原图的发现、Wi-Fi 与充电限制、重复内容跳过、断网重试、锁屏续传、切家取消及手动上传进度。前台扫描并提交队列，后台 URLSession 只负责已提交的传输，系统决定调度时间。强制退出后重新打开应用核对恢复情况。

## TestFlight 签名与上传

[`iOS Native TestFlight`](../../.github/workflows/ios-native-testflight.yml) 仅手动触发。`with_watch` 默认关闭。开启时检查五包结构，导出模式同时验证手表及表盘签名。临时执行器归档时保留 App Group 等权限，避免为每台新机器生成开发证书。Xcode 在导出阶段使用已导入的 Apple Distribution 证书及 App Store Connect API Key 自动管理描述文件。默认 `upload=false`，校验主程序、分享扩展和小组件签名及权限后保留分发 IPA。只有手动勾选 `upload` 才会发往 TestFlight。

运行前检查以下配置。

1. App Store Connect 已有 App 记录，Bundle ID 为 `top.ihomy.app`。
2. Developer 后台已有三个 App ID：`top.ihomy.app`、`top.ihomy.app.widgets`、`top.ihomy.app.share`，均已开启 App Groups 并关联 `group.top.ihomy.app`。
3. 仓库 Secrets（Settings → Secrets and variables → Actions）：
   - `APPLE_TEAM_ID`：`798YN4DY7Y`
   - `ASC_KEY_ID`、`ASC_ISSUER_ID`：App Store Connect → 用户和访问 → 集成 → App Store Connect API 的 Team Key
   - `ASC_KEY_P8`：下载的 `.p8` 文件的 Base64（`base64 -w0 AuthKey_XXXX.p8`）
   - `IOS_DIST_CERT_P12`：备案对应的 Apple Distribution 证书 + 私钥导出的 `.p12` 的 Base64
   - `IOS_DIST_CERT_PASSWORD`：`.p12` 的导出密码

`distribution.cer` + `ihomy_dist_key.pem` 导出 `.p12`（OpenSSL 3 加 `-legacy`，macOS `security import` 才认）：

```bash
cd /d/WorkSpace/ihomy/ICP
openssl pkcs12 -export -legacy -inkey ihomy_dist_key.pem -in distribution.cer \
  -out ihomy_dist.p12 -name "Apple Distribution: shang gao (798YN4DY7Y)"
base64 -w0 ihomy_dist.p12
```

如已用 `distribution.cer` 办理备案，签名前核对备案记录及实际签名证书。证书到期或轮换时重新核对备案要求。工作流默认用 `github.run_number` 作为 `CFBundleVersion`，可填 `build_number` 覆盖；把 `upload` 设为 `false` 时只导出 IPA 产物（7 天），不上传。上传完成后在 App Store Connect → TestFlight 等待处理，把账号加入内部测试，iPhone 用 TestFlight App 安装。

### 核实内测分发

上传成功只说明 Apple 接收了归档。可由仓库所有者在 `main` 手动运行 [iOS TestFlight internal access](../../.github/workflows/ios-native-internal.yml)。版本填写本次 `VERSION` 去掉前缀 V 的值，构建号取签名工作流的实际 `CFBundleVersion`。默认只核对，不修改分发范围。

启用 `assign` 时，脚本等待目标 iOS 构建处理成功，核对已关联 19.48（22）的唯一非公开手动内测组、唯一成员和账号持有人身份。只补充这个构建的访问关系，已有访问时直接回读。列表分页未读完、成员变化、构建不明确、合规待处理时会退出。以日志中的 `ACCESS_AFTER YES` 和 `IN_BETA_TESTING` 确认内测可用。工作流不会邀请新成员、打开公开链接、提交外测或送审上架。

本地可执行 `node --test scripts/ios-release/testflight-internal.test.mjs`。测试使用模拟响应，无需 Apple 凭证。

## 目录

```
Config/App.xcconfig          # MARKETING_VERSION、Bundle ID、API 基址、App Group
project.yml                  # 工程描述（App、Widget、分享扩展及单测）
Ihomy/
  App/                       # IhomyApp、AppEnvironment、RootView
  Core/
    Config/AppConfig.swift
    Networking/              # HTTPClient、APIClient、APIEnvelope、APIError
    Auth/                    # SessionStore、KeychainStore、JWT、AuthModels
    Theme/                   # ThemeStore、跨平台色板与 iOS 原生语义色
    DesignSystem/            # GlassSurface、表单与主按钮样式
    Models/                  # 各模块 DTO（随阶段补充）
  Features/
    Auth/                    # 登录 + 图形验证码、强制改密
    Main/                    # 五 Tab 主壳
    Home/                    # 首页（阶段 0 最小版）
    Me/                      # 资料、主题切换、退出登录
    Shared/                  # 占位模块页
  Resources/                 # Info.plist、entitlements、Assets、PrivacyInfo
IhomyTests/                  # JWT / 响应包 / 会话与 401 重放单测
```

## 约定

- 版本号唯一来源是仓库根 `VERSION`；迭代时同步 `Config/App.xcconfig` 的 `MARKETING_VERSION`（不带 `V` 前缀），CI 会校验一致。
- 本地覆盖配置写在 `Config/Local.xcconfig`（已忽略），例如换调试后端：
  `IHOMY_API_BASE = https:/$()/192.168.1.10:8080/api`（`//` 在 xcconfig 中是注释，用 `$()` 拆开）。
- 主会话凭证只存 Keychain。App Group 的 `widget_token` 仅保存受限的 WIDGET 凭证，按账号和家庭验证。禁止将主会话、密码或令牌写入日志。
- 后端契约沿用现有 REST 接口：成功码 0，业务失败 HTTP 200 + 非 0 业务码，鉴权 401 才清会话。
- 仅 iOS / iPadOS 26 及以上原生客户端提供流动玻璃。设置和壁纸共用 `IhomyThemeID.available`，旧系统将历史选择迁移到暖居并保留晨暮偏好。系统降低透明度或关闭毛玻璃时使用实色控件，网页始终使用跨平台主题。
