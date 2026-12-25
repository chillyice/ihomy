import SwiftUI

/// 「我的」Tab 根页:账号资料、家庭管理、系统入口与设置。
struct MeView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var showLogoutConfirm = false

    var body: some View {
        let palette = env.theme.palette
        let user = env.session.user
        List {
            Section {
                NavigationLink(value: NativeRoute.profile) {
                    HStack(spacing: 14) {
                        ZStack {
                            Circle()
                                .fill(palette.brand.opacity(0.16))
                            if let avatar = user?.avatar, !avatar.isEmpty {
                                RemoteImage(path: avatar, thumbnail: true)
                                    .frame(width: 54, height: 54)
                                    .clipShape(Circle())
                            } else {
                                Text(String((user?.displayName ?? "家").prefix(1)))
                                    .font(.title3.weight(.semibold))
                                    .foregroundStyle(palette.brand)
                            }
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
                }
                .listRowBackground(palette.card)
            }

            Section("家庭") {
                NavigationLink(value: NativeRoute.family) {
                    entryRow(icon: "house", title: "家庭设置", palette: palette)
                }
                NavigationLink(value: NativeRoute.member) {
                    entryRow(icon: "person.2", title: "家庭成员", palette: palette)
                }
                NavigationLink(value: NativeRoute.familySwitch) {
                    entryRow(icon: "arrow.left.arrow.right", title: "我的家庭", palette: palette)
                }
            }
            .listRowBackground(palette.card)

            Section("消息") {
                NavigationLink(value: NativeRoute.notifications) {
                    entryRow(icon: "bell", title: "通知中心", palette: palette)
                }
                NavigationLink(value: NativeRoute.announcements) {
                    entryRow(icon: "megaphone", title: "家庭公告", palette: palette)
                }
                NavigationLink(value: NativeRoute.shareInbox) {
                    entryRow(icon: "tray.and.arrow.down", title: "分享收件箱", palette: palette)
                }
            }
            .listRowBackground(palette.card)

            Section("设置") {
                NavigationLink(value: NativeRoute.settings) {
                    entryRow(icon: "gearshape", title: "设置", palette: palette)
                }
                NavigationLink(value: NativeRoute.storeAccount) {
                    entryRow(icon: "hand.raised", title: "账号与数据", palette: palette)
                }
            }
            .listRowBackground(palette.card)

            Section {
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
                Task { await env.signOut() }
            }
            Button("取消", role: .cancel) {}
        }
    }

    private func entryRow(icon: String, title: String, palette: ThemePalette) -> some View {
        HStack(spacing: 12) {
            Image(systemName: icon)
                .font(.system(size: 15, weight: .medium))
                .foregroundStyle(palette.brand)
                .frame(width: 24)
            Text(title)
                .font(.subheadline)
                .foregroundStyle(palette.text)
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
