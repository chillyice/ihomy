import SwiftUI

/// 玻璃材质容器:优先系统 Liquid Glass(iOS 26+),旧系统用 ultraThinMaterial,
/// 开启「降低透明度」时退回实色卡片。
struct GlassSurfaceModifier: ViewModifier {
    @Environment(\.ihomyGlassEnabled) private var glassEnabled
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency

    var cornerRadius: CGFloat = 24
    var fill: Color = .white

    @ViewBuilder
    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
        if reduceTransparency || !glassEnabled {
            content
                .background(fill, in: shape)
                .overlay(shape.strokeBorder(Color.primary.opacity(0.08), lineWidth: 1))
        } else if #available(iOS 26.0, *) {
            content.glassEffect(.regular, in: shape)
        } else {
            content
                .background(.ultraThinMaterial, in: shape)
                .overlay(shape.strokeBorder(Color.white.opacity(0.18), lineWidth: 1))
                .shadow(color: .black.opacity(0.08), radius: 18, y: 8)
        }
    }
}

extension View {
    func glassSurface(cornerRadius: CGFloat = 24, fill: Color = .white) -> some View {
        modifier(GlassSurfaceModifier(cornerRadius: cornerRadius, fill: fill))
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
    let palette: ThemePalette

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(palette.isWarm ? .system(size: 15, weight: .semibold) : .headline)
            .foregroundStyle(palette.brandText)
            .frame(maxWidth: .infinity)
            .padding(.vertical, palette.isWarm ? 11 : 13)
            .frame(minHeight: 44)
            .background(
                palette.brand.opacity(configuration.isPressed ? 0.82 : 1),
                in: RoundedRectangle(cornerRadius: palette.isWarm ? 11 : 14, style: .continuous)
            )
    }
}
