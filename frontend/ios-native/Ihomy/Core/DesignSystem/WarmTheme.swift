import SwiftUI

// MARK: - 暖居基础材质
// 逐条对应 Web `main.css` 的暖居 token 与 `html.warm-paper-page` 装帧规则:
// - 首页根底 `--home-paper-ground`: bg 色 + 76% wash + 128px 纸纹;
// - studio / 手机内容承托面: 页面 wash(晨 .78 / 暮 .91)的椭圆晕染 + 全幅 wash + 纸纹;
// - 导航(桌面侧栏 / 手机页头底栏 / 手机筛选条): `card-2` + 128px 书布 soft-light;
// - 首页组件卡 / 手机动态卡: 透明底 + 手绘纸边框图(`painted-card*.webp` 九宫格拉伸)。

/// 暖居纸面参数(与 `main.css` 的 `--album-page-wash` / `--album-fold` 对齐)。
enum WarmPaper {
    static func pageWash(_ palette: ThemePalette) -> Color {
        palette.card.opacity(palette.isWarmDusk ? 0.91 : 0.78)
    }

    static func fold(_ palette: ThemePalette) -> Color {
        palette.isWarmDusk ? palette.background.opacity(0.82) : palette.text.opacity(0.16)
    }

    static func shadow(_ palette: ThemePalette, hover: Bool = false) -> Color {
        palette.isWarmDusk
            ? Color.black.opacity(hover ? 0.55 : 0.45)
            : Color(hex: 0x7A5A3C).opacity(hover ? 0.22 : 0.14)
    }

    static func softShadow(_ palette: ThemePalette, hover: Bool = false) -> Color {
        palette.isWarmDusk
            ? Color.black.opacity(hover ? 0.40 : 0.35)
            : Color(hex: 0x7A5A3C).opacity(hover ? 0.10 : 0.08)
    }
}

/// 首页纸底(`--home-paper-ground`):底色 + 纸纹在下、bg 76% 薄雾在上(CSS 多背景首层在上)。
struct WarmPaperBackground: View {
    let palette: ThemePalette
    var washOpacity: Double = 0.76

    var body: some View {
        ZStack {
            palette.background
            Image("PaperGrain")
                .resizable(resizingMode: .tile)
                .opacity(palette.isWarm ? 1 : 0.24)
            if palette.isWarm {
                palette.background.opacity(washOpacity)
            }
        }
        .ignoresSafeArea()
    }
}

/// 暖居 studio / 手机内容承托面:
/// `radial-gradient(ellipse at 68% 12%, wash, transparent 80%), linear-gradient(wash, wash), grain`。
struct WarmStudioPaperBackground: View {
    let palette: ThemePalette
    var grainOpacity: Double = 1

    var body: some View {
        GeometryReader { geo in
            let wash = WarmPaper.pageWash(palette)
            ZStack {
                palette.background
                Image("PaperGrain")
                    .resizable(resizingMode: .tile)
                    .opacity(palette.isWarm ? grainOpacity : 0.2)
                wash
                RadialGradient(
                    colors: [wash, .clear],
                    center: UnitPoint(x: 0.68, y: 0.12),
                    startRadius: 0,
                    endRadius: max(geo.size.width, geo.size.height) * 1.05
                )
            }
        }
    }
}

/// 布纹导航底:暖居 `card-2` + 128px 书布贴图 soft-light。
struct WarmClothBackground: View {
    let palette: ThemePalette

    var body: some View {
        ZStack {
            palette.cardSecondary
            if palette.isWarm {
                Image("AlbumBookcloth")
                    .resizable(resizingMode: .tile)
                    .blendMode(.softLight)
                    .opacity(1)
            }
        }
        .compositingGroup()
    }
}

/// `.paper-surface` 承托面:卡片底 + 纸纹在下 + 86% 卡片薄雾在上(`--caption-paper`)。
struct WarmPaperSurfaceBackground: View {
    let palette: ThemePalette

    var body: some View {
        ZStack {
            palette.card
            if palette.isWarm {
                Image("PaperGrain")
                    .resizable(resizingMode: .tile)
                palette.card.opacity(0.86)
            }
        }
    }
}

/// 手绘纸质卡片表面(对应 CSS `border-image` 九宫格切片)。
enum WarmPaintedSurface {
    case normal
    case pressed
    case laid
    /// 业务页纸签(`.page-toolbar.card::before`):同一张压纹纸,但显示边框更窄。
    case toolbar

    var imageName: String {
        switch self {
        case .normal: return "PaintedCard"
        case .pressed: return "PaintedCardPressed"
        case .laid: return "PaintedCardLaid"
        case .toolbar: return "PaintedCardToolbar"
        }
    }

    /// CSS `border-image` 源切片(`48 124 72 48` 等)已按 `/ 12px 30px 18px 12px`
    /// 的目标显示尺寸预缩放成九宫格素材,这里直接填目标的 top/leading/bottom/trailing。
    var capInsets: EdgeInsets {
        switch self {
        case .normal: return EdgeInsets(top: 12, leading: 12, bottom: 18, trailing: 30)
        case .pressed: return EdgeInsets(top: 24, leading: 31, bottom: 12, trailing: 12)
        case .laid: return EdgeInsets(top: 10, leading: 15, bottom: 15, trailing: 10)
        case .toolbar: return EdgeInsets(top: 12, leading: 20, bottom: 9, trailing: 9)
        }
    }
}

private extension View {
    @ViewBuilder
    func warmCardTone(dusk: Bool) -> some View {
        // CSS brightness 是乘法，SwiftUI brightness 是加法。
        if dusk {
            self.colorMultiply(Color(white: 0.6))
                .contrast(2.4)
                .colorMultiply(Color(white: 0.44))
                .saturation(0.72)
        } else {
            self.saturation(0.78)
        }
    }
}

struct WarmPaintedCardBackground: View {
    let palette: ThemePalette
    var surface: WarmPaintedSurface = .normal

    var body: some View {
        if palette.isWarm {
            Image(surface.imageName)
                .resizable(capInsets: surface.capInsets, resizingMode: .stretch)
                .warmCardTone(dusk: palette.isWarmDusk)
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

/// 业务页纸签承托面(`.page-toolbar.card:not(.fused)::before`):压纹纸 + 标题纸纹薄雾。
struct WarmPaperHeaderBackground: View {
    let palette: ThemePalette
    var surface: WarmPaintedSurface = .toolbar

    var body: some View {
        if palette.isWarm {
            Image(surface.imageName)
                .resizable(capInsets: surface.capInsets, resizingMode: .stretch)
                .warmCardTone(dusk: palette.isWarmDusk)
                .clipShape(RoundedRectangle(cornerRadius: 5, style: .continuous))
        } else {
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .fill(palette.card)
        }
    }
}

/// 页面标题带纸纹(对应 `linear-gradient(to bottom, caption-wash, card), grain 100% 48px`)。
struct WarmPaperCaptionBackground: View {
    let palette: ThemePalette

    var body: some View {
        ZStack {
            palette.card
            if palette.isWarm {
                Image("PaperGrain")
                    .resizable(resizingMode: .tile)
                    .opacity(0.86)
                    .frame(maxHeight: 48, alignment: .top)
                LinearGradient(
                    colors: [palette.card.opacity(0.86), palette.card],
                    startPoint: .top,
                    endPoint: .bottom
                )
                .frame(height: 48)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
            }
        }
    }
}

extension View {
    /// 手绘纸卡背景:暖居用 `painted-card*.webp` 九宫格,其他主题回落普通卡片。
    func warmPaintedCard(_ palette: ThemePalette, surface: WarmPaintedSurface = .normal) -> some View {
        self.background(WarmPaintedCardBackground(palette: palette, surface: surface))
    }

    /// 布纹底(裁剪到自身形状)。
    func warmCloth(_ palette: ThemePalette) -> some View {
        self.background(WarmClothBackground(palette: palette))
    }

    /// 暖居纸质元素阴影(`--shadow` / `--shadow-hover`)。
    func warmShadow(_ palette: ThemePalette, hover: Bool = false) -> some View {
        self
            .shadow(color: WarmPaper.shadow(palette, hover: hover), radius: hover ? 22 : 14, x: 0, y: hover ? 16 : 10)
            .shadow(color: WarmPaper.softShadow(palette, hover: hover), radius: hover ? 4 : 3, x: 0, y: hover ? 3 : 2)
    }

    /// 标准卡片阴影(`--shadow`: 暖晨 10/28 + 2/6;暮色 12/32 + 2/6)。
    func warmStandardShadow(_ palette: ThemePalette, hover: Bool = false) -> some View {
        let mainRadius: CGFloat = hover ? (palette.isWarmDusk ? 24 : 22) : (palette.isWarmDusk ? 16 : 14)
        let mainY: CGFloat = hover ? (palette.isWarmDusk ? 9 : 8) : (palette.isWarmDusk ? 6 : 5)
        return self
            .shadow(color: WarmPaper.shadow(palette, hover: hover), radius: mainRadius, x: 0, y: mainY)
            .shadow(color: WarmPaper.softShadow(palette, hover: hover), radius: 3, x: 0, y: 2)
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

// MARK: - 暖居按钮(对应 `.gc-btn` / `.gc-btn.primary` / `.gc-btn.ghost` / `.gc-btn.sm`)

// 页内小按钮保持紧凑。只给工具栏和普通主操作保留手机触控空间。
private struct PageToolbarKey: EnvironmentKey {
    static let defaultValue = false
}

private extension EnvironmentValues {
    var inPageToolbar: Bool {
        get { self[PageToolbarKey.self] }
        set { self[PageToolbarKey.self] = newValue }
    }
}

extension View {
    func warmPageToolbar(_ palette: ThemePalette) -> some View {
        modifier(PageToolbarSurface(palette: palette))
    }
}

private struct PageToolbarSurface: ViewModifier {
    @Environment(\.horizontalSizeClass) private var sizeClass
    let palette: ThemePalette

    func body(content: Content) -> some View {
        content.environment(\.inPageToolbar, true)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, sizeClass == .compact ? 8 : 12)
            .padding(.vertical, sizeClass == .compact ? 6 : 9)
            .background { WarmPaperHeaderBackground(palette: palette) }
    }
}

struct WarmGhostButtonStyle: ButtonStyle {
    let palette: ThemePalette
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Environment(\.inPageToolbar) private var inToolbar
    var compact: Bool = false
    var ghost: Bool = false

    func makeBody(configuration: Configuration) -> some View {
        let radius: CGFloat = compact ? 9 : 11
        return configuration.label
            .font(.system(size: compact ? 12 : 13, weight: .medium))
            .foregroundStyle(configuration.isPressed ? palette.text : palette.textSecondary)
            .padding(.vertical, compact || sizeClass == .compact ? 6 : 9)
            .padding(.horizontal, sizeClass == .compact ? (inToolbar || compact ? 9 : 12) : compact ? 12 : 16)
            .frame(minWidth: sizeClass == .compact && inToolbar ? 34 : 44,
                   minHeight: sizeClass == .compact && inToolbar ? 34 : compact ? 28 : 36)
            .contentShape(Rectangle())
            .background(
                (ghost ? Color.clear : (configuration.isPressed ? palette.cardSecondary : palette.line)),
                in: RoundedRectangle(cornerRadius: radius, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: radius, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
            .opacity(configuration.isPressed ? 0.82 : 1)
    }
}

struct WarmPrimaryButtonStyle: ButtonStyle {
    let palette: ThemePalette
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Environment(\.inPageToolbar) private var inToolbar
    var compact: Bool = false

    func makeBody(configuration: Configuration) -> some View {
        let radius: CGFloat = compact ? 9 : 11
        return configuration.label
            .font(.system(size: compact ? 12 : 13, weight: .semibold))
            .foregroundStyle(palette.brandText)
            .padding(.vertical, compact || sizeClass == .compact ? 6 : 9)
            .padding(.horizontal, sizeClass == .compact ? (inToolbar || compact ? 9 : 12) : compact ? 12 : 16)
            .frame(minWidth: sizeClass == .compact && inToolbar ? 34 : 44,
                   minHeight: sizeClass == .compact && inToolbar ? 34 : compact ? 28 : 36)
            .contentShape(Rectangle())
            .background(
                palette.brand.opacity(configuration.isPressed ? 0.84 : 1),
                in: RoundedRectangle(cornerRadius: radius, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: radius, style: .continuous)
                    .strokeBorder(palette.brand, lineWidth: 1)
            )
            .shadow(color: WarmPaper.shadow(palette), radius: 14, x: 0, y: 10)
    }
}

// MARK: - 暖居排版

/// 暖居卡片标题左侧的 3×12 竖条(取组件色相)+ 13pt 标题(对应 `.gc-card h3`)。
struct WarmCardTitle: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    var chip: Int = 0
    var trailing: String?

    var body: some View {
        let palette = env.theme.palette
        HStack(spacing: 8) {
            RoundedRectangle(cornerRadius: 2, style: .continuous)
                .fill(
                    (chip > 0 ? warmChipColor(chip, palette: palette) : palette.brand)
                        .opacity(chip > 0 ? warmBarAlpha(palette) : 1)
                )
                .frame(width: 3, height: 12)
            Text(title)
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(palette.text)
                .lineLimit(1)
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
