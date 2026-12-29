import SwiftUI
import UIKit
import Observation

// MARK: - 手机壳公共尺寸 / 安全区

/// 与 Web `MobileLayout.vue` / `MobileHeader.vue` / `MobileTabBar.vue` 共用的尺寸契约。
enum MobileChromeMetrics {
    static let islandStripHeight: CGFloat = 44
    static let islandMinTopInset: CGFloat = 54
    static let headerHeight: CGFloat = 44
    static let tabBarHeight: CGFloat = 52
    // MobileShellView.safeAreaInset 已占用底栏和系统安全区。
    static let pageBottomInset: CGFloat = 12
    static let coverCornerRadius: CGFloat = 14
    static let backToTopThreshold: CGFloat = 400
    static let backToTopSize: CGFloat = 46
    /// Web `.mobile-layout :deep(.back-to-top) { bottom: 52px + safe-bottom + 14px }`。
    static let backToTopBottomGap: CGFloat = 14

    static func keyWindow() -> UIWindow? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        return scenes.flatMap(\.windows).first(where: \.isKeyWindow)
            ?? scenes.flatMap(\.windows).first
    }

    static var topSafeInset: CGFloat {
        keyWindow()?.safeAreaInsets.top ?? 0
    }

    static var bottomSafeInset: CGFloat {
        keyWindow()?.safeAreaInsets.bottom ?? 0
    }
}

// MARK: - 语言偏好(对齐 Web `i18n/index.js`)

/// Web 语言键 `ihomy-lang`,支持 `zh-CN` / `en`;无效值回落系统首选语言。
enum MobileLocale {
    static let storageKey = "ihomy-lang"
    static let supported = ["zh-CN", "en"]

    static func isSupported(_ raw: String) -> Bool {
        supported.contains(raw)
    }

    static var systemDefault: String {
        let preferred = Locale.preferredLanguages.first?.lowercased() ?? "zh-cn"
        return preferred.hasPrefix("zh") ? "zh-CN" : "en"
    }

    static func resolve(_ stored: String) -> String {
        isSupported(stored) ? stored : systemDefault
    }

    static func isEnglish(_ locale: Locale) -> Bool {
        locale.identifier.lowercased().hasPrefix("en")
    }

    static func label(_ locale: Locale) -> String {
        isEnglish(locale) ? "EN" : "中"
    }

    static func t(_ zh: String, _ en: String, locale: Locale) -> String {
        isEnglish(locale) ? en : zh
    }
}

// MARK: - 光影总开关(对齐 Web `useSunLight` / `useDevice.lightAvailable`)

/// Web `lightAvailable = !isMobile || DEV/test/staging`:移动端生产包隐藏光影行,测试/开发构建才显示。
/// 本机偏好键 `ihomy:effects` 与 Web 共享,默认 `effectsEnabled = true`,写回时保留其余光影字段。
enum MobileLightEffects {
    static let storageKey = "ihomy:effects"

    @MainActor static var isAvailable: Bool {
        #if DEBUG || TEST || STAGING
        return true
        #else
        return UIDevice.current.userInterfaceIdiom == .pad || UIDevice.current.userInterfaceIdiom == .mac
        #endif
    }

    private static func readObject() -> [String: Any] {
        let raw: String?
        if let text = UserDefaults.standard.string(forKey: storageKey) {
            raw = text
        } else if let data = UserDefaults.standard.data(forKey: storageKey) {
            raw = String(data: data, encoding: .utf8)
        } else {
            raw = nil
        }
        guard let raw, let data = raw.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            return [:]
        }
        return obj
    }

    private static func boolValue(_ any: Any?, fallback: Bool) -> Bool {
        if let value = any as? Bool { return value }
        if let value = any as? NSNumber { return value.boolValue }
        return fallback
    }

    /// Web `hasEffectPreference`:未保存的字段按默认值 true / 'auto' 计算。
    private static func hasEffectPreference(_ obj: [String: Any]) -> Bool {
        let shadow = boolValue(obj["shadowEnabled"], fallback: true)
        let weather = boolValue(obj["weatherEffectEnabled"], fallback: true)
        let blobs = boolValue(obj["blobsEnabled"], fallback: true)
        let glass = boolValue(obj["glassEnabled"], fallback: true)
        let lamp = obj["lampMode"] as? String ?? "auto"
        return shadow || weather || blobs || glass || lamp != "off"
    }

    static var isEnabled: Bool {
        let obj = readObject()
        let master = boolValue(obj["effectsEnabled"], fallback: true)
        return master && hasEffectPreference(obj)
    }

    static func setEnabled(_ enabled: Bool) {
        var obj = readObject()
        // 对应 Web setter:首次打开总开关时若所有子项都关着,把子项恢复为默认开启。
        if enabled && !hasEffectPreference(obj) {
            obj["shadowEnabled"] = true
            obj["weatherEffectEnabled"] = true
            obj["blobsEnabled"] = true
            obj["glassEnabled"] = true
            obj["lampMode"] = "auto"
        }
        obj["effectsEnabled"] = enabled
        // Web watch 每次写回完整对象;这里补齐缺省键,已有字段不动。
        let defaults: [String: Any] = [
            "lampMode": "auto",
            "lampTemp": 30,
            "lampBrightness": 50,
            "shadowEnabled": true,
            "projectionStandard": "corrected",
            "shadowDepth": 130,
            "featherStrength": 50,
            "weatherEffectEnabled": true,
            "blobsEnabled": true,
            "glassEnabled": true
        ]
        for (key, value) in defaults where obj[key] == nil {
            obj[key] = value
        }
        if obj["projectionStandard"] as? String == "real" {
            obj["projectionStandard"] = "real"
        } else {
            obj["projectionStandard"] = "corrected"
        }
        guard let data = try? JSONSerialization.data(withJSONObject: obj),
              let text = String(data: data, encoding: .utf8) else { return }
        UserDefaults.standard.set(text, forKey: storageKey)
    }
}

// MARK: - 根 Tab 滚动协调

/// 根页 home / more / me 各持有一条滚动位置;用于回顶按钮显隐、灵动岛品牌条回顶与根页滚动记忆。
@MainActor
@Observable
final class MobileScrollCoordinator {
    var activeRoot: String = "home"
    private(set) var offsets: [String: CGFloat] = [:]
    private(set) var topRequestToken = UUID()
    private(set) var topRequestTab: String?
    private(set) var topRequestAnimated = true

    nonisolated static func space(_ tab: String) -> String {
        "ihomy-mobile-root-space-\(tab)"
    }

    nonisolated static func anchor(_ tab: String) -> String {
        "ihomy-mobile-root-top-\(tab)"
    }

    func offset(for tab: String) -> CGFloat {
        offsets[tab] ?? 0
    }

    func report(tab: String, offset: CGFloat) {
        let next = max(0, offset)
        guard offsets[tab] != next else { return }
        offsets[tab] = next
    }

    func requestScrollToTop(tab: String, animated: Bool = true) {
        topRequestTab = tab
        topRequestAnimated = animated
        topRequestToken = UUID()
    }

    func shouldScrollToTop(tab: String) -> Bool {
        topRequestTab == tab && activeRoot == tab
    }
}

struct MobileScrollOffsetPreferenceKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = max(value, nextValue())
    }
}

/// 贴在 ScrollView 内容顶部背景:把内容顶边在命名坐标空间中的偏移换算成滚动距离。
struct MobileRootScrollOffsetReader: View {
    let tab: String

    var body: some View {
        GeometryReader { proxy in
            let offset = -proxy.frame(in: .named(MobileScrollCoordinator.space(tab))).minY
            Color.clear.preference(key: MobileScrollOffsetPreferenceKey.self, value: max(0, offset))
        }
    }
}

// MARK: - 共用阴影 / 主题小工具

extension View {
    /// 标准卡片投影:暖居走 `--shadow` 双层阴影,其余主题用轻量黑影。
    @ViewBuilder
    func mobileStandardShadow(_ palette: ThemePalette, hover: Bool = false) -> some View {
        if palette.isWarm {
            self.warmStandardShadow(palette, hover: hover)
        } else {
            self.shadow(
                color: Color.black.opacity(hover ? 0.18 : 0.08),
                radius: hover ? 16 : 10,
                x: 0,
                y: hover ? 6 : 3
            )
        }
    }

    /// 手机根页 ScrollView 的滚动距离上报。
    func mobileRootScrollTracking(tab: String, coordinator: MobileScrollCoordinator) -> some View {
        self
            .coordinateSpace(name: MobileScrollCoordinator.space(tab))
            .onPreferenceChange(MobileScrollOffsetPreferenceKey.self) { offset in
                coordinator.report(tab: tab, offset: offset)
            }
    }
}

// MARK: - 灵动岛品牌条

/// Web `MobileLayout.vue` 的 `.island-strip`:iPhone 竖屏且顶部安全区 ≥54 时显示在根 Tab 顶部。
struct MobileIslandBrandStrip: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.locale) private var locale
    let onTap: () -> Void

    var body: some View {
        let palette = env.theme.palette
        Button(action: onTap) {
            HStack(spacing: 7) {
                MobileBrandIcon(palette: palette)
                    .frame(width: 24, height: 24)
                    .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                Text("ihomy")
                    .font(.system(size: 18, weight: .bold))
                    .tracking(-0.36)
                    .foregroundStyle(palette.brand)
            }
            .frame(height: MobileChromeMetrics.islandStripHeight)
            .padding(.horizontal, 16)
            .contentShape(Rectangle())
        }
        .buttonStyle(MobileIslandButtonStyle())
        .frame(maxWidth: .infinity)
        .frame(height: MobileChromeMetrics.islandStripHeight)
        .background(palette.background)
        .accessibilityLabel("ihomy · \(MobileLocale.t("回到顶部", "Back to top", locale: locale))")
    }
}

private struct MobileBrandIcon: View {
    let palette: ThemePalette

    private static let iconIds = ["window-dark", "window-light", "leaf-dark", "leaf-light"]

    /// 对齐 Web `useAppIconStore`:本机键 `ihomy:app-icon`,默认 window-dark,资源 `/app-icons/<id>/icon-96.png`。
    private var iconURL: URL? {
        let saved = UserDefaults.standard.string(forKey: "ihomy:app-icon") ?? ""
        let iconId = Self.iconIds.contains(saved) ? saved : "window-dark"
        return URL(string: "/app-icons/\(iconId)/icon-96.png", relativeTo: AppConfig.serverOrigin)
    }

    var body: some View {
        AsyncImage(url: iconURL) { phase in
            if let image = phase.image {
                image
                    .resizable()
                    .interpolation(.high)
                    .scaledToFit()
            } else {
                // 加载中/离线时用品牌叶标兜底,仍保持 24×24 / 圆角 6。
                ZStack {
                    RoundedRectangle(cornerRadius: 6, style: .continuous)
                        .fill(palette.brand)
                    Image(systemName: "leaf.fill")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.brandText)
                }
            }
        }
        .frame(width: 24, height: 24)
        .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
    }
}

private struct MobileIslandButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .opacity(configuration.isPressed ? 0.72 : 1)
            .animation(.easeOut(duration: 0.14), value: configuration.isPressed)
    }
}

// MARK: - 回顶按钮

/// Web `BackToTop.vue`:滚动超过 400pt 显示;46×46 品牌圆钮,移动端底栏上方 14pt。
struct MobileBackToTopButton: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.locale) private var locale
    let action: () -> Void

    var body: some View {
        let palette = env.theme.palette
        Group {
            if palette.isLiquid {
                Button(action: action) {
                    Image(systemName: "arrow.up")
                        .font(.headline)
                        .foregroundStyle(palette.text)
                        .frame(width: MobileChromeMetrics.backToTopSize, height: MobileChromeMetrics.backToTopSize)
                        .contentShape(Circle())
                }
                .buttonStyle(.plain)
                .liquidSurface(in: Circle(), interactive: true, fallback: palette.card)
            } else {
                classicButton(palette)
            }
        }
        .accessibilityLabel(MobileLocale.t("回到顶部", "Back to top", locale: locale))
    }

    private func classicButton(_ palette: ThemePalette) -> some View {
        Button(action: action) {
            Text("↑")
                .font(.system(size: 20))
                .foregroundStyle(palette.brandText)
                .frame(width: MobileChromeMetrics.backToTopSize, height: MobileChromeMetrics.backToTopSize)
                .background {
                    Circle()
                        .fill(palette.brand)
                        .mobileStandardShadow(palette)
                }
                .contentShape(Circle())
        }
        .buttonStyle(MobileBackToTopButtonStyle())
    }
}

private struct MobileBackToTopButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.94 : 1)
            .animation(.easeOut(duration: 0.15), value: configuration.isPressed)
    }
}

// MARK: - 聊天室壳锁标记

/// `.is-chat-route` 需要聊天页本身改成整屏 flex 布局(顶栏/底栏之间锁高、仅消息区滚动)。
/// 原生聊天页在范围外,这里先由外壳注入统一标记,供 ChatRootView / ChatRoomView 后续读取。
private struct MobileChatRouteLockedKey: EnvironmentKey {
    static let defaultValue = false
}

extension EnvironmentValues {
    var mobileChatRouteLocked: Bool {
        get { self[MobileChatRouteLockedKey.self] }
        set { self[MobileChatRouteLockedKey.self] = newValue }
    }
}
