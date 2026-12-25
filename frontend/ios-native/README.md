# ihomy iOS 原生客户端（SwiftUI）

独立原生工程，与现有 `frontend/ios/` 的 Capacitor 壳并行。目标、排期与阶段状态见 [iOS 原生客户端开发计划](../../docs/设计想法/功能/iOS原生客户端-开发计划.md)。

## 环境

- Xcode 26（iOS 26 SDK 才能编译 `glassEffect` 分支）
- [XcodeGen](https://github.com/yonaskolb/XcodeGen)：`brew install xcodegen`
- 最低系统 iOS 17.0，Swift 5 语言模式（`SWIFT_VERSION = 5.0`）

`.xcodeproj` 由 `project.yml` 生成且不入库，改工程配置请改 `project.yml`。

## 构建与测试（macOS）

```bash
cd frontend/ios-native
xcodegen generate
xcodebuild -project IhomyNative.xcodeproj -scheme Ihomy \
  -destination 'platform=iOS Simulator,name=iPhone 17' \
  test CODE_SIGNING_ALLOWED=NO
```

真机架构无签名编译：

```bash
xcodebuild -project IhomyNative.xcodeproj -scheme Ihomy \
  -configuration Release -destination 'generic/platform=iOS' \
  CODE_SIGNING_ALLOWED=NO build
```

Windows 开发机不能编译 Swift，推分支后在 GitHub Actions 手动触发 **iOS Native compile check**（`.github/workflows/ios-native-check.yml`）。

## TestFlight 签名与上传

[`iOS Native TestFlight`](../../.github/workflows/ios-native-testflight.yml) 仅手动触发：用 App Store Connect API Key 自动管理描述文件，固定使用导入的 Apple Distribution 证书归档并上传 TestFlight。前置条件：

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

`distribution.cer` 是备案登记的那张证书，必须一直用它签名；不要让 Xcode 自动另建证书。工作流默认用 `github.run_number` 作为 `CFBundleVersion`，可填 `build_number` 覆盖；把 `upload` 设为 `false` 时只导出 IPA 产物（7 天），不上传。上传完成后在 App Store Connect → TestFlight 等待处理，把账号加入内部测试，iPhone 用 TestFlight App 安装。

## 目录

```
Config/App.xcconfig          # MARKETING_VERSION、Bundle ID、API 基址、App Group
project.yml                  # 工程描述（App + 单测）
Ihomy/
  App/                       # IhomyApp、AppEnvironment、RootView
  Core/
    Config/AppConfig.swift
    Networking/              # HTTPClient、APIClient、APIEnvelope、APIError
    Auth/                    # SessionStore、KeychainStore、JWT、AuthModels
    Theme/                   # ThemeStore、三主题六套色板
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
- 令牌只存 Keychain；密码、令牌不进 UserDefaults 与日志。
- 后端契约沿用现有 REST 接口：成功码 0，业务失败 HTTP 200 + 非 0 业务码，鉴权 401 才清会话。
- iOS 26 的 `glassEffect` 必须放在 `if #available(iOS 26.0, *)` 里，旧系统走 `ultraThinMaterial` 降级。
