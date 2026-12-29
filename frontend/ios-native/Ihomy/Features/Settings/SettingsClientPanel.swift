import SwiftUI
import UIKit
import LocalAuthentication
import UserNotifications
import UniformTypeIdentifiers

/// 设置 → 手机客户端:更新、提醒、备份与安全、设备与诊断。
/// 有原生运行时的能力走真实读写;原生端未接入的项目明确禁用并标注限制。
struct SettingsClientPanel: View {
    @Environment(AppEnvironment.self) private var env

    @State private var updates = NativeUpdateCenter.shared
    @State private var diagnostics = ClientDiagnostics.shared
    @State private var exportDiagnostics = false
    @State private var clearDiagnostics = false
    @State private var report = DiagnosticsDocument()
    private var checkingUpdate: Bool { updates.phase == .checking }
    private var pendingUpdate: SettingsIosUpdate? { updates.update }
    @State private var promptUpdate: SettingsIosUpdate?

    @State private var schedules = LocalSchedules.shared
    @State private var deviceCalendar = DeviceCalendar.shared
    @State private var confirmExport = false
    @State private var unreadNotify = true
    @State private var dailyWeather = true
    @State private var dailyWeatherMinute = IhomyPrefs.defaultDailyWeatherMinute
    @State private var dailyWeatherBusy = false

    @State private var confirmBackup = false
    @State private var existingBackupKey = ""
    @State private var backup = PhotoBackupManager.shared
    @State private var bioAvailable = false
    @State private var vaultLock = false
    @State private var vaultChallenge: LAContext?
    @State private var vaultMessage: String?
    @Environment(\.scenePhase) private var scenePhase
    @State private var hapticsOn = true

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 16) {
            updateCard(palette: palette)
            gameCacheCard(palette: palette)
            if !env.session.isReview { remindersCard(palette: palette) }
            #if IHOMY_WATCH
            if !env.session.isReview && FamilyWatchLink.supported {
                WatchSettingsCard()
            }
            #endif
            backupCard(palette: palette)
            deviceCard(palette: palette)
        }
        .task { load() }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { refreshVaultStatus() }
            if phase == .background { cancelVaultChallenge() }
        }
        .onDisappear { cancelVaultChallenge() }
        .alert(
            "发现新版本 \(promptUpdate?.version ?? "")",
            isPresented: Binding(
                get: { promptUpdate != nil },
                set: { if !$0 { promptUpdate = nil } }
            )
        ) {
            Button("查看 GitHub 构建") {
                if let update = promptUpdate { openBuild(update) }
                promptUpdate = nil
            }
            Button("稍后", role: .cancel) {
                promptUpdate = nil
            }
        } message: {
            Text("GitHub 已完成新版原生构建。请在 TestFlight 或 App Store 确认能否安装，构建成功不代表已上架。")
        }
    }

    // MARK: - 应用与更新

    private var updateButtonText: String {
        if updates.phase == .found, pendingUpdate != nil { return "查看构建" }
        return "检查更新"
    }

    private var updateStatusText: String {
        switch updates.phase {
        case .idle:
            return "在 GitHub 上检查原生 iOS 构建。"
        case .checking:
            return "正在检查更新…"
        case .found:
            return "发现新版原生构建 \(pendingUpdate?.version ?? "")。"
        case .latest:
            return "暂未发现更新的原生构建。"
        case .error:
            return "检查更新失败，请稍后再试"
        }
    }

    @ViewBuilder
    private func updateCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "应用与更新") {
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .top, spacing: 12) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text("应用安装包")
                            .font(.system(size: 14.5, weight: .medium))
                            .foregroundStyle(palette.text)
                        Text("客户端版本 \(AppConfig.appVersion) · 构建号 \(AppConfig.buildNumber)")
                            .font(.system(size: 12.5))
                            .foregroundStyle(palette.textSecondary)
                        Text(updateStatusText)
                            .font(.system(size: 12.5))
                            .foregroundStyle(palette.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                            .padding(.top, 2)
                    }
                    Spacer(minLength: 8)
                    Button {
                        onUpdateButton()
                    } label: {
                        Group {
                            if checkingUpdate {
                                ProgressView()
                                    .controlSize(.small)
                                    .tint(palette.brandText)
                                    .frame(width: 64)
                            } else {
                                Text(updateButtonText)
                            }
                        }
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                    .disabled(checkingUpdate)
                    .opacity(checkingUpdate ? 0.75 : 1)
                }

                divider(palette)

                toggleRow(
                    title: "启动时自动检查",
                    desc: "登录后，在 Wi-Fi 下每天最多自动检查一次。发现新构建后提醒你，不自动下载。",
                    isOn: Binding(get: { updates.enabled }, set: { updates.enabled = $0 }),
                    palette: palette
                ) { enabled in
                    if enabled { updates.checkIfDue(in: env) }
                }
            }
        }
    }

    private func onUpdateButton() {
        if updates.phase == .found, let update = pendingUpdate {
            promptUpdate = update
            return
        }
        Task { await updates.check(in: env) }
    }

    private func openBuild(_ update: SettingsIosUpdate) {
        UIApplication.shared.open(update.url)
    }

    // MARK: - 游戏缓存

    @ViewBuilder
    private func gameCacheCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "游戏缓存") {
            VStack(alignment: .leading, spacing: 6) {
                Text("游戏资源会按需加载。关闭游戏页面后临时网页缓存自动释放。")
                    .font(.system(size: 12.5))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    // MARK: - 提醒

    @ViewBuilder
    private func remindersCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "提醒") {
            VStack(alignment: .leading, spacing: 10) {
                Toggle("日程通知", isOn: Binding(
                    get: { schedules.notificationsEnabled },
                    set: { enabled in
                        Task { await schedules.setNotifications(enabled, session: env.session) }
                    }
                ))
                if !schedules.status.isEmpty { SettingsTipText(text: schedules.status) }
                if schedules.notificationsEnabled {
                    Button("立即同步日程") {
                        Task { await schedules.activate(session: env.session) }
                    }
                    .disabled(schedules.syncing)
                }
                divider(palette)
                toggleRow(
                    title: "后台消息提醒",
                    desc: "由系统在合适的时机后台检查一次消息与新通知；重要提醒建议同时打开「导出到系统日历」。23:00–06:00 不打扰。",
                    isOn: $unreadNotify,
                    palette: palette
                ) { value in
                    handleUnreadChange(value)
                }

                divider(palette)

                dailyWeatherRow(palette: palette)

                divider(palette)

                calendarExportRow(palette: palette)
                if !env.session.isReview && env.session.isLoggedIn {
                    divider(palette)
                    ReminderExport()
                        .id("\(env.session.familyScopeKey):\(env.session.sessionGeneration)")
                }

                divider(palette)

                Toggle("在日程里显示手机日历", isOn: Binding(
                    get: { deviceCalendar.showDevice },
                    set: { enabled in
                        let scope = env.session.familyScopeKey
                        Task { await deviceCalendar.setDisplay(enabled, scope: scope) }
                    }
                ))
                divider(palette)

                VStack(alignment: .leading, spacing: 3) {
                    Text("通知设置")
                        .font(.system(size: 14.5, weight: .medium))
                        .foregroundStyle(palette.text)
                    Text("这三类通知可以分别开关，互不影响。")
                        .font(.system(size: 12.5))
                        .foregroundStyle(palette.textSecondary)
                    Text("提醒 · 家庭动态 · 每日天气")
                        .font(.system(size: 12.5))
                        .foregroundStyle(palette.textSecondary)
                        .padding(.top, 3)
                    Button {
                        env.openSystemSettings()
                    } label: {
                        Text("打开系统通知设置")
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    .padding(.top, 7)
                }
            }
        }
    }

    @ViewBuilder
    private func dailyWeatherRow(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            HStack(alignment: .top, spacing: 12) {
                VStack(alignment: .leading, spacing: 3) {
                    Text("每日天气")
                        .font(.system(size: 14.5, weight: .medium))
                        .foregroundStyle(palette.text)
                    Text("每天在设定时间推送当天天气和一句出行建议，不弹横幅也不响铃。")
                        .font(.system(size: 12.5))
                        .foregroundStyle(palette.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 8)
                Toggle("", isOn: Binding(
                    get: { dailyWeather },
                    set: { value in
                        dailyWeather = value
                        handleDailyWeatherChange(value)
                    }
                ))
                .labelsHidden()
                .tint(palette.brand)
                .accessibilityLabel("每日天气")
            }

            HStack(spacing: 10) {
                IhomyMenu("天气推送时间") {
                    ForEach(Array(stride(from: 0, to: 1440, by: 30)), id: \.self) { minute in
                        IhomyMenuButton {
                            setDailyWeatherMinute(minute)
                        } label: {
                            if minute == dailyWeatherMinute {
                                Label(minuteText(minute), systemImage: "checkmark")
                            } else {
                                Text(minuteText(minute))
                            }
                        }
                    }
                } label: {
                    HStack(spacing: 6) {
                        Text(minuteText(dailyWeatherMinute))
                            .font(.system(size: 13))
                        Image(systemName: "chevron.down")
                            .font(.system(size: 9, weight: .semibold))
                    }
                    .foregroundStyle(dailyWeather ? palette.text : palette.textTertiary)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 8)
                    .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 9, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
                }
                .disabled(!dailyWeather)
                .opacity(dailyWeather ? 1 : 0.5)

                Button {
                    Task { await previewDailyWeather() }
                } label: {
                    Text("发一条预览")
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                .disabled(!dailyWeather || dailyWeatherBusy)
                .opacity((!dailyWeather || dailyWeatherBusy) ? 0.5 : 1)
            }
            .padding(.top, 7)
        }
    }

    @ViewBuilder
    private func calendarExportRow(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("导出到系统日历")
                .font(.system(size: 14.5, weight: .medium))
                .foregroundStyle(palette.text)
            if !deviceCalendar.status.isEmpty { SettingsTipText(text: deviceCalendar.status) }
            HStack(spacing: 10) {
                Button(deviceCalendar.exportEnabled ? "立即更新" : "导出未来 90 天") {
                    confirmExport = true
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                .disabled(schedules.syncing)
                Button("清空已导出") { deviceCalendar.clear() }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            }
            .alert("同步到系统日历", isPresented: $confirmExport) {
                Button("取消", role: .cancel) {}
                Button("开始同步") { Task { await deviceCalendar.beginExport(session: env.session) } }
            } message: {
                Text("优先使用本地日历，设备没有本地来源时使用系统默认日历账户。系统日历可能经该账户同步到其他设备，并与应用同时提醒。")
            }
        }
    }

    private func handleUnreadChange(_ value: Bool) {
        IhomyPrefs.unreadNotifyEnabled = value
        if !value {
            IhomyNotify.cancelUnread()
            return
        }
        Task {
            let granted = await env.requestNotificationPermission()
            if !granted {
                env.showMobileToast("通知权限未开启，后台提醒不会显示：请到系统设置里允许 ihomy 发送通知。", style: .warning)
            }
            BackgroundRefresh.schedule()
        }
    }

    private func handleDailyWeatherChange(_ value: Bool) {
        IhomyPrefs.dailyWeatherEnabled = value
        if !value {
            IhomyNotify.cancelDailyWeather()
            return
        }
        let current = weatherCheck()
        Task {
            guard current() else { return }
            let granted = await env.requestNotificationPermission()
            guard current() else { return }
            if !granted {
                env.showMobileToast("系统还没允许 ihomy 发通知，请先在系统设置里打开通知权限", style: .warning)
                return
            }
            await scheduleDailyWeatherIfPossible(current: current)
        }
    }

    private func setDailyWeatherMinute(_ minute: Int) {
        guard dailyWeather else { return }
        dailyWeatherMinute = minute
        IhomyPrefs.dailyWeatherMinute = minute
        let current = weatherCheck()
        Task { await scheduleDailyWeatherIfPossible(current: current) }
    }

    private func weatherCheck() -> @MainActor () -> Bool {
        let session = env.session
        let generation = session.sessionGeneration
        let scope = session.familyScopeKey
        let minute = IhomyPrefs.dailyWeatherMinute
        return {
            !Task.isCancelled && !session.isReview && session.isLoggedIn && session.accountGate.phase == .ready &&
            session.sessionGeneration == generation && session.familyScopeKey == scope && LocalSchedules.activeScope == scope &&
            IhomyPrefs.dailyWeatherEnabled && IhomyPrefs.dailyWeatherMinute == minute
        }
    }

    private func weatherToken() async -> String {
        if let token = await env.session.validAccessToken() { return token }
        return env.session.familyScopeKey == IhomyPrefs.scope ? IhomyPrefs.token : ""
    }

    private func scheduleDailyWeatherIfPossible(current: @MainActor () -> Bool) async {
        guard current() else { return }
        let token = await weatherToken()
        guard current(), !token.isEmpty, let snapshot = try? await IhomyWeather.fetch(token: token),
              current() else { return }
        IhomyNotify.scheduleDailyWeather(
            title: IhomyWeather.title(snapshot),
            body: IhomyWeather.body(snapshot),
            iconCode: snapshot.iconDay, scope: env.session.familyScopeKey
        )
    }

    private func previewDailyWeather() async {
        guard dailyWeather, !dailyWeatherBusy else { return }
        dailyWeatherBusy = true
        defer { dailyWeatherBusy = false }

        let current = weatherCheck()
        guard current() else { return }
        let allowed = await IhomyNotify.ensureAuthorization()
        guard current() else { return }
        if !allowed {
            env.showMobileToast("系统还没允许 ihomy 发通知，请先在系统设置里打开通知权限", style: .warning)
            return
        }
        let token = await weatherToken()
        guard current() else { return }
        guard !token.isEmpty else {
            env.showMobileToast("操作没有成功，请稍后再试", style: .error)
            return
        }
        do {
            let snapshot = try await IhomyWeather.fetch(token: token)
            guard current() else { return }
            guard let snapshot else {
                env.showMobileToast("操作没有成功，请稍后再试", style: .error)
                return
            }
            IhomyNotify.previewWeather(
                title: IhomyWeather.title(snapshot),
                body: IhomyWeather.body(snapshot),
                iconCode: snapshot.iconDay, scope: env.session.familyScopeKey
            )
            env.showMobileToast("预览已发出，稍后看通知栏", style: .success)
        } catch {
            guard current() else { return }
            if (error as NSError).domain == NSURLErrorDomain {
                env.showMobileToast("当前没有网络，等联网后再试", style: .warning)
            } else {
                env.showMobileToast("操作没有成功，请稍后再试", style: .error)
            }
        }
    }

    private func minuteText(_ minute: Int) -> String {
        String(format: "%02d:%02d", minute / 60, minute % 60)
    }

    // MARK: - 备份与安全

    @ViewBuilder
    private func backupCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "备份与安全") {
            VStack(alignment: .leading, spacing: 10) {
                Toggle("相册自动备份", isOn: Binding(
                    get: { backup.queue.enabled && backup.scope == env.session.familyScopeKey },
                    set: { enabled in
                        if enabled && backup.queue.deviceKey.isEmpty {
                            existingBackupKey = ""
                            confirmBackup = true
                        } else {
                            Task { await backup.setEnabled(enabled, session: env.session) }
                        }
                    }
                ))
                .disabled(backup.scope != env.session.familyScopeKey)
                .task(id: env.session.familyScopeKey) {
                    await backup.activate(session: env.session)
                }
                .alert("开启相册自动备份", isPresented: $confirmBackup) {
                    TextField("旧备份标识（可选）", text: $existingBackupKey)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    Button("取消", role: .cancel) {}
                    Button(existingBackupKey.isEmpty ? "创建备份相册" : "沿用原标识") {
                        Task {
                            await backup.setEnabled(true, session: env.session, existingKey: existingBackupKey)
                        }
                    }
                } message: {
                    Text("将近 90 天内授权的照片备份到当前家庭。旧版用户可填写原设备的 android: 标识。留空会新建「手机备份」，同名相册不会合并。")
                }
                if backup.queue.enabled && backup.scope == env.session.familyScopeKey {
                    Toggle("仅通过 Wi-Fi 上传", isOn: Binding(
                        get: { backup.queue.wifiOnly },
                        set: { backup.updatePolicy(wifiOnly: $0, chargingOnly: backup.queue.chargingOnly) }
                    ))
                    Toggle("仅在充电时开始", isOn: Binding(
                        get: { backup.queue.chargingOnly },
                        set: { backup.updatePolicy(wifiOnly: backup.queue.wifiOnly, chargingOnly: $0) }
                    ))
                    let batch = backup.queue
                    let total = batch.completed.count + batch.pending.count + batch.transfers.count + batch.failures.count
                    if total > 0 {
                        ProgressView(value: Double(batch.completed.count), total: Double(total))
                    }
                    SettingsTipText(text: "完成 \(batch.completed.count) 张（含去重 \(batch.skipped) 张） · 等待 \(batch.pending.count) 张 · 上传中 \(batch.transfers.count) 张 · 失败 \(batch.failures.count) 张")
                    PhotoTransferDetails(backup: backup)
                    if backup.limited {
                        SettingsTipText(text: "已授权部分照片，可在系统设置中调整。")
                    }
                    Button(batch.failures.isEmpty ? "立即备份" : "重试失败照片") {
                        backup.scan(retry: true)
                    }
                    .disabled(backup.scanning || batch.suspended == true)
                }
                if !backup.status.isEmpty && backup.scope == env.session.familyScopeKey {
                    SettingsTipText(text: backup.status)
                }

                divider(palette)

                toggleRow(
                    title: "保险箱生物识别",
                    tag: bioAvailable ? "本机可用" : "暂不可用",
                    tagTint: bioAvailable ? palette.leafInk : palette.textSecondary,
                    desc: "进入保险箱前验证指纹或面容，5 分钟内不再重复。更改开关也需要验证。",
                    meta: vaultMessage ?? (!bioAvailable && vaultLock ? "保护仍然开启。请先在系统设置中恢复生物识别。" : nil),
                    isOn: Binding(get: { vaultLock }, set: { _ in }),
                    disabled: !bioAvailable || vaultChallenge != nil,
                    palette: palette
                ) { value in
                    configureVault(value)
                }

                divider(palette)

                toggleRow(
                    title: "应用锁",
                    desc: "启动或离开 5 分钟后，使用面容、指纹或设备密码解锁。",
                    meta: env.appLock.message,
                    isOn: Binding(get: { env.appLock.enabled }, set: { _ in }),
                    disabled: env.appLock.authenticating,
                    palette: palette
                ) { enabled in
                    Task { await env.appLock.configure(enabled) }
                }

                if env.session.isLoggedIn && !env.session.isReview {
                    ForEach(PrivateSection.allCases, id: \.self) { section in
                        divider(palette)
                        toggleRow(
                            title: "\(section.title)保护",
                            desc: "在本机为当前账号新打开此页面时验证身份。使用面容、指纹或设备密码。",
                            isOn: Binding(get: { env.appLock.protectedSections.contains(section) }, set: { _ in }),
                            disabled: env.appLock.authenticating,
                            palette: palette
                        ) { value in
                            Task { await env.appLock.configurePage(section, enabled: value, session: env.session) }
                        }
                    }
                    SettingsTipText(text: "页面保护不涵盖其他入口的摘要、通知和小组件。如需离开 5 分钟后重新验证，请同时开启应用锁。")
                }
            }
        }
    }

    // MARK: - 设备与诊断

    @ViewBuilder
    private func deviceCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "设备与诊断") {
            VStack(alignment: .leading, spacing: 10) {
                toggleRow(
                    title: "触觉反馈",
                    desc: "勾选、长按、保存成功时轻轻震一下。",
                    meta: "开关保存在本机；切换时会立即给一次轻反馈。",
                    isOn: $hapticsOn,
                    palette: palette
                ) { value in
                    SettingsLocalStore.setString(value ? "1" : "0", key: "ihomy:haptics:v1")
                    if value {
                        let generator = UIImpactFeedbackGenerator(style: .light)
                        generator.prepare()
                        generator.impactOccurred()
                    }
                }

                divider(palette)

                VStack(alignment: .leading, spacing: 5) {
                    HStack(spacing: 8) {
                        Text("诊断信息")
                            .font(.system(size: 14.5, weight: .medium))
                            .foregroundStyle(palette.text)
                        tagView("本机累计 \(diagnostics.total) 次", tint: palette.textSecondary, palette: palette)
                    }
                    Text("导出版本、iOS 版本、后台刷新状态与网络、同步、备份等错误分类计数。不含账号、内容、凭证、网址、崩溃堆栈或网页报错。")
                        .font(.system(size: 12.5))
                        .foregroundStyle(palette.textSecondary)
                    HStack(spacing: 10) {
                        Button("导出诊断信息") {
                            report = DiagnosticsDocument(diagnostics.report())
                            exportDiagnostics = true
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        .fileExporter(isPresented: $exportDiagnostics, document: report, contentType: .plainText,
                                      defaultFilename: "ihomy-diagnostics.txt") { result in
                            report = DiagnosticsDocument()
                            if case .failure = result {
                                env.showMobileToast("未能导出诊断文件。", style: .warning)
                            }
                        }
                        Button("清空计数") { clearDiagnostics = true }
                            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                            .disabled(diagnostics.total == 0)
                            .confirmationDialog("清空本机错误计数？", isPresented: $clearDiagnostics, titleVisibility: .visible) {
                                Button("清空", role: .destructive) { diagnostics.clear() }
                                Button("取消", role: .cancel) {}
                            }
                    }
                    .padding(.top, 7)
                }
            }
        }
    }

    // MARK: - 通用行

    private func divider(_ palette: ThemePalette) -> some View {
        Rectangle()
            .fill(palette.border.opacity(0.6))
            .frame(height: 1)
    }

    private func tagView(_ text: String, tint: Color, palette: ThemePalette) -> some View {
        Text(text)
            .font(.system(size: 11, weight: .semibold))
            .foregroundStyle(tint)
            .padding(.horizontal, 7)
            .padding(.vertical, 2)
            .background(tint.opacity(0.12), in: Capsule())
            .lineLimit(1)
    }

    private func toggleRow(
        title: String,
        tag: String? = nil,
        tagTint: Color? = nil,
        desc: String,
        meta: String? = nil,
        isOn: Binding<Bool>,
        disabled: Bool = false,
        palette: ThemePalette,
        onChange: @escaping (Bool) -> Void
    ) -> some View {
        HStack(alignment: .top, spacing: 12) {
            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 8) {
                    Text(title)
                        .font(.system(size: 14.5, weight: .medium))
                        .foregroundStyle(palette.text)
                        .fixedSize(horizontal: false, vertical: true)
                    if let tag {
                        tagView(tag, tint: tagTint ?? palette.textSecondary, palette: palette)
                    }
                }
                Text(desc)
                    .font(.system(size: 12.5))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                if let meta, !meta.isEmpty {
                    Text(meta)
                        .font(.system(size: 12.5))
                        .foregroundStyle(palette.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.top, 3)
                }
            }
            Spacer(minLength: 8)
            Toggle("", isOn: Binding(
                get: { isOn.wrappedValue },
                set: { value in
                    isOn.wrappedValue = value
                    onChange(value)
                }
            ))
            .labelsHidden()
            .tint(palette.brand)
            .disabled(disabled)
            .opacity(disabled ? 0.55 : 1)
            .accessibilityLabel(title)
        }
    }

    // MARK: - 初始状态

    private func load() {
        unreadNotify = IhomyPrefs.unreadNotifyEnabled
        dailyWeather = IhomyPrefs.dailyWeatherEnabled
        dailyWeatherMinute = IhomyPrefs.dailyWeatherMinute
        hapticsOn = SettingsLocalStore.string("ihomy:haptics:v1") != "0"
        refreshVaultStatus()
    }

    private func refreshVaultStatus() {
        vaultLock = VaultBiometric.isLockEnabled
        let context = LAContext()
        bioAvailable = context.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: nil)
            && context.biometryType != .none
    }

    private func cancelVaultChallenge() {
        VaultBiometric.cancel(vaultChallenge)
        vaultChallenge = nil
    }

    private func configureVault(_ value: Bool) {
        guard vaultChallenge == nil, value != VaultBiometric.isLockEnabled else { return }
        let context = LAContext()
        let scope = env.session.familyScopeKey
        vaultChallenge = context
        vaultMessage = nil
        Task { @MainActor in
            let verified = await VaultBiometric.verify(context: context)
            guard vaultChallenge === context else { return }
            defer {
                vaultChallenge = nil
                refreshVaultStatus()
            }
            guard scope == env.session.familyScopeKey, env.session.isLoggedIn else { return }
            guard verified else {
                vaultMessage = "未通过验证，已保留原设置。"
                return
            }
            UserDefaults.standard.removeObject(forKey: VaultBiometric.untilKey)
            UserDefaults.standard.set(value ? "1" : "0", forKey: VaultBiometric.enabledKey)
        }
    }
}

struct SettingsIosUpdate: Identifiable, Equatable {
    let version: String
    let url: URL
    var id: String { "\(version)-\(url.absoluteString)" }
}

private enum SettingsClientUpdateError: Error {
    case unavailable
}

/// 匿名检查原生构建。旧壳的 ios-ipa.yml 和当前 SwiftUI 是两条独立的发布流程。
enum SettingsClientUpdateChecker {
    static let repo = "chillyice/ihomy"
    private static let workflowPath = ".github/workflows/ios-native-testflight.yml"
    struct Candidate {
        let sha: String
        let url: URL
    }

    static func findUpdate(currentVersion: String, wifiOnly: Bool) async throws -> SettingsIosUpdate? {
        let runs = try await github("actions/workflows/ios-native-testflight.yml/runs?branch=main&event=workflow_dispatch&status=success&per_page=5",
                                    wifiOnly: wifiOnly)
        guard let candidate = try trustedRun(runs) else { return nil }
        // 该工作流在构建前校验 MARKETING_VERSION 和仓库 VERSION，按构建提交读取，避免误报主分支未构建的版本。
        let data = try await github("contents/VERSION?ref=\(candidate.sha)", wifiOnly: wifiOnly)
        return try newerBuild(currentVersion: currentVersion, candidate: candidate, data: data)
    }

    static func trustedRun(_ data: Data) throws -> Candidate? {
        struct Runs: Decodable { let workflow_runs: [SettingsIosRun] }
        let response = try JSONDecoder().decode(Runs.self, from: data)
        let paths = [workflowPath, workflowPath + "@main", workflowPath + "@refs/heads/main"]
        for run in response.workflow_runs {
            guard let id = run.id, id > 0, run.headBranch == "main",
                  run.repository?.fullName == repo, run.headRepository?.fullName == repo,
                  run.event == "workflow_dispatch", run.status == "completed", run.conclusion == "success",
                  let path = run.path, paths.contains(path), let sha = run.headSha,
                  sha.range(of: #"^[a-f0-9]{40}\z"#, options: .regularExpression) != nil,
                  let url = URL(string: "https://github.com/\(repo)/actions/runs/\(id)") else { continue }
            return Candidate(sha: sha, url: url)
        }
        return nil
    }

    static func newerBuild(currentVersion: String, candidate: Candidate, data: Data) throws -> SettingsIosUpdate? {
        struct VersionFile: Decodable { let content: String; let encoding: String }
        let file = try JSONDecoder().decode(VersionFile.self, from: data)
        guard file.encoding == "base64", file.content.count < 100,
              let bytes = Data(base64Encoded: file.content.trimmingCharacters(in: .whitespacesAndNewlines)),
              let value = String(data: bytes, encoding: .utf8), let version = normalize(value),
              let installed = normalize(currentVersion), let comparison = compareVersion(version, installed) else {
            throw SettingsClientUpdateError.unavailable
        }
        return comparison > 0 ? SettingsIosUpdate(version: version, url: candidate.url) : nil
    }

    private static func normalize(_ raw: String) -> String? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        if trimmed.lowercased().hasPrefix("v") { return trimmed }
        return "V\(trimmed)"
    }

    private static func parseVersion(_ value: String) -> (major: Int, minor: Int)? {
        let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
        guard trimmed.lowercased().hasPrefix("v") else { return nil }
        let body = String(trimmed.dropFirst())
        let parts = body.split(separator: ".", omittingEmptySubsequences: false)
        guard parts.count == 2,
              parts.allSatisfy({ !$0.isEmpty && $0.allSatisfy(\.isNumber) }),
              let major = Int(parts[0]), let minor = Int(parts[1]) else { return nil }
        return (major, minor)
    }

    private static func compareVersion(_ left: String, _ right: String) -> Int? {
        guard let a = parseVersion(left), let b = parseVersion(right) else { return nil }
        if a.major != b.major { return a.major < b.major ? -1 : 1 }
        if a.minor != b.minor { return a.minor < b.minor ? -1 : 1 }
        return 0
    }

    private static func github(_ path: String, wifiOnly: Bool) async throws -> Data {
        guard let url = URL(string: "https://api.github.com/repos/\(repo)/\(path)") else {
            throw SettingsClientUpdateError.unavailable
        }
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 10
        config.timeoutIntervalForResource = 10
        config.allowsCellularAccess = !wifiOnly
        config.waitsForConnectivity = false
        config.urlCredentialStorage = nil
        config.httpShouldSetCookies = false
        config.httpCookieStorage = nil
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        let session = URLSession(configuration: config)
        defer { session.finishTasksAndInvalidate() }
        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.timeoutInterval = 10
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.setValue("ihomy-ios", forHTTPHeaderField: "User-Agent")
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse, http.url == url,
              (200..<300).contains(http.statusCode) else {
            throw SettingsClientUpdateError.unavailable
        }
        return data
    }
}

private struct SettingsIosRun: Decodable {
    let id: Int64?
    let headSha: String?
    let headBranch: String?
    let repository: SettingsIosRepoRef?
    let headRepository: SettingsIosRepoRef?
    let event: String?
    let status: String?
    let conclusion: String?
    let path: String?

    enum CodingKeys: String, CodingKey {
        case id
        case headSha = "head_sha"
        case headBranch = "head_branch"
        case repository
        case headRepository = "head_repository"
        case event
        case status
        case conclusion
        case path
    }
}

private struct SettingsIosRepoRef: Decodable {
    let fullName: String?

    enum CodingKeys: String, CodingKey {
        case fullName = "full_name"
    }
}
