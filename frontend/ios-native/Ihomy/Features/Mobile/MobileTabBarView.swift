import SwiftUI
import UIKit

/// 手机底部导航栏:逐段翻译 Web `MobileTabBar.vue`。
/// 五格均分(指示条同轨道按百分比平移),中间拍摄键 50×50 上浮 34pt,长按任意格 550ms 进入配置。
struct MobileTabBarView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.locale) private var locale
    let items: [ResolvedMobileTab]
    let activeCode: String
    let capturing: Bool
    let onPick: (ResolvedMobileTab) -> Void
    let onEdit: () -> Void

    private var activeIndex: Int {
        items.firstIndex(where: { $0.code == activeCode }) ?? -1
    }

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        let palette = env.theme.palette
        let primary = env.theme.primaryColor
        ZStack(alignment: .topLeading) {
            // 指示条与五格共用轨道:栏体左右安全区 padding 不参与百分比宽度计算。
            GeometryReader { proxy in
                let count = max(items.count, 1)
                let slot = proxy.size.width / CGFloat(count)
                if activeIndex >= 0 {
                    UnevenRoundedRectangle(
                        topLeadingRadius: 0,
                        bottomLeadingRadius: 3,
                        bottomTrailingRadius: 3,
                        topTrailingRadius: 0,
                        style: .continuous
                    )
                    .fill(palette.leaf)
                    .frame(width: 28, height: 3)
                    .position(x: slot * CGFloat(activeIndex) + slot / 2, y: 1.5)
                    .animation(reduceMotion ? nil : .easeOut(duration: 0.32), value: activeIndex)
                }
            }
            .allowsHitTesting(false)

            HStack(spacing: 0) {
                ForEach(items) { item in
                    MobileTabSlotView(
                        item: item,
                        isActive: item.code == activeCode,
                        capturing: capturing,
                        isDark: env.theme.mode == .dusk,
                        locale: locale,
                        palette: palette,
                        primary: primary,
                        onPick: { onPick(item) },
                        onEdit: onEdit
                    )
                }
            }
            .frame(height: 56)
        }
        .frame(height: 56)
        .frame(maxWidth: .infinity)
        .background {
            ZStack {
                if palette.isWarm {
                    WarmClothBackground(palette: palette)
                } else {
                    Rectangle().fill(.ultraThinMaterial)
                    Rectangle().fill(env.theme.mode == .dusk ? palette.card.opacity(0.92) : Color.white.opacity(0.92))
                }
            }
            .ignoresSafeArea(edges: [.bottom, .horizontal])
        }
        .overlay(alignment: .top) {
            Rectangle()
                .fill(env.theme.mode == .dusk ? Color.white.opacity(0.08) : Color.black.opacity(0.06))
                .frame(height: 1)
        }
    }
}

private struct MobileTabSlotView: View {
    let item: ResolvedMobileTab
    let isActive: Bool
    let capturing: Bool
    let isDark: Bool
    let locale: Locale
    let palette: ThemePalette
    let primary: Color
    let onPick: () -> Void
    let onEdit: () -> Void

    @State private var suppressTap = false

    private var symbol: String {
        switch item.code {
        case "home": return "house.fill"
        case "more": return "square.grid.2x2"
        case "me": return "person"
        case "capture": return "camera"
        default: return MobileNavigation.iconSymbol(for: item.code)
        }
    }

    private var label: String {
        switch item.shellTab ?? "" {
        case "home": return MobileLocale.t("首页", "Home", locale: locale)
        case "more": return MobileLocale.t("更多", "More", locale: locale)
        case "me": return MobileLocale.t("我的", "Me", locale: locale)
        default:
            if item.capture { return MobileLocale.t("拍摄", "Capture", locale: locale) }
            return item.displayTitle
        }
    }

    private var tint: Color {
        isActive ? palette.leafInk : palette.textSecondary
    }

    var body: some View {
        if item.capture {
            captureSlot
        } else {
            regularSlot
        }
    }

    private var regularSlot: some View {
        Button {
            if suppressTap {
                suppressTap = false
                return
            }
            onPick()
        } label: {
            VStack(spacing: 2) {
                MobileTabIcon(symbol: symbol, tint: tint, isActive: isActive)
                Text(label)
                    .font(.system(size: 11))
                    .foregroundStyle(tint)
                    .lineLimit(1)
                    .truncationMode(.tail)
                    .padding(.horizontal, 2)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .contentShape(Rectangle())
        }
        .buttonStyle(MobileTabItemButtonStyle())
        .simultaneousGesture(
            LongPressGesture(minimumDuration: 0.55).onEnded { _ in
                suppressTap = true
                onEdit()
            }
        )
        .accessibilityLabel(label)
        .accessibilityAddTraits(isActive ? .isSelected : [])
    }

    /// 中间「拍摄」:对应 Web `.capture-btn` 50×50、`margin-top: -34px`,
    /// 56pt 栏内圆顶落在 -14pt(圆心 y=11pt)。80×80 命中区居中后上移 17pt 得到同一落点。
    private var captureSlot: some View {
        Button {
            if suppressTap {
                suppressTap = false
                return
            }
            onPick()
        } label: {
            MobileCaptureCircle(
                capturing: capturing,
                palette: palette,
                primary: primary,
                isDark: isDark
            )
            .frame(width: 80, height: 80)
            .contentShape(Rectangle())
        }
        .buttonStyle(MobileCaptureButtonStyle())
        .simultaneousGesture(
            LongPressGesture(minimumDuration: 0.55).onEnded { _ in
                suppressTap = true
                onEdit()
            }
        )
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .accessibilityLabel(label)
    }
}

/// Tab 图标:Web `.tab-item .tab-icon` 22px;选中 `translateY(-2px) scale(1.1)`,按压 `scale(0.9)`。
private struct MobileTabIcon: View {
    let symbol: String
    let tint: Color
    let isActive: Bool
    @Environment(\.tabSlotPressed) private var pressed
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        Image(systemName: symbol)
            .font(.system(size: 22))
            .foregroundStyle(tint)
            .frame(width: 24, height: 24)
            .offset(y: (!pressed && isActive) ? -2 : 0)
            .scaleEffect(pressed ? 0.9 : (isActive ? 1.1 : 1))
            .animation(reduceMotion ? nil : .spring(response: 0.28, dampingFraction: 0.78), value: pressed)
            .animation(reduceMotion ? nil : .spring(response: 0.28, dampingFraction: 0.78), value: isActive)
    }
}

/// 中间拍摄键圆面:160° 品牌渐变 + 3pt 描边 + 双层投影;右侧按压缩放 0.92。
private struct MobileCaptureCircle: View {
    let capturing: Bool
    let palette: ThemePalette
    let primary: Color
    let isDark: Bool
    @Environment(\.tabSlotPressed) private var pressed
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        ZStack {
            Circle()
                .fill(
                    LinearGradient(
                        colors: [palette.brand, primary],
                        startPoint: UnitPoint(x: 0.33, y: 0.03),
                        endPoint: UnitPoint(x: 0.67, y: 0.97)
                    )
                )
                .frame(width: 50, height: 50)
                .overlay(
                    Circle()
                        .strokeBorder(
                            isDark ? palette.card.opacity(0.92) : Color.white.opacity(0.92),
                            lineWidth: 3
                        )
                )
                // Web `:active` 把 box-shadow 收成单层 `0 3px 10px brand .34`。
                .shadow(color: palette.brand.opacity(pressed ? 0.34 : 0.42), radius: pressed ? 5 : 10, x: 0, y: pressed ? 3 : 6)
                .shadow(color: Color.black.opacity(pressed ? 0 : 0.12), radius: pressed ? 0 : 4, x: 0, y: pressed ? 0 : 2)
                .overlay {
                    if capturing {
                        MobileCaptureSpinner()
                    } else {
                        Image(systemName: "camera")
                            .font(.system(size: 26, weight: .medium))
                            .foregroundStyle(.white)
                    }
                }
                .scaleEffect(pressed ? 0.92 : 1)
                .offset(y: -17)
                .animation(reduceMotion ? nil : .spring(response: 0.24, dampingFraction: 0.78), value: pressed)
        }
    }
}

/// 20×20 白环加载:3/4 半透明白 + 顶部高亮弧,0.8s 线性旋转(减弱动效 2.4s)。
private struct MobileCaptureSpinner: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var spinning = false

    var body: some View {
        ZStack {
            Circle()
                .inset(by: 1)
                .stroke(Color.white.opacity(0.45), lineWidth: 2)
            Circle()
                .inset(by: 1)
                .trim(from: 0, to: 0.25)
                .stroke(Color.white, lineWidth: 2)
                .rotationEffect(.degrees(-90))
        }
        .frame(width: 20, height: 20)
        .rotationEffect(.degrees(spinning ? 360 : 0))
        .animation(
            .linear(duration: reduceMotion ? 2.4 : 0.8).repeatForever(autoreverses: false),
            value: spinning
        )
        .onAppear { spinning = true }
    }
}

/// 把 `ButtonStyle` 的按压态传进 label 子树(Web `:active` 只作用于图标/圆面)。
private struct TabSlotPressedKey: EnvironmentKey {
    static let defaultValue = false
}

private extension EnvironmentValues {
    var tabSlotPressed: Bool {
        get { self[TabSlotPressedKey.self] }
        set { self[TabSlotPressedKey.self] = newValue }
    }
}

private struct MobileTabItemButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .environment(\.tabSlotPressed, configuration.isPressed)
            .animation(.easeOut(duration: 0.16), value: configuration.isPressed)
    }
}

private struct MobileCaptureButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .environment(\.tabSlotPressed, configuration.isPressed)
            .animation(.easeOut(duration: 0.16), value: configuration.isPressed)
    }
}
