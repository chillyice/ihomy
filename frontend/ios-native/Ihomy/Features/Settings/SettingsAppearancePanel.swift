import SwiftUI
import PhotosUI
import UIKit

/// 设置 → 外观与显示:主题/应用图标、暖居背景与窗下桌面、光影、每日早安、屏保、显示模式、Wallpaper Engine。
struct SettingsAppearancePanel: View {
    @Environment(AppEnvironment.self) private var env

    private var warmBg: Binding<SettingsWarmBg> {
        Binding(get: { env.warmBackground.value(in: env) },
                set: { env.warmBackground.set($0, in: env) })
    }

    private var lightAvailable: Bool {
        MobileLightEffects.isAvailable
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            SettingsThemeCard().id("theme")
            SettingsWarmBackgroundCard(warmBg: warmBg)
            if lightAvailable {
                SettingsLightCard().id("light")
            }
            SettingsMorningCard()
            SettingsScreensaverCard().id("screensaver")
            SettingsDisplayModeCard().id("display")
            SettingsWallpaperCard()
        }
        .task(id: env.session.sessionGeneration) {
            if !env.layout.isMobileLayout { await env.warmBackground.load(in: env) }
        }
        .onDisappear { env.warmBackground.flush() }
    }
}

// MARK: - 主题与应用图标

private struct ThemeSample: View {
    let item: IhomyThemeID
    let selected: Bool
    let action: () -> Void
    @Environment(AppEnvironment.self) private var env
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var hovering = false
    @State private var previewDusk = false

    @ViewBuilder private var detail: some View {
        switch item {
        case .warm:
            if hovering {
                RadialGradient(colors: [Color(hex: 0xF5B971, opacity: 0.9), .clear],
                               center: UnitPoint(x: 0.5, y: 0.82), startRadius: 0, endRadius: 32)
                let wood = Color(hex: 0x785436)
                RoundedRectangle(cornerRadius: 5)
                    .fill(LinearGradient(colors: [Color(hex: 0xFFECC8, opacity: 0.35), Color(hex: 0xFFC88C, opacity: 0.1)],
                                         startPoint: .topLeading, endPoint: .bottomTrailing))
                    .overlay(RoundedRectangle(cornerRadius: 5).strokeBorder(wood.opacity(0.5), lineWidth: 1.5))
                    .overlay(Rectangle().fill(wood.opacity(0.4)).frame(width: 1.5))
                    .overlay(Rectangle().fill(wood.opacity(0.4)).frame(height: 1.5))
                    .frame(width: 26.68, height: 21.16)
                    .rotationEffect(.degrees(-5))
            }
        case .guangchen:
            if hovering {
                RadialGradient(colors: [Color(hex: 0xFFD696, opacity: 0.95), .clear],
                               center: UnitPoint(x: 0.72, y: 0.08), startRadius: 0, endRadius: 13)
                LinearGradient(colors: [Color(hex: 0xFFDA9E, opacity: 0.95),
                                        Color(hex: 0xFFBC6C, opacity: 0.5), .clear],
                               startPoint: .top, endPoint: .bottom)
                    .frame(width: 14, height: 59)
                    .rotationEffect(.degrees(31))
                    .blur(radius: 2.5)
            }
        case .liquid:
            RoundedRectangle(cornerRadius: 10)
                .fill(LinearGradient(colors: [.white.opacity(0.72), .white.opacity(0.18)],
                                     startPoint: .topLeading, endPoint: .bottomTrailing))
                .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(.white.opacity(0.75), lineWidth: 1))
                .frame(width: 27.6, height: 20.24)
                .shadow(color: Color(hex: 0x142D5A, opacity: 0.22), radius: 5, y: 4)
                .opacity(hovering ? 1 : 0.85)
                .rotationEffect(.degrees(hovering ? -3 : -8))
                .scaleEffect(hovering && !reduceMotion ? 1.12 : 1)
        }
    }

    var body: some View {
        let palette = env.theme.palette
        Button(action: action) {
            VStack(spacing: 7) {
                ZStack(alignment: .bottomTrailing) {
                    Circle()
                        .fill(ThemePalettes.palette(for: item, mode: .dawn).background)
                        .overlay(Circle().fill(ThemePalettes.palette(for: item, mode: .dusk).background)
                            .opacity(previewDusk ? 1 : 0))
                        .overlay { ZStack { detail } }
                        .clipShape(Circle())
                        .overlay(Circle().strokeBorder(Color(hex: 0x7F6E5A, opacity: 0.18), lineWidth: 1))
                        .frame(width: 46, height: 46)
                        .padding(2)
                        .overlay(Circle().strokeBorder(palette.brand, lineWidth: selected ? 2 : 0))
                        .shadow(color: .black.opacity(hovering ? 0.22 : 0), radius: 10, y: 8)
                        .scaleEffect(hovering && !reduceMotion ? 1.5 : 1)
                    if selected {
                        Image(systemName: "checkmark")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundStyle(palette.card)
                            .frame(width: 16, height: 16)
                            .background(palette.brand, in: Circle())
                    }
                }
                Text(item.title)
                    .font(.system(size: 13, weight: selected ? .semibold : .medium))
                    .foregroundStyle(selected ? palette.brand : palette.text)
            }
        }
        .buttonStyle(.plain)
        .onHover { value in
            withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.3)) { hovering = value }
        }
        .accessibilityLabel(item.title)
        .accessibilityAddTraits(selected ? .isSelected : [])
        .task(id: reduceMotion) {
            // 对齐 ThemeSwatch.vue 的 6 秒循环。停留时不需要每帧重绘设置页。
            previewDusk = false
            guard !reduceMotion else { return }
            do {
                try await Task.sleep(for: .seconds(2))
                while !Task.isCancelled {
                    withAnimation(.easeInOut(duration: 1)) { previewDusk.toggle() }
                    try await Task.sleep(for: .seconds(3))
                }
            } catch { return }
        }
    }
}

private struct SettingsThemeCard: View {
    @Environment(AppEnvironment.self) private var env
    @State private var appIcon = "window-dark"
    @State private var iconError: String?
    @State private var iconBusyId: String?

    private struct AppIconOption: Identifiable {
        let id: String
        let label: String
    }

    private let iconOptions: [AppIconOption] = [
        AppIconOption(id: "window-dark", label: "深色窗户"),
        AppIconOption(id: "window-light", label: "浅色窗户"),
        AppIconOption(id: "leaf-dark", label: "深色叶片"),
        AppIconOption(id: "leaf-light", label: "浅色叶片")
    ]

    var body: some View {
        let palette = env.theme.palette
        SettingsSectionCard(title: "主题") {
            VStack(alignment: .leading, spacing: 14) {
                HStack(alignment: .center, spacing: 22) {
                    ForEach(IhomyThemeID.allCases) { item in
                        ThemeSample(item: item, selected: env.theme.theme == item) {
                            env.theme.setTheme(item)
                        }
                    }
                    Spacer(minLength: 0)
                }

                Toggle(isOn: Binding(
                    get: { env.theme.autoMode },
                    set: { env.theme.setAutoMode($0) }
                )) {
                    Text("日出日落自动切换晨幕色彩")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.text)
                }
                .tint(palette.brand)

                if !env.theme.autoMode {
                    HStack(spacing: 18) {
                        radio(title: "晨", selected: env.theme.mode == .dawn) {
                            env.theme.setMode(.dawn)
                        }
                        radio(title: "暮", selected: env.theme.mode == .dusk) {
                            env.theme.setMode(.dusk)
                        }
                    }
                }

                SettingsDashedDivider()

                SettingsFormLabel(text: "应用图标")
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 72), spacing: 8)], alignment: .leading, spacing: 8) {
                    ForEach(iconOptions) { option in
                        Button {
                            selectIcon(option.id)
                        } label: {
                            VStack(spacing: 6) {
                                Image("preview-\(option.id)")
                                    .resizable()
                                    .scaledToFill()
                                    .frame(width: 44, height: 44)
                                    .clipShape(RoundedRectangle(cornerRadius: 9, style: .continuous))
                                    .accessibilityHidden(true)
                                Text(option.label)
                                    .font(.system(size: 12, weight: appIcon == option.id ? .semibold : .regular))
                                    .foregroundStyle(appIcon == option.id ? palette.brand : palette.text)
                                    .lineLimit(1)
                            }
                            .padding(.horizontal, 8)
                            .padding(.vertical, 8)
                            .background(
                                appIcon == option.id ? palette.brand.opacity(0.08) : Color.clear,
                                in: RoundedRectangle(cornerRadius: 12, style: .continuous)
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: 12, style: .continuous)
                                    .strokeBorder(appIcon == option.id ? palette.brand : Color.clear, lineWidth: 1)
                            )
                            .opacity(iconBusyId != nil ? 0.55 : 1)
                        }
                        .buttonStyle(.plain)
                        .disabled(iconBusyId != nil || !UIApplication.shared.supportsAlternateIcons)
                        .accessibilityLabel(option.label)
                        .accessibilityAddTraits(appIcon == option.id ? .isSelected : [])
                    }
                }
                .onAppear { appIcon = UIApplication.shared.alternateIconName ?? "window-dark" }
                if !UIApplication.shared.supportsAlternateIcons {
                    SettingsTipText(text: "此设备或当前版本不支持更换应用图标。")
                }
                SettingsErrorText(text: iconError)
                SettingsTipText(text: "应用内图标即时切换；主屏幕桌面图标切换需安装包含对应图标资源的版本。")
            }
        }
    }

    private func radio(title: String, selected: Bool, action: @escaping () -> Void) -> some View {
        SettingsRadioRow(title: title, selected: selected, action: action)
    }

    @MainActor
    private func selectIcon(_ id: String) {
        guard UIApplication.shared.supportsAlternateIcons, iconBusyId == nil, id != appIcon,
              iconOptions.contains(where: { $0.id == id }) else { return }
        iconBusyId = id
        iconError = nil
        Task { @MainActor in
            defer { iconBusyId = nil }
            do {
                try await UIApplication.shared.setAlternateIconName(id == "window-dark" ? nil : id)
                appIcon = UIApplication.shared.alternateIconName ?? "window-dark"
                SettingsLocalStore.setString(appIcon, key: "ihomy:app-icon")
            } catch {
                iconError = "图标切换失败，请重试。"
            }
        }
    }
}

// MARK: - 背景字段(暖居背景 / 屏保共用)

struct SettingsBackgroundFields: Equatable {
    var pick: String = "preset"
    var preset: String = "linen"
    var url: String = ""
    var opacity: Double = 60

    static let presetIds = ["amber", "sage", "linen", "dusk", "plain"]

    static func presetLabel(_ id: String) -> String {
        switch id {
        case "amber": return "暖阳"
        case "sage": return "林影"
        case "linen": return "亚麻"
        case "dusk": return "暮色"
        case "plain": return "素色"
        default: return "暖阳"
        }
    }

    static func isAllowedImageURL(_ raw: String) -> Bool {
        raw.hasPrefix("/files/") || raw.hasPrefix("http://") || raw.hasPrefix("https://")
    }

    static func number(_ any: Any?) -> Double? {
        if let value = any as? NSNumber { return value.doubleValue }
        if let value = any as? String { return Double(value) }
        if let value = any as? Double { return value }
        if let value = any as? Int { return Double(value) }
        return nil
    }

    init(pick: String = "preset", preset: String = "linen", url: String = "", opacity: Double = 60) {
        self.pick = pick
        self.preset = preset
        self.url = url
        self.opacity = opacity
    }

    init(dictionary: [String: Any], defaultPreset: String = "linen") {
        let out = SettingsBackgroundFields(preset: defaultPreset)
        let pickValue = dictionary["pick"] as? String
        pick = pickValue == "upload" ? "upload" : "preset"
        if let rawPreset = dictionary["preset"] as? String, Self.presetIds.contains(rawPreset) {
            preset = rawPreset
        } else {
            preset = defaultPreset
        }
        if let rawURL = dictionary["url"] as? String, Self.isAllowedImageURL(rawURL) {
            url = rawURL
        } else {
            url = ""
        }
        if let rawOpacity = Self.number(dictionary["opacity"]), rawOpacity.isFinite {
            opacity = min(100, max(20, rawOpacity.rounded()))
        } else {
            opacity = out.opacity
        }
    }

    var dictionary: [String: Any] {
        [
            "pick": pick,
            "preset": preset,
            "url": url,
            "opacity": opacity
        ]
    }
}

struct SettingsWarmBg: Equatable {
    var mode: String = "mine"
    var image: SettingsBackgroundFields

    init() {
        image = SettingsBackgroundFields()
    }

    init(rawString: String?, defaultPreset: String = "linen") {
        var parsedMode = "mine"
        var parsedFields = SettingsBackgroundFields(preset: defaultPreset)
        if let rawString, let data = rawString.data(using: .utf8),
           let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            if let mode = object["mode"] as? String, mode == "mine" || mode == "weather" {
                parsedMode = mode
            }
            parsedFields = SettingsBackgroundFields(dictionary: object, defaultPreset: defaultPreset)
        }
        mode = parsedMode
        image = parsedFields
    }

    var jsonString: String {
        var dict = image.dictionary
        dict["mode"] = mode
        guard JSONSerialization.isValidJSONObject(dict),
              let data = try? JSONSerialization.data(withJSONObject: dict),
              let text = String(data: data, encoding: .utf8) else { return "{}" }
        return text
    }

}

/// 内置氛围色块与 Web utils/warmBackground.js 采用相同的方向、色板、顺序及浓度。
struct SettingsBackgroundSwatch: View {
    @Environment(AppEnvironment.self) private var env
    let preset: String

    var body: some View {
        let palette = env.theme.palette
        GeometryReader { proxy in
            let size = proxy.size
            ZStack {
                switch preset {
                case "amber":
                    base(palette.background, palette.backgroundSecondary, degrees: 155, size: size)
                    glow(palette.blob1, 0.42, 0.82, 0.06, 0.55, size)
                    glow(palette.blob2, 0.55, 0.22, 0.16, 0.58, size)
                case "sage":
                    base(palette.background, palette.backgroundSecondary, degrees: 200, size: size)
                    glow(palette.blob5, 0.4, 0.78, 0.2, 0.58, size)
                    glow(palette.blob3, 0.5, 0.14, 0.76, 0.60, size)
                case "dusk":
                    base(palette.backgroundSecondary, palette.background, degrees: 170, size: size)
                    glow(palette.blob2, 0.36, 0.2, 0.08, 0.56, size)
                    glow(palette.blob1, 0.5, 0.76, 0.82, 0.62, size)
                case "plain":
                    LinearGradient(colors: [palette.background, palette.backgroundSecondary], startPoint: .top, endPoint: .bottom)
                default:
                    Image("PaperGrain").resizable(resizingMode: .tile)
                    palette.card.opacity(0.42)
                }
            }
            .frame(width: size.width, height: size.height)
        }
    }

    // CSS circle 的百分比相对最远角，linear-gradient 的方向按实际容器宽高计算。
    private func glow(_ color: Color, _ alpha: Double, _ x: CGFloat, _ y: CGFloat,
                      _ radius: CGFloat, _ size: CGSize) -> some View {
        let distance = hypot(max(x, 1 - x) * size.width, max(y, 1 - y) * size.height)
        return RadialGradient(colors: [color.opacity(alpha), color.opacity(0)], center: .init(x: x, y: y),
                              startRadius: 0, endRadius: max(1, distance * radius))
    }

    private func base(_ first: Color, _ last: Color, degrees: CGFloat, size: CGSize) -> some View {
        let angle = degrees * .pi / 180
        let dx = sin(angle)
        let dy = -cos(angle)
        let length = (abs(dx) * size.width + abs(dy) * size.height) / 2
        let x = dx * length / max(1, size.width)
        let y = dy * length / max(1, size.height)
        return LinearGradient(colors: [first, last], startPoint: .init(x: 0.5 - x, y: 0.5 - y),
                              endPoint: .init(x: 0.5 + x, y: 0.5 + y))
    }
}

struct SettingsDashedDivider: View {
    @Environment(AppEnvironment.self) private var env

    var body: some View {
        let palette = env.theme.palette
        Rectangle()
            .fill(Color.clear)
            .frame(height: 1)
            .overlay(
                Rectangle()
                    .stroke(style: StrokeStyle(lineWidth: 1, dash: [4, 4]))
                    .foregroundStyle(palette.border)
            )
            .padding(.vertical, 2)
    }
}

struct SettingsRadioRow: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    var hint: String? = nil
    let selected: Bool
    let action: () -> Void

    var body: some View {
        let palette = env.theme.palette
        Button(action: action) {
            HStack(alignment: hint == nil ? .center : .top, spacing: 9) {
                ZStack {
                    Circle()
                        .strokeBorder(selected ? palette.brand : palette.textTertiary.opacity(0.55), lineWidth: 1.5)
                        .frame(width: 16, height: 16)
                    if selected {
                        Circle()
                            .fill(palette.brand)
                            .frame(width: 8, height: 8)
                    }
                }
                .padding(.top, hint == nil ? 0 : 1)
                VStack(alignment: .leading, spacing: 3) {
                    Text(title)
                        .font(.system(size: 13, weight: selected ? .semibold : .regular))
                        .foregroundStyle(selected ? palette.text : palette.textSecondary)
                        .multilineTextAlignment(.leading)
                    if let hint, !hint.isEmpty {
                        SettingsTipText(text: hint)
                    }
                }
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

// MARK: - 背景图片选择器

struct SettingsBackgroundPicker: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var fields: SettingsBackgroundFields
    var showOpacity: Bool = true
    var showPhoto: Bool = true
    var customTile: Bool = false
    var presetsLabel: String = "内置氛围"

    @State private var selection: PhotosPickerItem?
    @State private var uploading = false

    private var hasPhoto: Bool { !fields.url.isEmpty }

    private var gridColumns: [GridItem] {
        [GridItem(.adaptive(minimum: 86), spacing: 10)]
    }

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 14) {
            SettingsFormLabel(text: presetsLabel)
            LazyVGrid(columns: gridColumns, alignment: .leading, spacing: 10) {
                ForEach(SettingsBackgroundFields.presetIds, id: \.self) { preset in
                    let active = fields.pick != "upload" && fields.preset == preset
                    Button {
                        fields.pick = "preset"
                        fields.preset = preset
                    } label: {
                        VStack(spacing: 6) {
                            SettingsBackgroundSwatch(preset: preset)
                                .frame(height: 54)
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                                        .strokeBorder(active ? palette.brand : palette.border, lineWidth: active ? 2 : 1)
                                )
                            Text(SettingsBackgroundFields.presetLabel(preset))
                                .font(.system(size: 12, weight: active ? .semibold : .regular))
                                .foregroundStyle(active ? palette.brand : palette.textSecondary)
                                .lineLimit(1)
                        }
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(SettingsBackgroundFields.presetLabel(preset))
                    .accessibilityAddTraits(active ? .isSelected : [])
                }
                if customTile {
                    customTileView(palette: palette)
                }
            }

            if customTile {
                VStack(alignment: .leading, spacing: 6) {
                    if hasPhoto {
                        PhotosPicker(selection: $selection, matching: .images) {
                            Text("更换照片")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundStyle(palette.brand)
                        }
                        .buttonStyle(.plain)
                        .disabled(uploading)
                    }
                    Text(env.session.isLoggedIn ? "支持 JPG、PNG、WebP,建议横图,单张不超过 8MB。" : "上传自己的照片需要先登录。")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }

            if showPhoto {
                SettingsDashedDivider()
                SettingsFormLabel(text: "我的照片")
                HStack(alignment: .center, spacing: 12) {
                    Group {
                        if hasPhoto {
                            RemoteImage(path: fields.url, thumbnail: false)
                        } else {
                            palette.backgroundSecondary
                        }
                    }
                    .frame(width: 84, height: 60)
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
                    VStack(alignment: .leading, spacing: 8) {
                        if env.session.isLoggedIn {
                            PhotosPicker(selection: $selection, matching: .images) {
                                HStack(spacing: 5) {
                                    if uploading {
                                        ProgressView().controlSize(.small)
                                    }
                                    Text(hasPhoto ? "更换照片" : "上传照片")
                                }
                                .font(.system(size: 13, weight: .semibold))
                            }
                            .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                            .disabled(uploading)
                        } else {
                            Button {
                                env.showMobileToast("上传自己的照片需要先登录。", style: .warning)
                            } label: {
                                Text(hasPhoto ? "更换照片" : "上传照片")
                            }
                            .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                        }
                        if hasPhoto {
                            Button {
                                fields.url = ""
                                fields.pick = "preset"
                            } label: {
                                Text("移除照片")
                            }
                            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        }
                    }
                    Spacer(minLength: 0)
                }
                Text(env.session.isLoggedIn ? "支持 JPG、PNG、WebP,建议横图,单张不超过 8MB。" : "上传自己的照片需要先登录。")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textTertiary)
                    .fixedSize(horizontal: false, vertical: true)
            }

            if showOpacity {
                SettingsDashedDivider()
                SettingsFormLabel(text: "背景浓度")
                HStack(spacing: 10) {
                    Slider(
                        value: Binding(
                            get: { fields.opacity },
                            set: { fields.opacity = min(100, max(20, $0.rounded())) }
                        ),
                        in: 20...100,
                        step: 1
                    )
                    .tint(palette.brand)
                    Text("\(Int(fields.opacity.rounded()))")
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(palette.textSecondary)
                        .frame(minWidth: 28, alignment: .trailing)
                }
                SettingsTipText(text: "数值越高背景越明显;觉得影响阅读就调低。")
            }
        }
        .onChange(of: selection) { _, item in
            guard let item else { return }
            upload(item: item)
        }
    }

    @ViewBuilder
    private func customTileView(palette: ThemePalette) -> some View {
        let active = fields.pick == "upload"
        let tile = VStack(spacing: 6) {
            ZStack {
                if hasPhoto {
                    RemoteImage(path: fields.url, thumbnail: false)
                } else {
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .fill(palette.backgroundSecondary.opacity(0.5))
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .strokeBorder(style: StrokeStyle(lineWidth: 1, dash: [5, 4]))
                        .foregroundStyle(palette.textTertiary.opacity(0.55))
                    if uploading {
                        ProgressView().tint(palette.brand)
                    } else {
                        Image(systemName: "plus")
                            .font(.system(size: 18, weight: .medium))
                            .foregroundStyle(palette.textSecondary)
                    }
                }
            }
            .frame(height: 54)
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(active ? palette.brand : Color.clear, lineWidth: 2)
            )
            Text("自定义")
                .font(.system(size: 12, weight: active ? .semibold : .regular))
                .foregroundStyle(active ? palette.brand : palette.textSecondary)
                .lineLimit(1)
        }

        Group {
            if hasPhoto {
                Button {
                    fields.pick = "upload"
                } label: { tile }
                .buttonStyle(.plain)
                .disabled(uploading)
                .accessibilityAddTraits(active ? .isSelected : [])
            } else if env.session.isLoggedIn {
                PhotosPicker(selection: $selection, matching: .images) {
                    tile
                }
                .buttonStyle(.plain)
                .disabled(uploading)
                .accessibilityAddTraits(active ? .isSelected : [])
            } else {
                Button {
                    env.showMobileToast("上传自己的照片需要先登录。", style: .warning)
                } label: { tile }
                .buttonStyle(.plain)
            }
        }
    }

    private func upload(item: PhotosPickerItem) {
        guard env.session.isLoggedIn else {
            selection = nil
            env.showMobileToast("上传自己的照片需要先登录。", style: .warning)
            return
        }
        uploading = true
        Task { @MainActor in
            defer {
                uploading = false
                selection = nil
            }
            guard let picked = await SettingsUpload.imageFromPickerItem(item) else {
                env.showMobileToast("请选择图片文件", style: .warning)
                return
            }
            let data = picked.0
            let filename = picked.1
            guard data.count <= 8 * 1024 * 1024 else {
                env.showMobileToast("图片太大,请选择 8MB 以内的图片", style: .warning)
                return
            }
            guard Self.looksLikeImage(data) else {
                env.showMobileToast("请选择图片文件", style: .warning)
                return
            }
            do {
                let url = try await SettingsUpload.image(
                    env: env,
                    data: data,
                    filename: filename,
                    mimeType: Self.mimeType(filename: filename)
                )
                guard !url.isEmpty else { throw URLError(.badServerResponse) }
                fields.pick = "upload"
                fields.url = url
                env.showMobileToast("背景已更新", style: .success)
            } catch {
                env.showMobileToast("上传失败,请稍后再试", style: .error)
            }
        }
    }

    private static func mimeType(filename: String) -> String {
        switch (filename as NSString).pathExtension.lowercased() {
        case "png": return "image/png"
        case "webp": return "image/webp"
        case "gif": return "image/gif"
        case "heic": return "image/heic"
        default: return "image/jpeg"
        }
    }

    private static func looksLikeImage(_ data: Data) -> Bool {
        guard data.count >= 12 else { return false }
        let bytes = [UInt8](data.prefix(12))
        if bytes[0] == 0xFF && bytes[1] == 0xD8 { return true }
        if bytes[0] == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47 { return true }
        if bytes[0] == 0x47 && bytes[1] == 0x49 && bytes[2] == 0x46 { return true }
        if bytes[0] == 0x52 && bytes[1] == 0x49 && bytes[2] == 0x46 && bytes[3] == 0x46,
           bytes[8] == 0x57 && bytes[9] == 0x45 && bytes[10] == 0x42 && bytes[11] == 0x50 { return true }
        if bytes[4] == 0x66 && bytes[5] == 0x74 && bytes[6] == 0x79 && bytes[7] == 0x70 { return true }
        return false
    }
}

// MARK: - 暖居背景 + 窗下桌面

struct SettingsWarmBackgroundCard: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var warmBg: SettingsWarmBg

    private var backgroundAvailable: Bool {
        env.theme.theme == .warm && !env.layout.isMobileLayout
    }

    private var previewFields: SettingsBackgroundFields {
        warmBg.image
    }

    var body: some View {
        let palette = env.theme.palette
        SettingsSectionCard(title: "暖居") {
            VStack(alignment: .leading, spacing: 14) {
                if backgroundAvailable {
                    VStack(alignment: .leading, spacing: 14) {
                        SettingsFormLabel(text: "背景来源")
                        HStack(spacing: 18) {
                            SettingsRadioRow(title: "我的背景", selected: warmBg.mode == "mine") {
                                warmBg.mode = "mine"
                            }
                            SettingsRadioRow(title: "每日天气图", selected: warmBg.mode == "weather") {
                                warmBg.mode = "weather"
                            }
                        }

                        if warmBg.mode == "mine" {
                            VStack(alignment: .leading, spacing: 8) {
                                ZStack {
                                    if previewFields.pick == "upload",
                                       !previewFields.url.isEmpty,
                                       env.session.isLoggedIn {
                                        RemoteImage(path: previewFields.url, thumbnail: false)
                                    } else {
                                        SettingsBackgroundSwatch(preset: previewFields.preset)
                                    }
                                }
                                .frame(height: 96)
                                .frame(maxWidth: .infinity)
                                .opacity(previewFields.opacity / 100)
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                                        .strokeBorder(palette.border, lineWidth: 1)
                                )
                                .accessibilityLabel("效果预览")

                                Slider(
                                    value: Binding(
                                        get: { warmBg.image.opacity },
                                        set: { warmBg.image.opacity = min(100, max(20, $0.rounded())) }
                                    ),
                                    in: 20...100,
                                    step: 1
                                )
                                .tint(palette.brand)
                                .accessibilityLabel("背景浓度")
                            }

                            SettingsBackgroundPicker(
                                fields: $warmBg.image,
                                showOpacity: false,
                                showPhoto: false,
                                customTile: true,
                                presetsLabel: "背景"
                            )

                            Button {
                                warmBg = SettingsWarmBg()
                            } label: {
                                Text("恢复默认")
                            }
                            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        }
                    }
                } else {
                    Text(env.theme.theme == .warm
                         ? "背景只对桌面端的暖居外壳生效;手机上不显示这组设置。"
                         : "当前是光尘主题,切到暖居后就能设置背景。")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                        .fixedSize(horizontal: false, vertical: true)
                }

                SettingsDashedDivider()
                SettingsWindowDeskSettings()
            }
        }
    }
}

struct SettingsWindowDeskState: Equatable {
    var enabled: Bool = true
    var destinations: [String: String] = [:]

    static let storageKey = "ihomy:window-desk:v1"
    static let objectOrder = ["cup", "fruit", "journal", "leaf", "bookmark", "record", "recipe"]

    static func objectLabel(_ kind: String) -> String {
        switch kind {
        case "cup": return "咖啡杯与茶杯"
        case "fruit": return "时令水果"
        case "journal": return "布面日记本"
        case "leaf": return "季节枝叶"
        case "bookmark": return "压花书签"
        case "record": return "黑胶唱片"
        case "recipe": return "木夹食谱卡"
        default: return kind
        }
    }

    static let destinations: [(path: String, label: String)] = [
        ("/weather", "天气"),
        ("/library", "书架"),
        ("/diary", "日记本"),
        ("/music", "背景音乐"),
        ("/kitchen", "厨房"),
        ("/kitchen/ingredients", "食材"),
        ("/plan", "日程提醒")
    ]

    static let defaultPaths: [String: String] = [
        "cup": "/weather",
        "fruit": "/kitchen/ingredients",
        "journal": "/diary",
        "leaf": "/plan",
        "bookmark": "/library",
        "record": "/music",
        "recipe": "/kitchen"
    ]

    static func load() -> SettingsWindowDeskState {
        let object = SettingsLocalStore.dictionary(storageKey)
        let enabledValue: Bool
        if let value = object["enabled"] as? Bool {
            enabledValue = value
        } else if let value = object["enabled"] as? NSNumber {
            enabledValue = value.boolValue
        } else {
            enabledValue = true
        }
        var parsedDestinations: [String: String] = [:]
        if let saved = object["destinations"] as? [String: Any] {
            for (key, value) in saved {
                if let path = value as? String, !path.isEmpty { parsedDestinations[key] = path }
            }
        }
        return SettingsWindowDeskState(enabled: enabledValue, destinations: parsedDestinations)
    }

    func save() {
        SettingsLocalStore.saveDictionary(
            ["enabled": enabled, "destinations": destinations],
            key: Self.storageKey
        )
    }

}

struct SettingsWindowDeskSettings: View {
    @Environment(AppEnvironment.self) private var env
    private let desk = NativeWindowDesk.shared
    @State private var kind = "cup"

    private var state: SettingsWindowDeskState {
        get { desk.state }
        nonmutating set { desk.state = newValue }
    }

    private var available: [(path: String, label: String)] { desk.available(env) }

    private var targetPath: String? {
        let paths = available.map { $0.path }
        if let saved = state.destinations[kind], paths.contains(saved) { return saved }
        if let fallback = SettingsWindowDeskState.defaultPaths[kind], paths.contains(fallback) { return fallback }
        return nil
    }

    private var targetLabel: String {
        guard let targetPath else { return "选择打开的页面" }
        return SettingsWindowDeskState.destinations.first(where: { $0.path == targetPath })?.label ?? targetPath
    }

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 12) {
            Text("窗下桌面")
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(palette.text)

            HStack(spacing: 10) {
                Toggle("", isOn: Binding(
                    get: { state.enabled },
                    set: { state.enabled = $0 }
                ))
                .labelsHidden()
                .accessibilityLabel("踩一踩")
                .tint(palette.brand)
                Text("踩一踩")
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 0)
            }

            if state.enabled {
                SettingsTipText(text: "轻点页面会留下短暂的爪印。点击物品打开对应功能，拖动平板桌沿的物品可临时调整位置。")
                NativeWindowShelf()
                SettingsFormLabel(text: "点击物品时打开")

                HStack(spacing: 8) {
                    Menu {
                        ForEach(SettingsWindowDeskState.objectOrder, id: \.self) { id in
                            Button {
                                kind = id
                            } label: {
                                if kind == id {
                                    Label(SettingsWindowDeskState.objectLabel(id), systemImage: "checkmark")
                                } else {
                                    Text(SettingsWindowDeskState.objectLabel(id))
                                }
                            }
                        }
                    } label: {
                        menuField(title: SettingsWindowDeskState.objectLabel(kind), palette: palette)
                    }
                    .accessibilityLabel("选择桌面物品")

                    Image(systemName: "arrow.right")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(palette.textTertiary)

                    Menu {
                        if available.isEmpty {
                            Text("暂无可打开的页面")
                        } else {
                            ForEach(Array(available.enumerated()), id: \.offset) { _, entry in
                                Button {
                                    setTarget(entry.path)
                                } label: {
                                    if targetPath == entry.path {
                                        Label(entry.label, systemImage: "checkmark")
                                    } else {
                                        Text(entry.label)
                                    }
                                }
                            }
                        }
                    } label: {
                        menuField(title: targetLabel, palette: palette, dimmed: targetPath == nil)
                    }
                    .accessibilityLabel("选择打开的页面")
                }

                // 初次抽样可能为空。只要有可用入口就允许重新摆放，预览由 NativeWindowShelf 统一生成。
                if !available.isEmpty {
                    Button("换一批") { desk.rearrange() }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                }
            }
        }
        .task(id: env.session.familyScopeKey) {
            if env.mobileTabs.modules.isEmpty { await env.mobileTabs.loadModules(env: env) }
        }
    }

    private func menuField(title: String, palette: ThemePalette, dimmed: Bool = false) -> some View {
        HStack(spacing: 4) {
            Text(title)
                .font(.system(size: 13))
                .foregroundStyle(dimmed ? palette.textTertiary : palette.text)
                .lineLimit(1)
            Image(systemName: "chevron.up.chevron.down")
                .font(.system(size: 9, weight: .semibold))
                .foregroundStyle(palette.textTertiary)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .frame(minWidth: 104, alignment: .leading)
        .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    private func setTarget(_ path: String) {
        if path == SettingsWindowDeskState.defaultPaths[kind] {
            state.destinations.removeValue(forKey: kind)
        } else {
            state.destinations[kind] = path
        }
    }
}

// MARK: - Wallpaper Engine

private struct SettingsWallpaperTokenResponse: Decodable {
    let refreshToken: String?
}

struct SettingsWallpaperCard: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.openURL) private var openURL
    @State private var copying = false
    @State private var copied = false

    var body: some View {
        let palette = env.theme.palette
        SettingsSectionCard(title: "Wallpaper Engine") {
            VStack(alignment: .leading, spacing: 12) {
                Text(copied ? "壁纸令牌已复制，2 分钟后从剪贴板清除" : "点击复制时获取专用壁纸令牌")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 10)
                    .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
                    .accessibilityLabel("壁纸令牌")

                HStack(spacing: 8) {
                    Button {
                        Task { await copyToken() }
                    } label: {
                        Text("复制壁纸令牌")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                    .disabled(copying || !env.session.isLoggedIn)

                    Button {
                        openWallpaper()
                    } label: {
                        Text("预览壁纸页")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                }

                SettingsTipText(text: "等同登录凭证，请勿分享；过期或改密码后重新复制一次。")
            }
        }
    }

    @MainActor
    private func copyToken() async {
        guard env.session.isLoggedIn, !copying else { return }
        let generation = env.session.sessionGeneration
        copying = true
        copied = false
        defer { copying = false }
        do {
            let result: SettingsWallpaperTokenResponse = try await env.api.post("/auth/wallpaper-token", body: EmptyBody())
            guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
            copied = SettingsPasteboard.copySecret(result.refreshToken ?? "")
            if !copied { env.showMobileToast("未获取到壁纸令牌，请重试", style: .warning) }
        } catch {
            env.showMobileToast("获取壁纸令牌失败，请重试", style: .error)
        }
    }

    private func openWallpaper() {
        guard let url = AppConfig.webURL("/wallpaper") else {
            env.showMobileToast("无法打开壁纸页", style: .error)
            return
        }
        openURL(url)
    }
}
