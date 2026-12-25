import SwiftUI
import UIKit
import UserNotifications

/// 设置:家庭与账号、通知、外观、隐私与数据、应用信息。
struct SettingsView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var permissionGranted = false
    @State private var unreadNotify = IhomyPrefs.unreadNotifyEnabled
    @State private var dailyWeather = IhomyPrefs.dailyWeatherEnabled
    @State private var weatherTime = Date.fromClock(String(format: "%02d:%02d", IhomyPrefs.dailyWeatherMinute / 60, IhomyPrefs.dailyWeatherMinute % 60))
    @State private var showLogoutConfirm = false
    @State private var infoMessage: String?

    var body: some View {
        let palette = env.theme.palette
        let themeStore = env.theme
        List {
            Section("家庭") {
                NavigationLink(value: NativeRoute.family) {
                    settingsRow(icon: "house", title: "家庭设置", palette: palette)
                }
                NavigationLink(value: NativeRoute.member) {
                    settingsRow(icon: "person.2", title: "家庭成员", palette: palette)
                }
                NavigationLink(value: NativeRoute.familySwitch) {
                    settingsRow(icon: "arrow.left.arrow.right", title: "我的家庭", palette: palette)
                }
            }
            .listRowBackground(palette.card)

            Section("通知") {
                Button {
                    Task { await toggleSystemNotification() }
                } label: {
                    HStack {
                        settingsRow(icon: "bell.badge", title: "系统通知权限", palette: palette)
                        Spacer()
                        Text(permissionGranted ? "已开启" : "去开启")
                            .font(.footnote)
                            .foregroundStyle(permissionGranted ? palette.green : palette.brand)
                    }
                }
                .buttonStyle(.plain)
                .listRowBackground(palette.card)

                Toggle(isOn: Binding(get: { unreadNotify }, set: { value in
                    unreadNotify = value
                    IhomyPrefs.unreadNotifyEnabled = value
                    BackgroundRefresh.schedule()
                })) {
                    settingsRow(icon: "envelope.badge", title: "未读消息提醒", palette: palette)
                }
                .tint(palette.brand)
                .listRowBackground(palette.card)

                Toggle(isOn: Binding(get: { dailyWeather }, set: { value in
                    dailyWeather = value
                    IhomyPrefs.dailyWeatherEnabled = value
                    if !value { IhomyNotify.cancelDailyWeather() }
                    BackgroundRefresh.schedule()
                })) {
                    settingsRow(icon: "sun.max", title: "每日天气通知", palette: palette)
                }
                .tint(palette.brand)
                .listRowBackground(palette.card)

                if dailyWeather {
                    DatePicker("天气通知时间", selection: $weatherTime, displayedComponents: .hourAndMinute)
                        .onChange(of: weatherTime) { _, newValue in
                            let components = Calendar.current.dateComponents([.hour, .minute], from: newValue)
                            IhomyPrefs.dailyWeatherMinute = (components.hour ?? 7) * 60 + (components.minute ?? 30)
                            BackgroundRefresh.schedule()
                        }
                        .listRowBackground(palette.card)
                }
            }

            Section("外观") {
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

            Section("隐私与数据") {
                NavigationLink(value: NativeRoute.storeAccount) {
                    settingsRow(icon: "hand.raised", title: "账号与数据(注销 / 导出 / 协议)", palette: palette)
                }
            }
            .listRowBackground(palette.card)

            Section("应用") {
                HStack {
                    Text("版本")
                        .font(.subheadline)
                    Spacer()
                    Text("V\(AppConfig.appVersion) (\(AppConfig.buildNumber))")
                        .font(.footnote)
                        .foregroundStyle(palette.textSecondary)
                }
                .listRowBackground(palette.card)

                if let token = UserDefaults.standard.string(forKey: "ihomy.push.deviceToken"), !token.isEmpty {
                    Button {
                        UIPasteboard.general.string = token
                        infoMessage = "推送设备令牌已复制"
                    } label: {
                        HStack {
                            Text("推送设备令牌")
                                .font(.subheadline)
                            Spacer()
                            Text("已登记 · 点击复制")
                                .font(.footnote)
                                .foregroundStyle(palette.brand)
                        }
                    }
                    .buttonStyle(.plain)
                    .listRowBackground(palette.card)
                }

                NavigationLink(value: NativeRoute.ops) {
                    settingsRow(icon: "wrench.and.screwdriver", title: "运维(运维身份可见)", palette: palette)
                }
                .listRowBackground(palette.card)
            }

            Section {
                Button(role: .destructive) {
                    showLogoutConfirm = true
                } label: {
                    Text("退出登录")
                }
                .listRowBackground(palette.card)
            }
        }
        .scrollContentBackground(.hidden)
        .background(palette.background.ignoresSafeArea())
        .navigationTitle("设置")
        .navigationBarTitleDisplayMode(.inline)
        .task { await refreshPermission() }
        .alert("提示", isPresented: Binding(get: { infoMessage != nil }, set: { if !$0 { infoMessage = nil } })) {
            Button("好", role: .cancel) {}
        } message: {
            Text(infoMessage ?? "")
        }
        .confirmationDialog("确定退出登录？", isPresented: $showLogoutConfirm, titleVisibility: .visible) {
            Button("退出登录", role: .destructive) {
                Task { await env.signOut() }
            }
            Button("取消", role: .cancel) {}
        }
    }

    private func settingsRow(icon: String, title: String, palette: ThemePalette) -> some View {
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

    private func refreshPermission() async {
        let settings = await UNUserNotificationCenter.current().notificationSettings()
        permissionGranted = settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional
    }

    private func toggleSystemNotification() async {
        if permissionGranted {
            env.openSystemSettings()
            return
        }
        let granted = await env.requestNotificationPermission()
        permissionGranted = granted
        if !granted {
            infoMessage = "未获得系统通知权限,可在系统设置中开启"
        }
    }
}
