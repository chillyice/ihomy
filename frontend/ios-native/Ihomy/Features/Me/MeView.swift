import SwiftUI

struct MeView: View {
    @Environment(AppEnvironment.self) private var env
    @State private var showLogoutConfirm = false

    var body: some View {
        let palette = env.theme.palette
        let themeStore = env.theme
        let session = env.session
        let user = env.session.user

        NavigationStack {
            List {
                Section {
                    HStack(spacing: 14) {
                        ZStack {
                            Circle()
                                .fill(palette.brand.opacity(0.16))
                            Text(String((user?.displayName ?? "家").prefix(1)))
                                .font(.title3.weight(.semibold))
                                .foregroundStyle(palette.brand)
                        }
                        .frame(width: 54, height: 54)
                        VStack(alignment: .leading, spacing: 4) {
                            Text(user?.displayName ?? "家人")
                                .font(.headline)
                                .foregroundStyle(palette.text)
                            Text(profileSubtitle(user))
                                .font(.footnote)
                                .foregroundStyle(palette.textSecondary)
                        }
                    }
                    .padding(.vertical, 4)
                    .listRowBackground(palette.card)
                }

                Section("主题") {
                    Picker("主题", selection: Binding(get: { themeStore.theme }, set: { themeStore.setTheme($0) })) {
                        ForEach(IhomyThemeID.allCases) { id in
                            Text(id.title).tag(id)
                        }
                    }
                    .pickerStyle(.segmented)
                    .listRowBackground(palette.card)

                    Picker("晨暮", selection: Binding(get: { themeStore.mode }, set: { themeStore.setMode($0) })) {
                        Text("晨").tag(IhomyMode.dawn)
                        Text("暮").tag(IhomyMode.dusk)
                    }
                    .pickerStyle(.segmented)
                    .listRowBackground(palette.card)

                    Toggle("按时间自动切换晨暮", isOn: Binding(get: { themeStore.autoMode }, set: { themeStore.setAutoMode($0) }))
                        .tint(palette.brand)
                        .listRowBackground(palette.card)
                }

                Section("账号") {
                    Button(role: .destructive) {
                        showLogoutConfirm = true
                    } label: {
                        Text("退出登录")
                    }
                    .listRowBackground(palette.card)
                }

                Section {
                    HStack {
                        Text("版本")
                        Spacer()
                        Text("V\(AppConfig.appVersion) (\(AppConfig.buildNumber))")
                            .foregroundStyle(palette.textSecondary)
                    }
                    .listRowBackground(palette.card)
                }
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("我的")
            .confirmationDialog("确定退出登录？", isPresented: $showLogoutConfirm, titleVisibility: .visible) {
                Button("退出登录", role: .destructive) {
                    Task { await session.logout() }
                }
                Button("取消", role: .cancel) {}
            }
        }
    }

    private func profileSubtitle(_ user: AuthUser?) -> String {
        guard let user else { return "未登录" }
        var parts = [user.roleDisplayName]
        if user.isOps == true { parts.append("运维") }
        if let username = user.username, !username.isEmpty { parts.append("@\(username)") }
        return parts.joined(separator: " · ")
    }
}
