import SwiftUI

/// 手机壳「我的」页:逐段翻译 Web `components/MobileMePage.vue`。
/// - 家庭封面只在有封面图时占位(16:9 圆角 14,不挂点击);
/// - 资料卡(56 头像 + 昵称/家庭名) → 多家庭切换(可展开,44 封面缩略图) → 设置(晨暮/语言/底部导航) → 功能入口 → 退出登录;
/// - 退出登录不再二次确认(与 Web 一致),切换家庭成功后提示「切换家庭 ✓」并复位会话缓存。
struct MobileMeView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.meRowPressed) private var rowPressed

    @State private var family: FamilyInfo?
    @State private var families: [FamilyMembership] = []
    @State private var showFamilySwitch = false
    @State private var switchingFamilyId: Int64?

    var body: some View {
        let palette = env.theme.palette
        let isDark = env.theme.mode == .dusk
        ScrollView {
            VStack(spacing: 0) {
                if let cover = family?.coverImage, !cover.isEmpty {
                    familyCover(cover)
                        .padding(.bottom, 12)
                }

                headerCard(palette: palette, isDark: isDark)
                    .padding(.bottom, 16)

                if env.session.isLoggedIn && families.count > 1 {
                    familySwitchSection(palette: palette, isDark: isDark)
                        .padding(.bottom, 12)
                }

                settingsSection(palette: palette, isDark: isDark)
                    .padding(.bottom, 12)

                if env.session.isLoggedIn {
                    featureSection(palette: palette, isDark: isDark)
                        .padding(.bottom, 12)

                    logoutSection(palette: palette, isDark: isDark)
                        .padding(.bottom, 12)
                }
            }
            .padding(.top, 16)
            .padding(.horizontal, 16)
            .padding(.bottom, 80)
        }
        .background(Color.clear)
        .task(id: env.session.familyScopeKey) {
            await load()
        }
    }

    // MARK: - 家庭封面

    private func familyCover(_ path: String) -> some View {
        Color.clear
            .aspectRatio(16.0 / 9.0, contentMode: .fit)
            .background(Color.black.opacity(0.04))
            .overlay(
                RemoteImage(path: path, thumbnail: false)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            )
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
    }

    // MARK: - 资料卡

    private func headerCard(palette: ThemePalette, isDark: Bool) -> some View {
        let user = env.session.user
        let nickname = (user?.nickname?.isEmpty == false) ? (user!.nickname ?? "") : "登录查看更多"
        let initial = String(((user?.nickname?.isEmpty == false) ? (user!.nickname ?? "U") : "U").prefix(1))
        let familyName = (family?.name?.isEmpty == false) ? (family!.name ?? "ihomy") : "ihomy"
        return HStack(spacing: 14) {
            ZStack {
                // Web `.el-avatar`:品牌色实底 + 品牌文字色,字号固定 14。
                Circle().fill(palette.brand)
                if let avatar = user?.avatar, !avatar.isEmpty {
                    RemoteImage(path: avatar, thumbnail: true)
                        .frame(width: 56, height: 56)
                        .clipShape(Circle())
                } else {
                    Text(initial)
                        .font(.system(size: 14))
                        .foregroundStyle(palette.brandText)
                }
            }
            .frame(width: 56, height: 56)

            VStack(alignment: .leading, spacing: 2) {
                Text(nickname)
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundStyle(isDark ? Color(hex: 0xE8DCC8) : palette.text)
                    .lineLimit(1)
                Text(familyName)
                    .font(.system(size: 13))
                    .foregroundStyle(
                        isDark ? Color(hex: 0xE8DCC8).opacity(0.5) : palette.textSecondary
                    )
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            if !env.session.isLoggedIn {
                Button {
                    env.router.pushMobile(.web(path: "/login", title: "登录"))
                } label: {
                    Text("登录查看更多")
                        .font(.system(size: 13))
                        .foregroundStyle(isDark ? Color(hex: 0x1A1A1A) : Color.white)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 6)
                        .frame(minHeight: 44)
                        .background(
                            isDark ? palette.brand : env.theme.primaryColor,
                            in: RoundedRectangle(cornerRadius: 8, style: .continuous)
                        )
                }
                .buttonStyle(.plain)
                .accessibilityLabel("登录查看更多")
            }
        }
        .padding(.vertical, 20)
        .padding(.horizontal, 16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(sectionFill(palette: palette, isDark: isDark))
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(sectionBorder(palette: palette, isDark: isDark), lineWidth: 1)
        )
    }

    // MARK: - 家庭切换

    private func familySwitchSection(palette: ThemePalette, isDark: Bool) -> some View {
        VStack(spacing: 0) {
            Button {
                withAnimation(.easeInOut(duration: 0.22)) {
                    showFamilySwitch.toggle()
                }
            } label: {
                rowContent(
                    icon: .family,
                    title: "切换家庭",
                    palette: palette,
                    showsDivider: true
                ) {
                    Image(systemName: "arrow.right")
                        .font(.system(size: 14))
                        .foregroundStyle(palette.textSecondary)
                        .rotationEffect(.degrees(showFamilySwitch ? 90 : 0))
                        .animation(.easeInOut(duration: 0.2), value: showFamilySwitch)
                }
            }
            .buttonStyle(MeRowButtonStyle(isDark: isDark))

            if showFamilySwitch {
                VStack(spacing: 0) {
                    ForEach(Array(families.enumerated()), id: \.element.id) { index, item in
                        familyItem(item, palette: palette, isDark: isDark, showsDivider: index < families.count - 1)
                    }
                }
                .transition(.opacity)
            }
        }
        .background(sectionFill(palette: palette, isDark: isDark))
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(sectionBorder(palette: palette, isDark: isDark), lineWidth: 1)
        )
    }

    private func familyItem(
        _ item: FamilyMembership,
        palette: ThemePalette,
        isDark: Bool,
        showsDivider: Bool
    ) -> some View {
        let active = item.isCurrent == true
        // Web `.family-item.active`:浅色 `--color-primary`,深色 `--color-brand`;勾选图标继承当前文字色。
        let activeColor = isDark ? palette.brand : env.theme.primaryColor
        let idleColor = isDark ? Color(hex: 0xE8DCC8) : palette.text
        return Button {
            Task { await switchFamily(item) }
        } label: {
            VStack(spacing: 0) {
                HStack(spacing: 10) {
                    familyThumb(item, palette: palette)
                    Text(item.name ?? "")
                        .font(.system(size: 14, weight: active ? .semibold : .regular))
                        .foregroundStyle(active ? activeColor : idleColor)
                        .lineLimit(1)
                        .truncationMode(.tail)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    if active {
                        Image(systemName: "checkmark")
                            .font(.system(size: 14))
                            .foregroundStyle(activeColor)
                    } else if switchingFamilyId == item.familyId {
                        ProgressView().controlSize(.small)
                    }
                }
                .padding(.top, 12)
                .padding(.bottom, 12)
                .padding(.leading, 52)
                .padding(.trailing, 16)
                .contentShape(Rectangle())

                if showsDivider {
                    Rectangle()
                        .fill(dividerColor(isDark: isDark))
                        .frame(height: 1)
                        .padding(.leading, 52)
                }
            }
        }
        .buttonStyle(MeRowButtonStyle(isDark: false))
        .accessibilityLabel(item.name ?? "")
        .accessibilityAddTraits(active ? .isSelected : [])
    }

    private func familyThumb(_ item: FamilyMembership, palette: ThemePalette) -> some View {
        ZStack {
            // Web `FamilyCover size=44 shape=square`:el-avatar 品牌底 + 14pt 品牌文字色。
            RoundedRectangle(cornerRadius: 11, style: .continuous)
                .fill(palette.brand)
            if let cover = item.coverImage, !cover.isEmpty {
                RemoteImage(path: cover, thumbnail: true)
                    .frame(width: 44, height: 44)
                    .clipShape(RoundedRectangle(cornerRadius: 11, style: .continuous))
            } else {
                Text(String((item.name?.isEmpty == false ? item.name! : "i").prefix(1)))
                    .font(.system(size: 14))
                    .foregroundStyle(palette.brandText)
            }
        }
        .frame(width: 44, height: 44)
    }

    // MARK: - 设置区

    private func settingsSection(palette: ThemePalette, isDark: Bool) -> some View {
        VStack(spacing: 0) {
            Button {
                env.theme.setMode(env.theme.mode == .dusk ? .dawn : .dusk)
            } label: {
                rowContent(
                    icon: env.theme.mode == .dusk ? .dusk : .dawn,
                    title: env.theme.mode == .dusk ? "暮" : "晨",
                    palette: palette,
                    showsDivider: true
                ) {
                    MeSwitch(isOn: env.theme.mode == .dusk, palette: palette)
                }
            }
            .buttonStyle(MeRowButtonStyle(isDark: isDark))

            // 语言切换:原生端界面仅中文,按 Web 行结构展示当前值(中/EN)。
            rowContent(
                icon: .language,
                title: "语言",
                palette: palette,
                showsDivider: true
            ) {
                Text("中")
                    .font(.system(size: 14))
                    .foregroundStyle(palette.textSecondary)
            }

            Button {
                env.mobileTabs.openEditor()
            } label: {
                rowContent(
                    icon: .client,
                    title: "底部导航",
                    palette: palette,
                    showsDivider: false
                ) {
                    Image(systemName: "arrow.right")
                        .font(.system(size: 14))
                        .foregroundStyle(palette.textSecondary)
                }
            }
            .buttonStyle(MeRowButtonStyle(isDark: isDark))
        }
        .background(sectionFill(palette: palette, isDark: isDark))
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(sectionBorder(palette: palette, isDark: isDark), lineWidth: 1)
        )
    }

    // MARK: - 功能入口

    private func featureSection(palette: ThemePalette, isDark: Bool) -> some View {
        VStack(spacing: 0) {
            Button {
                env.router.pushMobile(.settings)
            } label: {
                rowContent(
                    icon: .settings,
                    title: "设置",
                    palette: palette,
                    showsDivider: true
                ) {
                    arrowRight(palette: palette)
                }
            }
            .buttonStyle(MeRowButtonStyle(isDark: isDark))

            Button {
                env.router.pushMobile(.member)
            } label: {
                rowContent(
                    icon: .members,
                    title: "成员管理",
                    palette: palette,
                    showsDivider: true
                ) {
                    arrowRight(palette: palette)
                }
            }
            .buttonStyle(MeRowButtonStyle(isDark: isDark))

            Button {
                env.router.pushMobile(.profile)
            } label: {
                rowContent(
                    icon: .profile,
                    title: "个人资料",
                    palette: palette,
                    showsDivider: false
                ) {
                    arrowRight(palette: palette)
                }
            }
            .buttonStyle(MeRowButtonStyle(isDark: isDark))
        }
        .background(sectionFill(palette: palette, isDark: isDark))
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(sectionBorder(palette: palette, isDark: isDark), lineWidth: 1)
        )
    }

    // MARK: - 退出登录

    private func logoutSection(palette: ThemePalette, isDark: Bool) -> some View {
        Button {
            Task { await env.signOut() }
        } label: {
            HStack(spacing: 0) {
                Text("退出登录")
                    .font(.system(size: 15))
                    .foregroundStyle(isDark ? palette.danger : Color(hex: 0xB04A3A))
                    .frame(maxWidth: .infinity)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 14)
            .contentShape(Rectangle())
        }
        .buttonStyle(MeRowButtonStyle(isDark: isDark))
        .background(sectionFill(palette: palette, isDark: isDark))
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(sectionBorder(palette: palette, isDark: isDark), lineWidth: 1)
        )
    }

    // MARK: - 行与图标

    private enum MeIcon {
        case family
        case dawn
        case dusk
        case language
        case client
        case settings
        case members
        case profile

        var symbol: String {
            switch self {
            case .family: return "house.fill"
            case .dawn: return "sun.max.fill"
            case .dusk: return "moon.stars.fill"
            case .language: return "globe"
            case .client: return "iphone"
            case .settings: return "gearshape"
            case .members: return "person.2.fill"
            case .profile: return "person.crop.circle"
            }
        }

        var emoji: String {
            switch self {
            case .family: return "🔄"
            case .dawn: return "☀️"
            case .dusk: return "🌙"
            case .language: return "🌐"
            case .client: return "📱"
            case .settings: return "⚙️"
            case .members: return "👥"
            case .profile: return "👤"
            }
        }
    }

    private func rowContent<Trailing: View>(
        icon: MeIcon,
        title: String,
        palette: ThemePalette,
        showsDivider: Bool,
        @ViewBuilder trailing: () -> Trailing
    ) -> some View {
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                Group {
                    if palette.isWarm {
                        Image(systemName: icon.symbol)
                            .font(.system(size: 17, weight: .medium))
                            .foregroundStyle(palette.text)
                            .frame(width: 28, height: 28)
                    } else {
                        Text(icon.emoji)
                            .font(.system(size: 18))
                            .frame(width: 24)
                    }
                }
                // Web `.me-row:active .me-row-icon { transform: scale(.88) }`。
                .scaleEffect(rowPressed ? 0.88 : 1)
                .animation(.spring(response: 0.22, dampingFraction: 0.72), value: rowPressed)
                Text(title)
                    .font(.system(size: 15))
                    .foregroundStyle(env.theme.mode == .dusk ? Color(hex: 0xE8DCC8) : palette.text)
                    .frame(maxWidth: .infinity, alignment: .leading)
                trailing()
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 14)
            .contentShape(Rectangle())

            if showsDivider {
                Rectangle()
                    .fill(dividerColor(isDark: env.theme.mode == .dusk))
                    .frame(height: 1)
            }
        }
    }

    private func arrowRight(palette: ThemePalette) -> some View {
        Image(systemName: "arrow.right")
            .font(.system(size: 14))
            .foregroundStyle(palette.textSecondary)
    }

    private func sectionFill(palette: ThemePalette, isDark: Bool) -> some View {
        Group {
            if palette.isWarm {
                WarmPaperSurfaceBackground(palette: palette)
            } else {
                isDark ? Color.white.opacity(0.06) : Color.white.opacity(0.5)
            }
        }
    }

    private func sectionBorder(palette: ThemePalette, isDark: Bool) -> Color {
        if palette.isWarm { return palette.border }
        return isDark ? Color.white.opacity(0.06) : Color.black.opacity(0.04)
    }

    private func dividerColor(isDark: Bool) -> Color {
        isDark ? Color.white.opacity(0.04) : Color.black.opacity(0.03)
    }

    // MARK: - 数据

    private func load() async {
        let scope = env.session.familyScopeKey
        let loggedIn = env.session.isLoggedIn
        async let familyTask: FamilyInfo? = fetchFamily()
        async let familiesTask: [FamilyMembership]? = fetchFamiliesIfNeeded(loggedIn)
        let (familyResult, familiesResult) = await (familyTask, familiesTask)
        guard scope == env.session.familyScopeKey else { return }
        if loggedIn {
            if let familyResult { family = familyResult }
        } else {
            family = nil
        }
        families = familiesResult ?? []
    }

    private func fetchFamily() async -> FamilyInfo? {
        try? await env.api.get("/family")
    }

    private func fetchFamiliesIfNeeded(_ loggedIn: Bool) async -> [FamilyMembership]? {
        guard loggedIn else { return nil }
        return try? await env.api.get("/auth/families")
    }

    private func switchFamily(_ item: FamilyMembership) async {
        guard switchingFamilyId == nil else { return }
        switchingFamilyId = item.familyId
        defer { switchingFamilyId = nil }
        do {
            let response: TokenResponse = try await env.api.post(
                "/auth/family/switch",
                body: FamilySwitchRequest(familyId: item.familyId, setDefault: true)
            )
            env.session.applySessionResponse(response)
            env.resetMobileSessionCaches()
            env.router.reset()
            env.showMobileToast("切换家庭 ✓", style: .success)
            await load()
        } catch {
            let message = apiMessage(error)
            env.showMobileToast(message.isEmpty ? "Failed" : message, style: .error)
        }
    }
}

private struct MeSwitch: View {
    let isOn: Bool
    let palette: ThemePalette

    var body: some View {
        // Web `el-switch size="small"`:轨道 min-width 30 / 高 16 / 圆角 8,
        // 圆点 12×12,左右各留 1pt;关闭色取 `--el-switch-off-color`(默认 `--el-border-color`)。
        ZStack(alignment: isOn ? .trailing : .leading) {
            RoundedRectangle(cornerRadius: 8, style: .continuous)
                .fill(isOn ? palette.brand : palette.border)
                .frame(width: 30, height: 16)
            Circle()
                .fill(Color.white)
                .frame(width: 12, height: 12)
                .padding(.horizontal, 1)
        }
        .frame(width: 30, height: 16)
        .animation(.easeOut(duration: 0.24), value: isOn)
    }
}

private struct MeRowPressedKey: EnvironmentKey {
    static let defaultValue = false
}

private extension EnvironmentValues {
    var meRowPressed: Bool {
        get { self[MeRowPressedKey.self] }
        set { self[MeRowPressedKey.self] = newValue }
    }
}

private struct MeRowButtonStyle: ButtonStyle {
    let isDark: Bool

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .environment(\.meRowPressed, configuration.isPressed)
            .background(
                configuration.isPressed
                    ? (isDark ? Color.white.opacity(0.04) : Color.black.opacity(0.03))
                    : Color.clear
            )
            .animation(.easeOut(duration: 0.18), value: configuration.isPressed)
    }
}
