import SwiftUI
import UIKit
import LocalAuthentication
import UserNotifications

/// 设置 → 手机客户端:更新、提醒、备份与安全、设备与诊断。
/// 有原生运行时的能力走真实读写;原生端未接入的项目明确禁用并标注限制。
struct SettingsClientPanel: View {
    @Environment(AppEnvironment.self) private var env

    @State private var wifiAutoUpdate = SettingsLocalStore.string("ihomy:ios:checkUpdates") != "0"
    @State private var checkingUpdate = false
    @State private var updatePhase: SettingsClientUpdatePhase = .idle
    @State private var pendingUpdate: SettingsIosUpdate?
    @State private var promptUpdate: SettingsIosUpdate?

    @State private var unreadNotify = true
    @State private var dailyWeather = true
    @State private var dailyWeatherMinute = IhomyPrefs.defaultDailyWeatherMinute
    @State private var dailyWeatherBusy = false

    @State private var bioAvailable = false
    @State private var vaultLock = false
    @State private var hapticsOn = true

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 16) {
            updateCard(palette: palette)
            gameCacheCard(palette: palette)
            remindersCard(palette: palette)
            backupCard(palette: palette)
            deviceCard(palette: palette)
        }
        .task { load() }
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
            Text("在电脑上登录 GitHub，下载构建页的 Artifacts 压缩包。解压后用原 Apple 账户和应用标识签名并覆盖安装。")
        }
    }

    // MARK: - 应用与更新

    private var updateButtonText: String {
        if updatePhase == .found, pendingUpdate != nil { return "下载更新" }
        return "检查更新"
    }

    private var updateStatusText: String {
        switch updatePhase {
        case .idle:
            return "检查 GitHub 上的新版 IPA。在电脑上用原 Apple 账户签名并覆盖安装。"
        case .checking:
            return "正在检查更新…"
        case .found:
            if let pendingUpdate { return "发现新版 IPA \(pendingUpdate.version)，点击查看。" }
            return "检查 GitHub 上的新版 IPA。在电脑上用原 Apple 账户签名并覆盖安装。"
        case .latest:
            return "当前已是最新版本。"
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
                        Text("客户端版本 \(AppConfig.appVersion) · 页面版本 \(AppConfig.appVersion)")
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
                    title: "Wi-Fi 自动下载更新",
                    desc: "连着 Wi-Fi 时自动检查新版，发现后提醒你。",
                    isOn: $wifiAutoUpdate,
                    palette: palette
                ) { value in
                    SettingsLocalStore.setString(value ? "1" : "0", key: "ihomy:ios:checkUpdates")
                }
                SettingsTipText(text: "原生端尚未接入启动时自动检查；这个开关会保存在本机。")
            }
        }
    }

    private func onUpdateButton() {
        if updatePhase == .found, let update = pendingUpdate {
            promptUpdate = update
            return
        }
        Task { await checkForUpdate() }
    }

    private func checkForUpdate() async {
        guard !checkingUpdate else { return }
        checkingUpdate = true
        updatePhase = .checking
        SettingsLocalStore.setString("\(Int(Date().timeIntervalSince1970 * 1000))", key: "ihomy:ios:lastUpdateCheck")
        do {
            let found = try await SettingsClientUpdateChecker.findUpdate(currentVersion: AppConfig.appVersion)
            checkingUpdate = false
            if let found {
                pendingUpdate = found
                updatePhase = .found
            } else {
                pendingUpdate = nil
                updatePhase = .latest
                env.showMobileToast("目前没有可下载的新版 IPA", style: .normal)
            }
        } catch {
            checkingUpdate = false
            pendingUpdate = nil
            updatePhase = .error
            env.showMobileToast("检查更新失败，请稍后再试", style: .warning)
        }
    }

    private func openBuild(_ update: SettingsIosUpdate) {
        UIApplication.shared.open(update.url)
        pendingUpdate = nil
        updatePhase = .idle
    }

    // MARK: - 游戏缓存

    @ViewBuilder
    private func gameCacheCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "游戏缓存") {
            VStack(alignment: .leading, spacing: 6) {
                Text("本机暂无游戏缓存。玩游戏时会按需下载资源。")
                    .font(.system(size: 12.5))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                SettingsTipText(text: "原生端暂未接入游戏资源缓存目录，无法查看或清理缓存。")
            }
        }
    }

    // MARK: - 提醒

    @ViewBuilder
    private func remindersCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "提醒") {
            VStack(alignment: .leading, spacing: 10) {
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

                divider(palette)

                toggleRow(
                    title: "在日程里显示手机日历",
                    desc: "日程页一并显示手机日历里的事项，只读。",
                    meta: "原生端暂未接入系统日历读取。",
                    isOn: Binding(get: { false }, set: { _ in }),
                    disabled: true,
                    palette: palette
                ) { _ in }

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
                Menu {
                    ForEach(Array(stride(from: 0, to: 1440, by: 30)), id: \.self) { minute in
                        Button {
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
        VStack(alignment: .leading, spacing: 5) {
            HStack(spacing: 8) {
                Text("导出到系统日历")
                    .font(.system(size: 14.5, weight: .medium))
                    .foregroundStyle(palette.text)
                tagView("不可用", tint: palette.textSecondary, palette: palette)
            }
            Text("写进手机系统日历，应用被清掉也能准点响。")
                .font(.system(size: 12.5))
                .foregroundStyle(palette.textSecondary)
            Text("原生端暂未接入系统日历，无法导出或清空提醒。")
                .font(.system(size: 12.5))
                .foregroundStyle(palette.textSecondary)
                .padding(.top, 3)
            HStack(spacing: 10) {
                Button {
                } label: {
                    Text("导出未来 90 天")
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                .disabled(true)
                .opacity(0.5)

                Button {
                } label: {
                    Text("清空已导出")
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                .disabled(true)
                .opacity(0.5)
            }
            .padding(.top, 7)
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
        Task {
            let granted = await env.requestNotificationPermission()
            if !granted {
                env.showMobileToast("系统还没允许 ihomy 发通知，请先在系统设置里打开通知权限", style: .warning)
            }
            await scheduleDailyWeatherIfPossible()
        }
    }

    private func setDailyWeatherMinute(_ minute: Int) {
        guard dailyWeather else { return }
        dailyWeatherMinute = minute
        IhomyPrefs.dailyWeatherMinute = minute
        Task { await scheduleDailyWeatherIfPossible() }
    }

    private func scheduleDailyWeatherIfPossible() async {
        guard dailyWeather else {
            IhomyNotify.cancelDailyWeather()
            return
        }
        let token = await env.session.validAccessToken() ?? IhomyPrefs.token
        guard !token.isEmpty, let snapshot = try? await IhomyWeather.fetch(token: token) else { return }
        IhomyNotify.scheduleDailyWeather(
            title: IhomyWeather.title(snapshot),
            body: IhomyWeather.body(snapshot),
            iconCode: snapshot.iconDay
        )
    }

    private func previewDailyWeather() async {
        guard dailyWeather, !dailyWeatherBusy else { return }
        dailyWeatherBusy = true
        defer { dailyWeatherBusy = false }

        let allowed = await IhomyNotify.ensureAuthorization()
        if !allowed {
            env.showMobileToast("系统还没允许 ihomy 发通知，请先在系统设置里打开通知权限", style: .warning)
            return
        }
        let token = await env.session.validAccessToken() ?? IhomyPrefs.token
        guard !token.isEmpty else {
            env.showMobileToast("操作没有成功，请稍后再试", style: .error)
            return
        }
        do {
            guard let snapshot = try await IhomyWeather.fetch(token: token) else {
                env.showMobileToast("操作没有成功，请稍后再试", style: .error)
                return
            }
            IhomyNotify.previewWeather(
                title: IhomyWeather.title(snapshot),
                body: IhomyWeather.body(snapshot),
                iconCode: snapshot.iconDay
            )
            env.showMobileToast("预览已发出，稍后看通知栏", style: .success)
        } catch {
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
                toggleRow(
                    title: "相册自动备份",
                    tag: "不可用",
                    tagTint: palette.textSecondary,
                    desc: "手机里的新照片自动存进家庭相册「手机备份」，只备份最近 90 天。",
                    meta: "系统只允许访问部分照片时，只备份这些照片。",
                    isOn: Binding(get: { false }, set: { _ in }),
                    disabled: true,
                    palette: palette
                ) { _ in }
                SettingsTipText(text: "原生端尚未实现相册自动备份。")

                divider(palette)

                toggleRow(
                    title: "保险箱指纹解锁",
                    tag: bioAvailable ? "本机可用" : "本机不可用",
                    tagTint: bioAvailable ? palette.leafInk : palette.textSecondary,
                    desc: "进入保险箱前验证指纹或人脸，5 分钟内不再重复。",
                    isOn: $vaultLock,
                    disabled: !bioAvailable,
                    palette: palette
                ) { value in
                    UserDefaults.standard.set(value ? "1" : "0", forKey: VaultBiometric.enabledKey)
                    if !value {
                        UserDefaults.standard.removeObject(forKey: VaultBiometric.untilKey)
                    }
                }

                divider(palette)

                toggleRow(
                    title: "应用锁",
                    tag: bioAvailable ? "本机可用" : "本机不可用",
                    tagTint: bioAvailable ? palette.leafInk : palette.textSecondary,
                    desc: "离开 5 分钟后回来先验证指纹或人脸。",
                    meta: "原生端尚未实现应用锁。",
                    isOn: Binding(get: { false }, set: { _ in }),
                    disabled: true,
                    palette: palette
                ) { _ in }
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
                        tagView("不可用", tint: palette.textSecondary, palette: palette)
                    }
                    Text("崩溃与页面报错只留在本机，可导出后发给开发者。")
                        .font(.system(size: 12.5))
                        .foregroundStyle(palette.textSecondary)
                    Text("原生端暂未接入崩溃与页面错误记录，无法导出或清空诊断信息。")
                        .font(.system(size: 12.5))
                        .foregroundStyle(palette.textSecondary)
                        .padding(.top, 3)
                    HStack(spacing: 10) {
                        Button {
                        } label: {
                            Text("导出诊断信息")
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        .disabled(true)
                        .opacity(0.5)

                        Button {
                        } label: {
                            Text("清空")
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        .disabled(true)
                        .opacity(0.5)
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
        vaultLock = VaultBiometric.isLockEnabled

        let context = LAContext()
        var error: NSError?
        let canEvaluate = context.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: &error)
            && context.biometryType != .none
        bioAvailable = canEvaluate
        if !canEvaluate, VaultBiometric.isLockEnabled {
            UserDefaults.standard.set("0", forKey: VaultBiometric.enabledKey)
            UserDefaults.standard.removeObject(forKey: VaultBiometric.untilKey)
            vaultLock = false
        }
    }
}

private enum SettingsClientUpdatePhase: Equatable {
    case idle
    case checking
    case found
    case latest
    case error
}

struct SettingsIosUpdate: Identifiable, Equatable {
    let version: String
    let url: URL
    var id: String { "\(version)-\(url.absoluteString)" }
}

private enum SettingsClientUpdateError: Error {
    case unavailable
}

/// 对应 Web `utils/appUpdate.js` + `native/iosUpdate.js` 的公开 GitHub Actions 检查。
/// 匿名请求、不携带登录态,只认仓库自身 push 成功的 iOS 构建并打开构建页,不信任下载直链。
enum SettingsClientUpdateChecker {
    static let repo = "chillyice/ihomy"
    static let workflowPath = ".github/workflows/ios-ipa.yml"
    static let allowedBranches: Set<String> = ["main", "codex/ios-ipa"]

    static func findUpdate(currentVersion: String, now: Date = Date()) async throws -> SettingsIosUpdate? {
        let installed = normalize(currentVersion)
        guard let installedVersion = installed, parseVersion(installedVersion) != nil else {
            return nil
        }
        let data = try await github("artifacts?per_page=30")
        let response: SettingsIosArtifactsResponse
        do {
            response = try JSONDecoder().decode(SettingsIosArtifactsResponse.self, from: data)
        } catch {
            throw SettingsClientUpdateError.unavailable
        }
        let candidates = candidates(from: response.artifacts, installed: installedVersion, now: now)
        for candidate in candidates.prefix(3) {
            guard let refId = candidate.ref.id else { continue }
            let runData = try await github("runs/\(refId)")
            guard let run = try? JSONDecoder().decode(SettingsIosRun.self, from: runData),
                  let url = buildURL(candidate: candidate, run: run) else { continue }
            return SettingsIosUpdate(version: candidate.version, url: url)
        }
        return nil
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

    private struct SettingsIosCandidate {
        let version: String
        let number: Int
        let ref: SettingsIosWorkflowRun
    }

    private static func candidates(
        from artifacts: [SettingsIosArtifact],
        installed: String,
        now: Date
    ) -> [SettingsIosCandidate] {
        guard let regex = try? NSRegularExpression(pattern: "^ihomy-ios-(V\\d{1,4}\\.\\d{1,4})-([1-9]\\d*)-(?:resign|unsigned)$") else {
            return []
        }
        var out: [SettingsIosCandidate] = []
        for artifact in artifacts {
            guard let name = artifact.name else { continue }
            let ns = name as NSString
            guard let match = regex.firstMatch(in: name, range: NSRange(location: 0, length: ns.length)),
                  match.numberOfRanges == 3,
                  let versionRange = Range(match.range(at: 1), in: name),
                  let numberRange = Range(match.range(at: 2), in: name),
                  let number = Int(name[numberRange]) else { continue }
            let version = String(name[versionRange])
            guard let compared = compareVersion(version, installed), compared == 1 else { continue }
            guard artifact.expired == false,
                  let expiresRaw = artifact.expiresAt,
                  let expires = ISO8601DateFormatter().date(from: expiresRaw),
                  expires > now else { continue }
            guard let ref = artifact.workflowRun,
                  let refId = ref.id, refId > 0,
                  let branch = ref.headBranch,
                  allowedBranches.contains(branch),
                  let repositoryId = ref.repositoryId,
                  let headRepositoryId = ref.headRepositoryId,
                  repositoryId == headRepositoryId,
                  repositoryId > 0,
                  let headSha = ref.headSha,
                  headSha.range(of: "^[a-f0-9]{40}$", options: .regularExpression) != nil else { continue }
            out.append(SettingsIosCandidate(version: version, number: number, ref: ref))
        }
        return out.sorted { left, right in
            let compared = compareVersion(left.version, right.version) ?? 0
            if compared != 0 { return compared > 0 }
            return left.number > right.number
        }
    }

    private static func buildURL(candidate: SettingsIosCandidate, run: SettingsIosRun) -> URL? {
        let ref = candidate.ref
        guard let refId = ref.id,
              run.id == refId,
              run.runNumber == candidate.number,
              let headSha = ref.headSha, run.headSha == headSha,
              let branch = ref.headBranch, run.headBranch == branch,
              run.repository?.fullName == repo,
              run.headRepository?.fullName == repo,
              run.event == "push",
              run.status == "completed",
              run.conclusion == "success",
              let path = run.path else {
            return nil
        }
        let allowedPaths = [workflowPath, workflowPath + "@" + branch, workflowPath + "@refs/heads/" + branch]
        guard allowedPaths.contains(path) else { return nil }
        return URL(string: "https://github.com/\(repo)/actions/runs/\(refId)")
    }

    private static func github(_ path: String) async throws -> Data {
        guard let url = URL(string: "https://api.github.com/repos/\(repo)/actions/\(path)") else {
            throw SettingsClientUpdateError.unavailable
        }
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 10
        config.timeoutIntervalForResource = 10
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
        guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
            throw SettingsClientUpdateError.unavailable
        }
        return data
    }
}

private struct SettingsIosArtifactsResponse: Decodable {
    let artifacts: [SettingsIosArtifact]
}

private struct SettingsIosArtifact: Decodable {
    let name: String?
    let expired: Bool?
    let expiresAt: String?
    let workflowRun: SettingsIosWorkflowRun?

    enum CodingKeys: String, CodingKey {
        case name
        case expired
        case expiresAt = "expires_at"
        case workflowRun = "workflow_run"
    }
}

private struct SettingsIosWorkflowRun: Decodable {
    let id: Int64?
    let repositoryId: Int64?
    let headRepositoryId: Int64?
    let headBranch: String?
    let headSha: String?

    enum CodingKeys: String, CodingKey {
        case id
        case repositoryId = "repository_id"
        case headRepositoryId = "head_repository_id"
        case headBranch = "head_branch"
        case headSha = "head_sha"
    }
}

private struct SettingsIosRun: Decodable {
    let id: Int64?
    let runNumber: Int?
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
        case runNumber = "run_number"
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
