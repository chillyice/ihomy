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
