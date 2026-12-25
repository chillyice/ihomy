import SwiftUI

/// 手机壳「我的」页(暖居 Web `MobileMePage.vue` 的原生复刻):
/// 家庭封面 + 资料卡 + 家庭切换 + 晨暮切换 + 功能入口 + 退出登录。
struct MobileMeView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var family: FamilyInfo?
    @State private var families: [FamilyMembership] = []
    @State private var showFamilySwitch = false
    @State private var switchingFamilyId: Int64?
    @State private var showLogoutConfirm = false
    @State private var errorText: String?

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(spacing: 0) {
                if let cover = family?.coverImage, !cover.isEmpty {
                    familyCover(cover)
                }

                headerCard(palette: palette)
                    .padding(.bottom, 16)

                if let errorText {
                    ErrorBanner(message: errorText)
                        .padding(.bottom, 12)
                }

                if families.count > 1 {
                    familySwitchSection(palette: palette)
                        .padding(.bottom, 12)
                }

                settingsSection(palette: palette)
                    .padding(.bottom, 12)

                featureSection(palette: palette)
                    .padding(.bottom, 12)

                logoutSection(palette: palette)
                    .padding(.bottom, 16)

                Text("V\(AppConfig.appVersion) (\(AppConfig.buildNumber))")
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textTertiary)
                    .padding(.bottom, 12)
            }
            .padding(.horizontal, 16)
            .padding(.top, 16)
            .padding(.bottom, 80)
        }
        .ihomyPageBackground(palette)
        .toolbar(.hidden, for: .navigationBar)
        .task { await load() }
        .refreshable { await load() }
        .confirmationDialog("确定退出登录？", isPresented: $showLogoutConfirm, titleVisibility: .visible) {
            Button("退出登录", role: .destructive) {
                Task { await env.signOut() }
            }
            Button("取消", role: .cancel) {}
        }
    }

    // MARK: - 家庭封面

    private func familyCover(_ path: String) -> some View {
        Color.clear
            .aspectRatio(16.0 / 9.0, contentMode: .fit)
            .overlay(RemoteImage(path: path, thumbnail: false))
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            .padding(.bottom, 12)
    }

    // MARK: - 资料卡

    private func headerCard(palette: ThemePalette) -> some View {
        let user = env.session.user
        return HStack(spacing: 14) {
            ZStack {
                Circle().fill(palette.brand.opacity(0.16))
                if let avatar = user?.avatar, !avatar.isEmpty {
                    RemoteImage(path: avatar, thumbnail: true)
                        .frame(width: 56, height: 56)
                        .clipShape(Circle())
                } else {
                    Text(String((user?.displayName ?? "家").prefix(1)))
                        .font(.system(size: 22, weight: .semibold))
                        .foregroundStyle(palette.brand)
                }
            }
            .frame(width: 56, height: 56)

            VStack(alignment: .leading, spacing: 3) {
                Text(user?.displayName ?? "家人")
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                Text(family?.name ?? "ihomy")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
            }
            Spacer(minLength: 0)
        }
        .padding(.vertical, 20)
        .padding(.horizontal, 16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    // MARK: - 家庭切换

    private func familySwitchSection(palette: ThemePalette) -> some View {
        VStack(spacing: 0) {
            Button {
                withAnimation(.easeInOut(duration: 0.2)) {
                    showFamilySwitch.toggle()
                }
            } label: {
                meRow(
                    icon: "arrow.left.arrow.right",
                    title: "切换家庭",
                    trailingIcon: showFamilySwitch ? "chevron.down" : "chevron.right",
                    palette: palette,
                    showsDivider: showFamilySwitch
                )
            }
            .buttonStyle(.plain)

            if showFamilySwitch {
                VStack(spacing: 0) {
                    ForEach(families) { item in
                        Button {
                            Task { await switchFamily(item) }
                        } label: {
                            HStack(spacing: 12) {
                                ZStack {
                                    RoundedRectangle(cornerRadius: 11, style: .continuous)
                                        .fill(palette.brand.opacity(0.12))
                                    if let cover = item.coverImage, !cover.isEmpty {
                                        RemoteImage(path: cover, thumbnail: true)
                                            .frame(width: 44, height: 44)
                                            .clipShape(RoundedRectangle(cornerRadius: 11, style: .continuous))
                                    } else {
                                        Text(String((item.name ?? "家").prefix(1)))
                                            .font(.system(size: 16, weight: .semibold))
                                            .foregroundStyle(palette.brand)
                                    }
                                }
                                .frame(width: 44, height: 44)
                                Text(item.name ?? "家庭")
                                    .font(.system(size: 15))
                                    .foregroundStyle(palette.text)
                                Spacer(minLength: 0)
                                if item.isCurrent == true {
                                    Image(systemName: "checkmark")
                                        .font(.system(size: 13, weight: .semibold))
                                        .foregroundStyle(palette.brand)
                                } else if switchingFamilyId == item.familyId {
                                    ProgressView().controlSize(.small)
                                }
                            }
                            .padding(.horizontal, 16)
                            .padding(.vertical, 10)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.bottom, 6)
            }
        }
        .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
    }

    // MARK: - 设置区

    private func settingsSection(palette: ThemePalette) -> some View {
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                rowIcon("moon.stars", palette: palette)
                Text(env.theme.mode == .dusk ? "暮夜" : "晨光")
                    .font(.system(size: 15))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 0)
                Toggle("", isOn: Binding(
                    get: { env.theme.mode == .dusk },
                    set: { env.theme.setMode($0 ? .dusk : .dawn) }
                ))
                .labelsHidden()
                .tint(palette.brand)
                .controlSize(.small)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
        }
        .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    // MARK: - 功能入口

    private func featureSection(palette: ThemePalette) -> some View {
        VStack(spacing: 0) {
            NavigationLink(value: NativeRoute.settings) {
                meRow(icon: "gearshape", title: "设置", trailingIcon: "chevron.right", palette: palette)
            }
            .buttonStyle(.plain)
            NavigationLink(value: NativeRoute.member) {
                meRow(icon: "person.2", title: "家庭成员", trailingIcon: "chevron.right", palette: palette)
            }
            .buttonStyle(.plain)
            NavigationLink(value: NativeRoute.profile) {
                meRow(icon: "person.crop.circle", title: "个人资料", trailingIcon: "chevron.right", palette: palette)
            }
            .buttonStyle(.plain)
            NavigationLink {
                MobileMoreGridView()
            } label: {
                meRow(icon: "square.grid.2x2", title: "全部功能", trailingIcon: "chevron.right", palette: palette)
            }
            .buttonStyle(.plain)
            NavigationLink(value: NativeRoute.notifications) {
                meRow(icon: "bell", title: "通知中心", trailingIcon: "chevron.right", palette: palette, showsDivider: false)
            }
            .buttonStyle(.plain)
        }
        .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    // MARK: - 退出登录

    private func logoutSection(palette: ThemePalette) -> some View {
        Button {
            showLogoutConfirm = true
        } label: {
            Text("退出登录")
                .font(.system(size: 15, weight: .medium))
                .foregroundStyle(Color(hex: 0xB04A3A))
                .frame(maxWidth: .infinity)
                .padding(.vertical, 14)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    // MARK: - 行

    private func rowIcon(_ name: String, palette: ThemePalette) -> some View {
        Image(systemName: name)
            .font(.system(size: 15, weight: .medium))
            .foregroundStyle(palette.brand)
            .frame(width: 22)
    }

    private func meRow(
        icon: String,
        title: String,
        trailingIcon: String?,
        palette: ThemePalette,
        showsDivider: Bool = true
    ) -> some View {
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                rowIcon(icon, palette: palette)
                Text(title)
                    .font(.system(size: 15))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 0)
                if let trailingIcon {
                    Image(systemName: trailingIcon)
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(palette.textTertiary)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 14)
            .contentShape(Rectangle())
            if showsDivider {
                Rectangle()
                    .fill(palette.line)
                    .frame(height: 1)
            }
        }
    }

    // MARK: - 数据

    private func load() async {
        errorText = nil
        async let familyTask: FamilyInfo? = try? await env.api.get("/family")
        async let familiesTask: [FamilyMembership]? = try? await env.api.get("/auth/families")
        let (familyResult, familiesResult) = await (familyTask, familiesTask)
        if let familyResult { family = familyResult }
        if let familiesResult { families = familiesResult }
        if familyResult == nil && familiesResult == nil {
            errorText = "资料加载失败，下拉重试"
        }
    }

    private func switchFamily(_ item: FamilyMembership) async {
        switchingFamilyId = item.familyId
        defer { switchingFamilyId = nil }
        do {
            let response: TokenResponse = try await env.api.post(
                "/auth/family/switch",
                body: FamilySwitchRequest(familyId: item.familyId, setDefault: true)
            )
            env.session.applySessionResponse(response)
            env.router.reset()
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
