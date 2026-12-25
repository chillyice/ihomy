import SwiftUI

// MARK: - 暖居基础材质
// 对应 Web `main.css` 的 `html.theme-warm`、`html.warm-paper-page`、布纹导航与手绘纸质卡片。

/// 暖居纸面底:底色 + 128px 纸纹贴图 + 极淡的暖色晕染。
struct WarmPaperBackground: View {
    let palette: ThemePalette
    /// `album-page-wash`:晨 0.78 / 暮 0.91,压在纸纹之上。
    var washOpacity: Double = 0.84

    var body: some View {
        ZStack {
            palette.background
            Image("PaperGrain")
                .resizable(resizingMode: .tile)
                .opacity(palette.isWarmDusk ? 0.18 : 0.26)
            if palette.isWarm {
                LinearGradient(
                    colors: [
                        palette.card.opacity(washOpacity * 0.62),
                        palette.card.opacity(washOpacity * 0.28)
                    ],
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                )
                .blendMode(.softLight)
            }
        }
        .ignoresSafeArea()
    }
}

/// 暖居桌面 studio 衬纸:`bg` + 纸纹 + `album-page-wash`(晨 0.78 / 暮 0.91)+ 右上柔晕。
struct WarmStudioPaperBackground: View {
    let palette: ThemePalette

    var body: some View {
        let wash = palette.isWarmDusk ? 0.91 : 0.78
        ZStack {
            palette.background
            Image("PaperGrain")
                .resizable(resizingMode: .tile)
                .opacity(palette.isWarmDusk ? 0.18 : 0.26)
            palette.card.opacity(wash)
            RadialGradient(
                colors: [palette.card.opacity(0.36), .clear],
                center: UnitPoint(x: 0.68, y: 0.12),
                startRadius: 0,
                endRadius: 560
            )
        }
    }
}

/// 布纹导航底:暖居下 `card-2` + 128px 书布贴图柔光混合。
struct WarmClothBackground: View {
    let palette: ThemePalette

    var body: some View {
        ZStack {
            palette.cardSecondary
            if palette.isWarm {
                Image("AlbumBookcloth")
                    .resizable(resizingMode: .tile)
                    .blendMode(.softLight)
                    .opacity(0.92)
            }
        }
    }
}

/// 手绘纸质卡片表面(暖居动态卡 / 首页组件卡)。
enum WarmPaintedSurface {
    case normal
    case pressed
    case laid

    var imageName: String {
        switch self {
        case .normal: return "PaintedCard"
        case .pressed: return "PaintedCardPressed"
        case .laid: return "PaintedCardLaid"
        }
    }
}

struct WarmPaintedCardBackground: View {
    let palette: ThemePalette
    var surface: WarmPaintedSurface = .normal

    var body: some View {
        if palette.isWarm {
            Image(surface.imageName)
                .resizable(
                    capInsets: EdgeInsets(top: 56, leading: 56, bottom: 56, trailing: 56),
                    resizingMode: .stretch
                )
                .clipShape(RoundedRectangle(cornerRadius: 5, style: .continuous))
        } else {
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .fill(palette.card)
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
        }
    }
}

extension View {
    /// 手绘纸卡背景:暖居用 `painted-card*.webp`,其他主题回落普通卡片。
    func warmPaintedCard(_ palette: ThemePalette, surface: WarmPaintedSurface = .normal) -> some View {
        self.background(WarmPaintedCardBackground(palette: palette, surface: surface))
    }

    /// 布纹底(裁剪到自身形状)。
    func warmCloth(_ palette: ThemePalette) -> some View {
        self.background(WarmClothBackground(palette: palette))
    }

    /// 暖居纸质元素阴影(`--shadow` / `--shadow-hover`)。
    func warmShadow(_ palette: ThemePalette, hover: Bool = false) -> some View {
        let base: Color = palette.isWarmDusk
            ? Color.black.opacity(hover ? 0.55 : 0.45)
            : Color(hex: 0x7A5A3C).opacity(hover ? 0.22 : 0.14)
        let soft: Color = palette.isWarmDusk
            ? Color.black.opacity(hover ? 0.40 : 0.35)
            : Color(hex: 0x7A5A3C).opacity(hover ? 0.10 : 0.08)
        return self
            .shadow(color: base, radius: hover ? 22 : 14, x: 0, y: hover ? 16 : 10)
            .shadow(color: soft, radius: 3, x: 0, y: hover ? 3 : 2)
    }

    /// 暖居下给 `NavigationStack` 子页统一布纹导航底与品牌色返回键。
    func ihomyWarmNavigationChrome() -> some View {
        modifier(WarmNavigationChromeModifier())
    }
}

private struct WarmNavigationChromeModifier: ViewModifier {
    @Environment(AppEnvironment.self) private var env

    func body(content: Content) -> some View {
        let palette = env.theme.palette
        if palette.isWarm {
            content
                .toolbar(.visible, for: .navigationBar)
                .toolbarBackground(palette.cardSecondary, for: .navigationBar)
                .toolbarBackground(.visible, for: .navigationBar)
                .toolbarColorScheme(palette.isWarmDusk ? .dark : .light, for: .navigationBar)
                .tint(palette.brand)
        } else {
            content
        }
    }
}

// MARK: - 暖居按钮

struct WarmGhostButtonStyle: ButtonStyle {
    let palette: ThemePalette
    var compact: Bool = false

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.system(size: compact ? 12 : 13, weight: .medium))
            .foregroundStyle(palette.textSecondary)
            .padding(.vertical, compact ? 6 : 9)
            .padding(.horizontal, compact ? 12 : 16)
            .background(
                palette.line,
                in: RoundedRectangle(cornerRadius: compact ? 9 : 11, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: compact ? 9 : 11, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
            .opacity(configuration.isPressed ? 0.72 : 1)
    }
}

struct WarmPrimaryButtonStyle: ButtonStyle {
    let palette: ThemePalette
    var compact: Bool = false

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.system(size: compact ? 12 : 13, weight: .semibold))
            .foregroundStyle(palette.brandText)
            .padding(.vertical, compact ? 6 : 9)
            .padding(.horizontal, compact ? 12 : 16)
            .background(
                palette.brand.opacity(configuration.isPressed ? 0.84 : 1),
                in: RoundedRectangle(cornerRadius: compact ? 9 : 11, style: .continuous)
            )
            .shadow(color: palette.brand.opacity(0.22), radius: 8, x: 0, y: 4)
    }
}

// MARK: - 暖居排版

/// 暖居卡片标题左侧的 3×12 竖条 + 13pt 标题(对应 `.gc-card h3`)。
struct WarmCardTitle: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    var trailing: String?

    var body: some View {
        let palette = env.theme.palette
        HStack(spacing: 8) {
            RoundedRectangle(cornerRadius: 2, style: .continuous)
                .fill(palette.brand)
                .frame(width: 3, height: 12)
            Text(title)
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(palette.text)
            Spacer(minLength: 8)
            if let trailing, !trailing.isEmpty {
                Text(trailing)
                    .font(.system(size: 11.5))
                    .foregroundStyle(palette.textTertiary)
            }
        }
    }
}

/// 暖居列表行(对应 `.gc-row`)。
struct WarmListRow: View {
    @Environment(AppEnvironment.self) private var env
    let icon: String
    let title: String
    var meta: String?
    var tint: Color?
    var showsDivider: Bool = true

    var body: some View {
        let palette = env.theme.palette
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                ZStack {
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .fill((tint ?? palette.brand).opacity(0.12))
                    Image(systemName: icon)
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(tint ?? palette.brand)
                }
                .frame(width: 26, height: 26)
                Text(title)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                Spacer(minLength: 6)
                if let meta, !meta.isEmpty {
                    Text(meta)
                        .font(.system(size: 11.5))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                }
            }
            .padding(.vertical, 9)
            if showsDivider {
                Rectangle()
                    .fill(palette.line)
                    .frame(height: 1)
            }
        }
    }
}
