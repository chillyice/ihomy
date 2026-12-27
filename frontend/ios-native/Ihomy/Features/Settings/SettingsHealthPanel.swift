import SwiftUI
import UniformTypeIdentifiers

struct HealthRejectedDetail: Decodable {
    let index: Int?
    let metric: String?
    let reason: String?
}

/// 设置页需要 ingest 结果中的 at / rejectedDetail,而公共 `HealthIngestResult` 仅含四项计数,
/// 故此处使用 Settings 专用扩展模型,避免与 Features/Health/HealthModels.swift 重名。
struct SettingsHealthIngestResult: Decodable {
    let accepted: Int?
    let duplicated: Int?
    let rejected: Int?
    let skipped: Int?
    let at: String?
    let rejectedDetail: [HealthRejectedDetail]?
}

struct HealthTokenListResponse: Decodable {
    let tokens: [HealthTokenItem]?
    let lastResult: SettingsHealthIngestResult?
}

struct HealthTokenCreateRequest: Encodable {
    let name: String?
}

struct HealthConsentInfo: Decodable {
    let reproductive: Bool?
}

struct HealthClearResult: Decodable {
    let samples: Int?
    let sleeps: Int?
}

/// `/health/view-log` 设置页返回结构(匿名/范围/访问时间),与公共 HealthViewLogItem 字段不同,使用 Settings 前缀。
struct SettingsHealthViewLogItem: Decodable {
    let viewerName: String?
    let viewerId: Int64?
    let anonymous: Bool?
    let scope: String?
    let metric: String?
    let createdAt: String?
}

private struct HealthEmptyBody: Encodable {}

/// 健康数据设置:连接说明、上报令牌、隐私同意、来源清除、访问记录与 CSV 导出。
struct SettingsHealthPanel: View {
    @Environment(AppEnvironment.self) private var env

    @State private var tokens: [HealthTokenItem] = []
    @State private var lastResult: SettingsHealthIngestResult?
    @State private var loading = false
    @State private var creating = false
    @State private var savingConsent = false
    @State private var clearing = false
    @State private var loadingViewLog = false
    @State private var exporting = false
    @State private var showHealthImport = false
    @State private var tokenName = ""
    @State private var plainToken = ""
    @State private var reproductive = false
    @State private var clearSource = "SHORTCUT"
    @State private var viewLogs: [SettingsHealthViewLogItem] = []
    @State private var viewLogLoaded = false
    @State private var errorText: String?
    @State private var infoMessage: String?
    @State private var exportURL: URL?
    @State private var pendingRevoke: HealthTokenItem?
    @State private var pendingClear = false
    @State private var pendingConsentOffClear = false
    @State private var pendingConsentOff = false

    private var endpoint: String {
        AppConfig.apiBaseURL.appendingPathComponent("health/ingest").absoluteString
    }

    var body: some View {
        let palette = env.theme.palette
        LazyVStack(alignment: .leading, spacing: 14) {
            if let errorText {
                ErrorBanner(message: errorText) { Task { await loadAll() } }
            }
            if let infoMessage, !infoMessage.isEmpty {
                SettingsInfoBanner(text: infoMessage)
            }
            connectCard(palette: palette)
            syncCard(palette: palette)
            importCard(palette: palette)
            exportCard(palette: palette)
            privacyCard(palette: palette)
        }
        .task { await loadAll() }
        .refreshable { await loadAll() }
        .sheet(isPresented: $showHealthImport, onDismiss: {
            if env.session.isLoggedIn { Task { await loadAll() } }
        }) {
            NavigationStack {
                WebModuleView(path: HealthImportPage.path, title: "导入健康数据")
            }
            .interactiveDismissDisabled()
        }
        .onChange(of: env.session.sessionGeneration) { _, _ in showHealthImport = false }
        .onChange(of: env.session.familyScopeKey) { _, _ in showHealthImport = false }
        .confirmationDialog("吊销令牌「\(pendingRevoke?.name ?? "")」？吊销后使用该令牌的上报会立即失败。", isPresented: Binding(get: { pendingRevoke != nil }, set: { if !$0 { pendingRevoke = nil } }), titleVisibility: .visible) {
            Button("吊销", role: .destructive) {
                if let token = pendingRevoke { Task { await revoke(token) } }
            }
            Button("取消", role: .cancel) {}
        }
        .confirmationDialog("确认清除该来源的全部健康数据？此操作不可撤销。", isPresented: $pendingClear, titleVisibility: .visible) {
            Button("清除", role: .destructive) { Task { await clearData() } }
            Button("取消", role: .cancel) {}
        }
        .confirmationDialog("关闭生殖健康采集时,是否一并清除已采集的生殖健康数据？", isPresented: $pendingConsentOff, titleVisibility: .visible) {
            Button("关闭并清除", role: .destructive) { Task { await saveConsent(reproductive: false, clearData: true) } }
            Button("仅关闭,保留历史") { Task { await saveConsent(reproductive: false, clearData: false) } }
            Button("取消", role: .cancel) {}
        }
    }

    // MARK: - 连接

    private func connectCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "连接健康数据") {
            Text("连接「Apple 健康」")
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(palette.text)
            SettingsTipText(text: "此版本未开启 Apple 健康直连。可在下方导入导出包，或给快捷指令配置上报令牌。")
            if let url = AppConfig.webURL("/shortcuts/ihomy-health.shortcut") {
                Link(destination: url) {
                    Label("获取健康上报快捷指令", systemImage: "square.and.arrow.down")
                        .font(.footnote.weight(.semibold))
                        .frame(minHeight: 44)
                        .foregroundStyle(palette.brand)
                }
            }
            if let last = lastResult?.at, !last.isEmpty {
                Text("最近上报:\(IhomyFormat.dateTime(last))")
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)
            } else {
                Text("还没有上报记录")
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)
            }
        }
    }

    // MARK: - 同步令牌

    private func syncCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "同步") {
            HStack(spacing: 8) {
                Text("上传地址")
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)
                Text(endpoint)
                    .font(.system(size: 11, design: .monospaced))
                    .foregroundStyle(palette.textSecondary)
                    .textSelection(.enabled)
                    .lineLimit(2)
                    .truncationMode(.middle)
                Spacer(minLength: 0)
                SettingsInlineButton(title: "复制", icon: "doc.on.doc") {
                    if SettingsPasteboard.copy(endpoint) { infoMessage = "上传地址已复制" }
                }
            }
            HStack(spacing: 8) {
                TextField("设备名称,例如「我的手环」", text: $tokenName)
                    .font(.subheadline)
                    .foregroundStyle(palette.text)
                    .ihomyField(palette: palette)
                SettingsActionButton(title: "生成上报令牌", busy: creating, disabled: creating) {
                    Task { await createToken() }
                }
                .frame(width: 130)
                SettingsInlineButton(title: "刷新", icon: "arrow.clockwise") {
                    Task { await loadTokens() }
                }
            }
            if !plainToken.isEmpty {
                VStack(alignment: .leading, spacing: 6) {
                    Text("令牌已生成,请立刻复制保存(只显示这一次)")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(palette.green)
                    Text(plainToken)
                        .font(.system(size: 12, design: .monospaced))
                        .foregroundStyle(palette.text)
                        .textSelection(.enabled)
                        .fixedSize(horizontal: false, vertical: true)
                    SettingsInlineButton(title: "复制令牌", icon: "doc.on.doc") {
                        if SettingsPasteboard.copySecret(plainToken) { infoMessage = "令牌已复制" }
                    }
                }
                .padding(11)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(palette.green.opacity(0.1), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(palette.green.opacity(0.3), lineWidth: 1))
            }
            if loading && tokens.isEmpty {
                LoadingBlock()
            } else if tokens.isEmpty {
                EmptyStateView(icon: "key", title: "还没有上报令牌", message: "生成后可在快捷指令或健康 App 中使用。")
            } else {
                VStack(alignment: .leading, spacing: 8) {
                    ForEach(tokens) { token in
                        VStack(alignment: .leading, spacing: 5) {
                            HStack(spacing: 8) {
                                Text(token.name?.isEmpty == false ? (token.name ?? "令牌") : "令牌")
                                    .font(.system(size: 13, weight: .semibold))
                                    .foregroundStyle(palette.text)
                                if let prefix = token.tokenPrefix, !prefix.isEmpty {
                                    Text("\(prefix)…")
                                        .font(.system(size: 11, design: .monospaced))
                                        .foregroundStyle(palette.textTertiary)
                                }
                                Spacer(minLength: 6)
                                SettingsInlineButton(title: "吊销", icon: "trash", destructive: true) {
                                    pendingRevoke = token
                                }
                            }
                            HStack(spacing: 12) {
                                Text("最近使用:\(token.lastUsedAt?.isEmpty == false ? IhomyFormat.dateTime(token.lastUsedAt) : "未使用")")
                                Text("最近上报:\(token.lastIngestAt?.isEmpty == false ? IhomyFormat.dateTime(token.lastIngestAt) : "未使用")")
                            }
                            .font(.system(size: 11))
                            .foregroundStyle(palette.textTertiary)
                            Rectangle().fill(palette.line).frame(height: 1)
                        }
                    }
                }
            }
            if let result = lastResult {
                VStack(alignment: .leading, spacing: 6) {
                    Text("最近结果")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(palette.textSecondary)
                    HStack(spacing: 6) {
                        TagChip(text: "受理 \(result.accepted ?? 0)", tint: palette.green)
                        TagChip(text: "重复 \(result.duplicated ?? 0)", tint: palette.textSecondary)
                        TagChip(text: "拒绝 \(result.rejected ?? 0)", tint: palette.warning)
                        TagChip(text: "跳过 \(result.skipped ?? 0)", tint: palette.textSecondary)
                    }
                    if let at = result.at, !at.isEmpty {
                        Text(IhomyFormat.dateTime(at))
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    }
                    ForEach(Array((result.rejectedDetail ?? []).prefix(5).enumerated()), id: \.offset) { _, detail in
                        Text("第 \((detail.index ?? 0) + 1) 条 \(detail.metric ?? "")：\(detail.reason ?? "")")
                            .font(.caption)
                            .foregroundStyle(palette.warning)
                    }
                }
            }
        }
    }

    // MARK: - 导入 / 导出

    private func importCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "导入") {
            Text("Apple 健康导出包导入")
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(palette.text)
            SettingsTipText(text: "从「健康」导出所有健康数据并保存到「文件」。选择 ZIP 或 XML，在本机预览记录数量和日期范围，确认后再导入。")
            SettingsActionButton(title: "选择导出包", busy: false) {
                showHealthImport = true
            }
            .accessibilityIdentifier("settings.health.import")
        }
    }

    private func exportCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "导出") {
            SettingsTipText(text: "把最近 90 天的睡眠、分期与样本导成一份 CSV。")
            SettingsActionButton(title: "导出 CSV(近 90 天)", busy: exporting) {
                Task { await exportCSV() }
            }
            if let exportURL {
                ShareLink(item: exportURL) {
                    Label("保存 / 分享 CSV", systemImage: "square.and.arrow.up")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.brand)
                }
            }
        }
    }

    // MARK: - 隐私

    private func privacyCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "隐私与数据") {
            SettingsToggleCard(
                title: "采集生殖健康类指标",
                hint: "关闭时可选择一并清除已采集的生殖健康数据。",
                isOn: Binding(get: { reproductive }, set: { value in handleConsentToggle(value) })
            )
            Rectangle().fill(palette.line).frame(height: 1)
            VStack(alignment: .leading, spacing: 8) {
                Text("清除某来源的数据")
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(palette.text)
                HStack(spacing: 8) {
                    Menu {
                        ForEach(["SHORTCUT", "HEALTH_CONNECT", "IOS_NATIVE"], id: \.self) { source in
                            Button(sourceLabel(source)) { clearSource = source }
                        }
                    } label: {
                        HStack(spacing: 4) {
                            Text(sourceLabel(clearSource))
                            Image(systemName: "chevron.down").font(.caption2)
                        }
                        .font(.footnote.weight(.medium))
                        .foregroundStyle(palette.text)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 8)
                        .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    }
                    Spacer()
                    SettingsInlineButton(title: "清除", icon: "trash", destructive: true) {
                        pendingClear = true
                    }
                    .disabled(clearing)
                }
            }
            Rectangle().fill(palette.line).frame(height: 1)
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Text("分享链接的访问记录")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(palette.text)
                    Spacer()
                    SettingsInlineButton(title: "查看记录", icon: "eye") {
                        Task { await loadViewLog() }
                    }
                    .disabled(loadingViewLog)
                }
                if loadingViewLog {
                    ProgressView().controlSize(.small)
                } else if viewLogLoaded {
                    if viewLogs.isEmpty {
                        SettingsTipText(text: "近 30 天没有分享链接访问记录。")
                    } else {
                        ForEach(Array(viewLogs.enumerated()), id: \.offset) { _, row in
                            HStack(alignment: .top, spacing: 8) {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(row.anonymous == true ? "匿名访客" : (row.viewerName?.isEmpty == false ? (row.viewerName ?? "") : "用户 #\(row.viewerId ?? 0)"))
                                        .font(.system(size: 12, weight: .medium))
                                        .foregroundStyle(palette.text)
                                    Text(scopeLabel(row))
                                        .font(.system(size: 11))
                                        .foregroundStyle(palette.textTertiary)
                                }
                                Spacer()
                                Text(IhomyFormat.dateTime(row.createdAt))
                                    .font(.system(size: 11))
                                    .foregroundStyle(palette.textTertiary)
                            }
                            Rectangle().fill(palette.line).frame(height: 1)
                        }
                    }
                }
            }
        }
    }

    // MARK: - 操作

    private func loadAll() async {
        errorText = nil
        await loadTokens()
        if let consent: HealthConsentInfo = try? await env.api.get("/health/consent") {
            reproductive = consent.reproductive ?? false
        }
    }

    private func loadTokens() async {
        loading = true
        defer { loading = false }
        do {
            let data: HealthTokenListResponse = try await env.api.get("/health/token")
            tokens = data.tokens ?? []
            lastResult = data.lastResult
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func createToken() async {
        creating = true
        errorText = nil
        defer { creating = false }
        do {
            let name = tokenName.trimmingCharacters(in: .whitespacesAndNewlines)
            let data: HealthTokenCreated = try await env.api.post("/health/token", body: HealthTokenCreateRequest(name: name.isEmpty ? nil : String(name.prefix(50))))
            plainToken = data.token ?? ""
            tokenName = ""
            infoMessage = "上报令牌已生成"
            await loadTokens()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func revoke(_ token: HealthTokenItem) async {
        pendingRevoke = nil
        errorText = nil
        do {
            try await env.api.deleteVoid("/health/token/\(token.id)")
            if !plainToken.isEmpty, let prefix = token.tokenPrefix, !prefix.isEmpty, plainToken.hasPrefix(prefix) {
                plainToken = ""
            }
            infoMessage = "令牌已吊销"
            await loadTokens()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func handleConsentToggle(_ value: Bool) {
        if value {
            Task { await saveConsent(reproductive: true, clearData: false) }
        } else {
            pendingConsentOff = true
        }
    }

    private func saveConsent(reproductive newValue: Bool, clearData: Bool) async {
        savingConsent = true
        errorText = nil
        defer { savingConsent = false }
        do {
            try await env.api.putVoid("/health/consent", body: HealthConsentRequest(reproductive: newValue, clearData: clearData))
            reproductive = newValue
            infoMessage = clearData ? "已关闭采集并清除历史数据" : "隐私同意已保存"
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func clearData() async {
        clearing = true
        errorText = nil
        defer { clearing = false }
        do {
            let data: HealthClearResult = try await env.api.delete("/health/data", query: [URLQueryItem(name: "source", value: clearSource)])
            let count = (data.samples ?? 0) + (data.sleeps ?? 0)
            infoMessage = "已清除 \(count) 条记录"
            await loadTokens()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func loadViewLog() async {
        loadingViewLog = true
        errorText = nil
        defer { loadingViewLog = false }
        do {
            let data: [SettingsHealthViewLogItem] = try await env.api.get("/health/view-log", query: [URLQueryItem(name: "days", value: "30")])
            viewLogs = data
            viewLogLoaded = true
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func exportCSV() async {
        exporting = true
        errorText = nil
        defer { exporting = false }
        let today = Date()
        let from = IhomyFormat.iso(offsetDays: -89, from: today)
        let to = IhomyFormat.iso(offsetDays: 0, from: today)
        do {
            let data = try await SettingsRawClient.data(
                env: env,
                path: "/health/export",
                query: [URLQueryItem(name: "from", value: from), URLQueryItem(name: "to", value: to)]
            )
            let url = FileManager.default.temporaryDirectory.appendingPathComponent("health-\(from)_\(to).csv")
            try data.write(to: url, options: .atomic)
            exportURL = url
            infoMessage = "已导出 \(from) 至 \(to) 的数据"
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func sourceLabel(_ source: String) -> String {
        switch source {
        case "SHORTCUT": return "快捷指令"
        case "HEALTH_CONNECT": return "健康连接"
        case "IOS_NATIVE": return "Apple 健康"
        default: return source
        }
    }

    private func scopeLabel(_ row: SettingsHealthViewLogItem) -> String {
        let base: String
        switch row.scope {
        case "SHARE": base = "健康分享"
        case "OVERVIEW": base = "健康概况"
        case "SLEEP": base = "睡眠"
        case "METRIC": base = "指标"
        case "EXPORT": base = "导出"
        default: base = row.scope ?? "查看"
        }
        if let metric = row.metric, !metric.isEmpty { return "\(base) · \(metric)" }
        return base
    }
}
