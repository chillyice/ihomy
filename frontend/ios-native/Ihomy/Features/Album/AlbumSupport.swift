import SwiftUI
import UIKit
import Observation

// MARK: - 轻提示(桌面壳没有全局 toast 宿主,相册页自己挂一层)

@MainActor
@Observable
final class AlbumToastState {
    var text: String?
    var style: MobileToastStyle = .normal
    @ObservationIgnored private var task: Task<Void, Never>?

    func show(_ text: String, style: MobileToastStyle = .normal) {
        task?.cancel()
        self.style = style
        withAnimation(.easeOut(duration: 0.18)) { self.text = text }
        task = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 2_400_000_000)
            guard !Task.isCancelled else { return }
            guard let self, self.text == text else { return }
            withAnimation(.easeIn(duration: 0.2)) { self.text = nil }
        }
    }
}

struct AlbumToastView: View {
    let state: AlbumToastState
    let palette: ThemePalette

    private var tint: Color {
        switch state.style {
        case .normal: return palette.text
        case .success: return palette.leafInk
        case .warning: return palette.warning
        case .error: return palette.danger
        }
    }

    private var symbol: String {
        switch state.style {
        case .normal: return "info.circle.fill"
        case .success: return "checkmark.circle.fill"
        case .warning: return "exclamationmark.triangle.fill"
        case .error: return "xmark.circle.fill"
        }
    }

    var body: some View {
        Group {
            if let text = state.text, !text.isEmpty {
                HStack(spacing: 8) {
                    Image(systemName: symbol)
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(tint)
                    Text(text)
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(palette.text)
                        .multilineTextAlignment(.leading)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .padding(.vertical, 9)
                .padding(.horizontal, 14)
                .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
                .warmShadow(palette, hover: true)
                .padding(.horizontal, 24)
                .padding(.top, 10)
                .transition(.opacity.combined(with: .move(edge: .top)))
                .allowsHitTesting(false)
            }
        }
    }
}

// MARK: - 图片地址、缓存与加载

enum AlbumImageResolver {
    static func originalURL(_ raw: String?) -> URL? {
        guard let raw else { return nil }
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return nil }
        if text.hasPrefix("http://") || text.hasPrefix("https://") {
            return URL(string: text)
        }
        if text.hasPrefix("/") {
            return AppConfig.fileURL(text) ?? URL(string: text, relativeTo: AppConfig.serverOrigin)?.absoluteURL
        }
        return URL(string: text)
    }

    /// 对应 Web `albumThumbnail`:仅站内 `/files/pictures/` 与签名设备接口带缩略参数,外部 URL 原样保留。
    static func thumbnailURL(_ raw: String?) -> URL? {
        guard let url = originalURL(raw) else { return nil }
        if !AppConfig.isSameOrigin(url) {
            return url
        }
        let path = url.path
        let isSigned = path == "/api/storage/file-signed"
        let isPicture = path.hasPrefix("/files/pictures/")
        guard isPicture || isSigned else { return url }
        guard var components = URLComponents(url: url, resolvingAgainstBaseURL: false) else { return url }
        var items = components.queryItems ?? []
        if !items.contains(where: { $0.name == "thumb" }) {
            items.append(URLQueryItem(name: "thumb", value: "1"))
        }
        if isSigned, !items.contains(where: { $0.name == "tv" }) {
            items.append(URLQueryItem(name: "tv", value: "2"))
        }
        components.queryItems = items
        return components.url ?? url
    }

    static func cacheKey(_ url: URL, publicAccess: Bool) -> String {
        "\(url.absoluteString)|\(publicAccess ? "public" : "auth")"
    }
}

@MainActor
enum AlbumImageLoader {
    private static let cache: NSCache<NSString, UIImage> = {
        let cache = NSCache<NSString, UIImage>()
        cache.countLimit = 320
        return cache
    }()

    private static func key(_ url: URL, publicAccess: Bool, env: AppEnvironment) -> NSString {
        let scope = "\(env.session.familyScopeKey)|\(env.session.sessionGeneration)"
        return "\(scope)|\(AlbumImageResolver.cacheKey(url, publicAccess: publicAccess))" as NSString
    }

    static func cached(_ url: URL, publicAccess: Bool, env: AppEnvironment) -> UIImage? {
        DemoArtwork.image(url) ?? cache.object(forKey: key(url, publicAccess: publicAccess, env: env))
    }

    static func load(url: URL, publicAccess: Bool, env: AppEnvironment) async throws -> UIImage {
        if let example = DemoArtwork.image(url) { return example }
        let cacheKey = key(url, publicAccess: publicAccess, env: env)
        if let hit = cache.object(forKey: cacheKey) { return hit }
        let data: Data
        let external = !AppConfig.isSameOrigin(url)
        if external || publicAccess || !env.session.isLoggedIn {
            data = try await env.http.rawData(url)
        } else {
            data = try await env.api.rawFileData(url: url)
        }
        guard let image = UIImage(data: data) else {
            throw APIError.decoding("图片格式无法识别")
        }
        guard !Task.isCancelled, cacheKey == key(url, publicAccess: publicAccess, env: env) else {
            throw CancellationError()
        }
        cache.setObject(image, forKey: cacheKey)
        return image
    }
}

/// 默认封面:暖棕文件夹插画(对应 `AlbumDefaultCover.vue`)。
struct AlbumDefaultCover: View {
    @Environment(AppEnvironment.self) private var env
    var size: CGFloat = 64

    var body: some View {
        let palette = env.theme.palette
        let background: LinearGradient = {
            if env.theme.mode == .dusk {
                return LinearGradient(colors: [palette.cardSecondary, palette.card], startPoint: .topLeading, endPoint: .bottomTrailing)
            }
            return LinearGradient(colors: [Color(hex: 0xF6F1E7), Color(hex: 0xECE2D0)], startPoint: .topLeading, endPoint: .bottomTrailing)
        }()
        Canvas { context, canvasSize in
            let scale = min(canvasSize.width / 64, canvasSize.height / 48)
            let drawW = 64 * scale
            let drawH = 48 * scale
            let originX = (canvasSize.width - drawW) / 2
            let originY = (canvasSize.height - drawH) / 2
            context.translateBy(x: originX, y: originY)
            context.scaleBy(x: scale, y: scale)

            var back = Path()
            back.move(to: CGPoint(x: 4, y: 10))
            back.addQuadCurve(to: CGPoint(x: 8, y: 6), control: CGPoint(x: 4, y: 6))
            back.addLine(to: CGPoint(x: 24, y: 6))
            back.addLine(to: CGPoint(x: 30, y: 12))
            back.addLine(to: CGPoint(x: 56, y: 12))
            back.addQuadCurve(to: CGPoint(x: 60, y: 16), control: CGPoint(x: 60, y: 12))
            back.addLine(to: CGPoint(x: 60, y: 40))
            back.addQuadCurve(to: CGPoint(x: 56, y: 44), control: CGPoint(x: 60, y: 44))
            back.addLine(to: CGPoint(x: 8, y: 44))
            back.addQuadCurve(to: CGPoint(x: 4, y: 40), control: CGPoint(x: 4, y: 44))
            back.closeSubpath()
            context.fill(back, with: .color(Color(hex: 0xE8DCC8)))
            context.stroke(back, with: .color(Color(hex: 0xC4A884)), lineWidth: 2)

            var front = Path()
            front.move(to: CGPoint(x: 4, y: 18))
            front.addLine(to: CGPoint(x: 60, y: 18))
            front.addLine(to: CGPoint(x: 60, y: 40))
            front.addQuadCurve(to: CGPoint(x: 56, y: 44), control: CGPoint(x: 60, y: 44))
            front.addLine(to: CGPoint(x: 8, y: 44))
            front.addQuadCurve(to: CGPoint(x: 4, y: 40), control: CGPoint(x: 4, y: 44))
            front.closeSubpath()
            context.fill(front, with: .color(Color(hex: 0xF3EEE6)))

            let center = CGPoint(x: 32, y: 30)
            let ring = Path(ellipseIn: CGRect(x: center.x - 7, y: center.y - 7, width: 14, height: 14))
            context.stroke(ring, with: .color(Color(hex: 0xB88C6E)), lineWidth: 2.5)
            let dot = Path(ellipseIn: CGRect(x: center.x - 2.4, y: center.y - 2.4, width: 4.8, height: 4.8))
            context.fill(dot, with: .color(Color(hex: 0xB88C6E)))

            var rays = Path()
            rays.move(to: CGPoint(x: 32, y: 23)); rays.addLine(to: CGPoint(x: 32, y: 18))
            rays.move(to: CGPoint(x: 35.5, y: 24.5)); rays.addLine(to: CGPoint(x: 39, y: 21))
            rays.move(to: CGPoint(x: 37, y: 30)); rays.addLine(to: CGPoint(x: 42, y: 30))
            rays.move(to: CGPoint(x: 35.5, y: 35.5)); rays.addLine(to: CGPoint(x: 39, y: 39))
            rays.move(to: CGPoint(x: 32, y: 37)); rays.addLine(to: CGPoint(x: 32, y: 42))
            rays.move(to: CGPoint(x: 28.5, y: 35.5)); rays.addLine(to: CGPoint(x: 25, y: 39))
            rays.move(to: CGPoint(x: 27, y: 30)); rays.addLine(to: CGPoint(x: 22, y: 30))
            rays.move(to: CGPoint(x: 28.5, y: 24.5)); rays.addLine(to: CGPoint(x: 25, y: 21))
            context.stroke(rays, with: .color(Color(hex: 0xC4A884)), style: StrokeStyle(lineWidth: 1.6, lineCap: .round))
        }
        .background(background)
    }
}

/// 相册缩略图:先请求缩略图,失败退回原图,原图也失败则显示默认封面(对应 `AlbumThumbnail.vue`)。
struct AlbumThumbnailView: View {
    @Environment(AppEnvironment.self) private var env
    let url: String?
    var alt: String = ""
    var size: CGFloat = 64
    var publicAccess: Bool = false

    @State private var image: UIImage?
    @State private var thumbFailed = false
    @State private var originalFailed = false

    private var originalURL: URL? { AlbumImageResolver.originalURL(url) }
    private var thumbnailURL: URL? { AlbumImageResolver.thumbnailURL(url) }

    private var targetURL: URL? {
        if let originalURL {
            if thumbnailURL != originalURL, !thumbFailed, let thumbnailURL { return thumbnailURL }
            if !originalFailed { return originalURL }
            return nil
        }
        return nil
    }

    private var loadKey: String {
        "\(env.session.sessionGeneration)|\(targetURL?.absoluteString ?? "none")|\(publicAccess ? "p" : "a")"
    }

    var body: some View {
        Group {
            if let image {
                Image(uiImage: image)
                    .resizable()
                    .aspectRatio(contentMode: .fill)
            } else if targetURL == nil {
                AlbumDefaultCover(size: size)
            } else {
                ZStack {
                    env.theme.palette.backgroundSecondary.opacity(0.6)
                    ProgressView()
                        .controlSize(.small)
                        .tint(env.theme.palette.brand)
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .clipped()
        .task(id: loadKey) { await load() }
        .onChange(of: url) { _, _ in
            image = nil
            thumbFailed = false
            originalFailed = false
        }
    }

    @MainActor
    private func load() async {
        guard let target = targetURL else {
            image = nil
            return
        }
        if let cached = AlbumImageLoader.cached(target, publicAccess: publicAccess, env: env) {
            image = cached
            return
        }
        do {
            let loaded = try await AlbumImageLoader.load(url: target, publicAccess: publicAccess, env: env)
            image = loaded
        } catch is CancellationError {
            // 离开视图
        } catch {
            if let thumb = thumbnailURL, let orig = originalURL, target == thumb, thumb != orig {
                thumbFailed = true
            } else if let orig = originalURL, target == orig {
                originalFailed = true
            } else {
                originalFailed = true
            }
        }
    }
}

// MARK: - 按钮与通用小组件

enum AlbumButtonKind {
    case primary
    case ghost
    case danger
    case dangerPlain
    case text
}

struct AlbumButtonStyle: ButtonStyle {
    let palette: ThemePalette
    var kind: AlbumButtonKind = .ghost
    var compact: Bool = false

    func makeBody(configuration: Configuration) -> some View {
        let radius: CGFloat = compact ? 9 : 11
        let fg: Color
        let bg: Color
        let border: Color
        switch kind {
        case .primary:
            fg = palette.brandText
            bg = palette.brand.opacity(configuration.isPressed ? 0.84 : 1)
            border = palette.brand
        case .ghost:
            fg = palette.text
            bg = configuration.isPressed ? palette.backgroundSecondary : palette.card
            border = palette.border
        case .danger:
            fg = palette.brandText
            bg = palette.danger.opacity(configuration.isPressed ? 0.84 : 1)
            border = palette.danger
        case .dangerPlain:
            fg = palette.danger
            bg = configuration.isPressed ? palette.danger.opacity(0.14) : palette.card
            border = palette.danger.opacity(0.35)
        case .text:
            fg = configuration.isPressed ? palette.text : palette.textSecondary
            bg = Color.clear
            border = Color.clear
        }
        return configuration.label
            .font(.system(size: compact ? 12 : 13, weight: kind == .primary || kind == .danger ? .semibold : .medium))
            .foregroundStyle(fg)
            .lineLimit(1)
            .padding(.vertical, compact ? 6 : 9)
            .padding(.horizontal, compact ? 10 : 14)
            .frame(minWidth: 44, minHeight: 44)
            .contentShape(Rectangle())
            .background(bg, in: RoundedRectangle(cornerRadius: radius, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: radius, style: .continuous)
                    .strokeBorder(border, lineWidth: kind == .text ? 0 : 1)
            )
            .opacity(configuration.isPressed ? 0.86 : 1)
    }
}

struct AlbumViewToggle: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var mode: AlbumViewMode
    /// 网格/列表标题:相册页用默认视图切换,子相册用方块/列表。
    var gridTitle: String = "网格视图"
    var listTitle: String = "列表视图"

    var body: some View {
        let palette = env.theme.palette
        HStack(spacing: 2) {
            toggleButton(mode: .grid, symbol: "square.grid.2x2.fill", title: gridTitle, palette: palette)
            toggleButton(mode: .list, symbol: "list.bullet", title: listTitle, palette: palette)
        }
        .padding(2)
        .background(palette.text.opacity(0.06), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
    }

    private func toggleButton(mode target: AlbumViewMode, symbol: String, title: String, palette: ThemePalette) -> some View {
        Button {
            mode = target
        } label: {
            Image(systemName: symbol)
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(mode == target ? palette.leafInk : palette.textSecondary)
                .frame(width: 44, height: 44)
                .background(mode == target ? palette.leafWash : Color.clear, in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(title)
        .accessibilityAddTraits(mode == target ? .isSelected : [])
    }
}

struct AlbumPickBadge: View {
    @Environment(AppEnvironment.self) private var env
    var on: Bool
    var size: CGFloat = 24

    var body: some View {
        let palette = env.theme.palette
        ZStack {
            Circle()
                .fill(on ? palette.leaf : palette.card.opacity(0.85))
            Circle()
                .strokeBorder(on ? palette.leaf : palette.textSecondary.opacity(0.66), lineWidth: 2)
            if on {
                Image(systemName: "checkmark")
                    .font(.system(size: size * 0.46, weight: .bold))
                    .foregroundStyle(palette.brandText)
            }
        }
        .frame(width: size, height: size)
        .shadow(color: Color.black.opacity(0.12), radius: 3, x: 0, y: 1)
    }
}

struct AlbumStatusDot: View {
    var status: String?
    var size: CGFloat = 7
    var bordered: Bool = false

    private var dotColor: Color {
        switch (status ?? "OFFLINE").uppercased() {
        case "VALID": return Color(hex: 0x67B26B)
        case "MISSING": return Color(hex: 0xB96058)
        default: return Color(hex: 0x9A9A9A)
        }
    }

    private var glow: Color {
        switch (status ?? "OFFLINE").uppercased() {
        case "VALID": return Color(hex: 0x67B26B).opacity(0.9)
        case "MISSING": return Color(hex: 0xB96058).opacity(0.9)
        default: return .clear
        }
    }

    var body: some View {
        Circle()
            .fill(dotColor)
            .frame(width: size, height: size)
            .shadow(color: glow, radius: glow == .clear ? 0 : 2)
            .overlay {
                if bordered {
                    Circle().strokeBorder(Color(hex: 0xFCF8F0), lineWidth: 2)
                }
            }
    }
}

struct AlbumVisibilityBadge: View {
    @Environment(AppEnvironment.self) private var env
    let code: String

    var body: some View {
        let upper = code.uppercased()
        let colors = Self.colors(for: upper, palette: env.theme.palette)
        Text(AlbumVisibility.label(upper))
            .font(.system(size: 11, weight: .medium))
            .foregroundStyle(colors.foreground)
            .padding(.horizontal, 10)
            .padding(.vertical, 2)
            .background(colors.background, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }

    static func colors(for upper: String, palette: ThemePalette) -> (background: Color, foreground: Color) {
        let background: Color
        let foreground: Color
        if palette.isWarm {
            background = upper == "PRIVATE" ? palette.accent : palette.brand
            foreground = palette.brandText
        } else {
            switch upper {
            case "CIRCLE": background = Color(red: 126 / 255, green: 87 / 255, blue: 194 / 255).opacity(0.88)
            case "FAMILY": background = Color(red: 76 / 255, green: 145 / 255, blue: 116 / 255).opacity(0.88)
            case "PRIVATE": background = Color(red: 230 / 255, green: 162 / 255, blue: 60 / 255).opacity(0.9)
            default: background = Color(red: 46 / 255, green: 116 / 255, blue: 181 / 255).opacity(0.85)
            }
            foreground = .white
        }
        return (background, foreground)
    }
}

struct AlbumSharedFromBadge: View {
    @Environment(AppEnvironment.self) private var env
    let shared: SharedFromInfo

    var body: some View {
        let palette = env.theme.palette
        let name = shared.displayName
        if !name.isEmpty {
            Text("来自 \(name)")
                .font(.system(size: 11, weight: .medium))
                .foregroundStyle(palette.brandText)
                .padding(.horizontal, 10)
                .padding(.vertical, 2)
                .background(palette.brand, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .lineLimit(1)
        }
    }
}

/// 自适应换行布局(分类标签、筛选按钮、家庭勾选项在窄屏折行)。
struct AlbumFlowLayout: Layout {
    var spacing: CGFloat = 8

    // 长相册名和设备名可能单独就超过右栏宽度。测量与摆放都用折行后的尺寸。
    private func itemSize(_ subview: LayoutSubview, width: CGFloat) -> CGSize {
        let ideal = subview.sizeThatFits(.unspecified)
        guard ideal.width > width else { return ideal }
        return subview.sizeThatFits(ProposedViewSize(width: width, height: nil))
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = max(proposal.width ?? 320, 1)
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        var maxX: CGFloat = 0
        for subview in subviews {
            let size = itemSize(subview, width: width)
            if x > 0 && x + size.width > width {
                x = 0
                y += rowHeight + spacing
                rowHeight = 0
            }
            maxX = max(maxX, x + size.width)
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
        return CGSize(width: maxX, height: y + rowHeight)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let width = max(bounds.width, 1)
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        for subview in subviews {
            let size = itemSize(subview, width: width)
            if x > 0 && x + size.width > width {
                x = 0
                y += rowHeight + spacing
                rowHeight = 0
            }
            subview.place(
                at: CGPoint(x: bounds.minX + x, y: bounds.minY + y),
                anchor: .topLeading,
                proposal: ProposedViewSize(width: size.width, height: size.height)
            )
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
    }
}

// MARK: - 可见范围选择器(四档单选)

struct AlbumVisibilityOptionsView: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var selection: String

    var body: some View {
        let palette = env.theme.palette
        AlbumFlowLayout(spacing: 8) {
            ForEach(AlbumVisibility.options, id: \.self) { code in
                Button {
                    selection = code
                } label: {
                    HStack(spacing: 6) {
                        ZStack {
                            Circle()
                                .strokeBorder(selection == code ? palette.brand : palette.textSecondary.opacity(0.5), lineWidth: 1.5)
                                .frame(width: 15, height: 15)
                            if selection == code {
                                Circle()
                                    .fill(palette.brand)
                                    .frame(width: 7, height: 7)
                            }
                        }
                        Text(AlbumVisibility.label(code))
                            .font(.system(size: 13))
                            .foregroundStyle(selection == code ? palette.text : palette.textSecondary)
                    }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(
                        selection == code ? palette.brand.opacity(0.10) : Color.clear,
                        in: RoundedRectangle(cornerRadius: 9, style: .continuous)
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 9, style: .continuous)
                            .strokeBorder(selection == code ? palette.brand.opacity(0.45) : palette.border, lineWidth: 1)
                    )
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(selection == code ? [.isSelected] : [])
            }
        }
    }
}

// MARK: - 分享范围(亲友圈)数据与选择器

@MainActor
@Observable
final class AlbumAudienceStore {
    var families: [AlbumShareFamily] = []
    var selected: Set<Int64> = []
    var defaults: Set<Int64> = []
    var canShare = true
    var loaded = false
    var loading = false
    var errorText: String?

    func load(env: AppEnvironment, contentId: Int64?, type: String, applyDefaults: Bool) async {
        loading = true
        errorText = nil
        selected = []
        canShare = true
        loaded = false
        defer {
            loading = false
            loaded = true
        }
        guard env.session.isLoggedIn else { return }
        do {
            let data: AlbumShareDefaultsResponse = try await env.api.get("/family/share-default")
            families = data.families ?? []
            let targetIds = data.targetFamilyIds ?? []
            defaults = Set(targetIds)
        } catch {
            families = []
            defaults = []
            canShare = false
            errorText = apiMessage(error)
            return
        }
        if let contentId {
            do {
                let data: AlbumAudienceViewResponse = try await env.api.get("/\(type)/\(contentId)/audience")
                selected = Set(data.selectedFamilyIds ?? [])
                canShare = data.canShare ?? true
            } catch {
                canShare = false
                errorText = apiMessage(error)
            }
        } else if applyDefaults {
            selected = defaults
        }
    }

    func toggle(_ id: Int64) {
        if selected.contains(id) {
            selected.remove(id)
        } else {
            selected.insert(id)
        }
    }

    func save(env: AppEnvironment, type: String, id: Int64, targetIds: [Int64]? = nil) async throws -> Int {
        let picked = (targetIds ?? Array(selected)).sorted()
        let result: AlbumAudienceSaveResult = try await env.api.put(
            "/\(type)/\(id)/audience",
            body: AlbumAudienceRequest(targetFamilyIds: picked)
        )
        return result.targetCount ?? 0
    }
}

/// 对应 `AudiencePicker.vue`:不勾任何家庭 = 只给自家人。
struct AlbumAudiencePickerView: View {
    @Environment(AppEnvironment.self) private var env
    let store: AlbumAudienceStore
    var disabled: Bool = false

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 8) {
            Text("分享给哪些家庭")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            HStack(spacing: 6) {
                Image(systemName: "lock")
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textSecondary)
                Text("只给自家人")
                    .font(.system(size: 13))
                    .foregroundStyle(store.selected.isEmpty ? palette.text : palette.textSecondary)
                Text("默认仅本家庭可见")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 6)
            .background(palette.cardSecondary, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(store.selected.isEmpty ? palette.brand.opacity(0.35) : palette.border, lineWidth: 1)
            )

            if !store.families.isEmpty {
                AlbumFlowLayout(spacing: 8) {
                    ForEach(store.families) { family in
                        familyChip(family, palette: palette)
                    }
                }
                .padding(.top, 2)
            }
            Text(store.families.isEmpty
                 ? "请先加入亲友圈"
                 : "选中的家庭也可见")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .opacity(disabled ? 0.55 : 1)
    }

    private func familyChip(_ family: AlbumShareFamily, palette: ThemePalette) -> some View {
        let selected = store.selected.contains(family.familyId)
        return Button {
            guard !disabled else { return }
            store.toggle(family.familyId)
        } label: {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                ZStack {
                    RoundedRectangle(cornerRadius: 3, style: .continuous)
                        .strokeBorder(selected ? palette.brand : palette.textSecondary.opacity(0.45), lineWidth: 1.5)
                        .frame(width: 14, height: 14)
                    if selected {
                        RoundedRectangle(cornerRadius: 3, style: .continuous)
                            .fill(palette.brand)
                            .frame(width: 14, height: 14)
                        Image(systemName: "checkmark")
                            .font(.system(size: 9, weight: .bold))
                            .foregroundStyle(palette.brandText)
                    }
                }
                Text(family.displayName)
                    .font(.system(size: 13.5))
                    .foregroundStyle(palette.text)
                if !family.circleLabel.isEmpty {
                    Text(family.circleLabel)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 7)
            .background(selected ? palette.brand.opacity(0.08) : palette.card, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(selected ? palette.brand.opacity(0.5) : palette.border, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .disabled(disabled)
        .accessibilityAddTraits(selected ? [.isSelected] : [])
    }
}

// MARK: - 系统分享面板(下载 / 分享原图)

struct AlbumSharePayload: Identifiable {
    let id = UUID()
    let items: [Any]
}

struct AlbumShareSheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}

// MARK: - 站内导航(适配手机统一栈 / 暖居桌面栈 / 旧五 Tab 三套外壳)

@MainActor
enum AlbumNavigator {
    /// 对应 Web `router.push(path)`:在当前所在外壳的栈里压入一页。
    static func push(_ route: NativeRoute, env: AppEnvironment) {
        if env.layout.isMobileLayout {
            env.router.pushMobile(route)
            return
        }
        if env.theme.theme == .warm {
            env.router.desktopPath.append(route)
            return
        }
        switch route {
        case .album, .albumDetail, .albumShared:
            env.router.albumPath.append(route)
        default:
            env.router.open(route)
        }
    }
}

// MARK: - 空状态 / 加载 / 错误(与 Web 文案一致)

struct AlbumLoadErrorView: View {
    @Environment(AppEnvironment.self) private var env
    let retry: () -> Void

    var body: some View {
        let palette = env.theme.palette
        HStack(spacing: 4) {
            Text("加载失败")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            Button("重试", action: retry)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(palette.brand)
                .buttonStyle(.plain)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 20)
    }
}
