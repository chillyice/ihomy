import SwiftUI

/// 仅用于流动玻璃主题的悬浮控件和设置预览。内容卡片使用系统分组背景。
private struct LiquidSurface<S: Shape>: ViewModifier {
    let shape: S
    let tint: Color?
    let interactive: Bool
    let fallback: Color
    @Environment(\.ihomyGlassEnabled) private var glassEnabled
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        if #available(iOS 26.0, *), glassEnabled && !reduceTransparency {
            content.glassEffect(.regular.tint(tint).interactive(interactive && !reduceMotion), in: shape)
        } else {
            content
                .background(fallback, in: shape)
                .overlay(shape.stroke(Color(uiColor: .separator), lineWidth: 1).allowsHitTesting(false))
        }
    }
}

extension View {
    func liquidSurface<S: Shape>(in shape: S, tint: Color? = nil, interactive: Bool = false,
                                 fallback: Color) -> some View {
        modifier(LiquidSurface(shape: shape, tint: tint, interactive: interactive, fallback: fallback))
    }

    @ViewBuilder
    func liquidControlGroup(_ enabled: Bool, spacing: CGFloat = 4) -> some View {
        if #available(iOS 26.0, *), enabled {
            GlassEffectContainer(spacing: spacing) { self }
        } else {
            self
        }
    }

    func ihomyField(palette: ThemePalette) -> some View {
        let radius: CGFloat = palette.isWarm ? 11 : 14
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        return self
            .textFieldStyle(.plain)
            .padding(.horizontal, 14)
            .padding(.vertical, palette.isWarm ? 11 : 12)
            .background(
                shape.fill(palette.isWarm ? palette.card : palette.backgroundSecondary.opacity(0.6))
            )
            .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
    }
}

/// 主操作按钮样式(填充品牌色)。
struct PrimaryActionButtonStyle: ButtonStyle {
    @Environment(\.horizontalSizeClass) private var sizeClass
    let palette: ThemePalette

    @ViewBuilder
    func makeBody(configuration: Configuration) -> some View {
        let label = configuration.label
            .font(palette.isWarm ? .system(size: 15, weight: .semibold) : .headline)
            .foregroundStyle(palette.brandText)
            .frame(maxWidth: .infinity)
            .padding(.vertical, sizeClass == .compact ? 8 : palette.isWarm ? 11 : 13)
            .frame(minHeight: sizeClass == .compact ? 38 : 44)
        if palette.isLiquid {
            label.liquidSurface(in: Capsule(), tint: palette.brand, interactive: true, fallback: palette.brand)
        } else {
            label.background(
                palette.brand.opacity(configuration.isPressed ? 0.82 : 1),
                in: RoundedRectangle(cornerRadius: palette.isWarm ? 11 : 14, style: .continuous)
            )
        }
    }
}
