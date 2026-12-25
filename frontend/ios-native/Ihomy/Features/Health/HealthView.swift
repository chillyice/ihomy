import SwiftUI
import UIKit

struct HealthSummaryDay: Decodable, Identifiable {
    let date: String
    let sleepMin: Int?
    let deepMin: Int?
    let stageLevel: String?
    let sleepSource: String?
    let steps: Double?
    let distance: Double?
    let activeEnergy: Double?
    let exerciseMin: Double?
    let restingHr: Double?

    var id: String { date }
}

struct HealthLatestValue: Decodable {
    let value: Double?
    let unit: String?
    let startTime: String?
    let source: String?
}

struct HealthSummary: Decodable {
    let hasData: Bool?
    let days: Int?
    let items: [HealthSummaryDay]?
    /// 后端未采集某指标时该键值为 null,用双层可选才能正常解码。
    let latest: [String: HealthLatestValue?]?
}

struct HealthSleepItem: Decodable, Identifiable {
    let id: Int64
    let sleepDate: String?
    let totalMin: Int?
    let deepMin: Int?
    let lightMin: Int?
    let remMin: Int?
    let awakeMin: Int?
    let startTime: String?
    let endTime: String?
    let source: String?

    var durationText: String {
        let total = totalMin ?? 0
        return "\(total / 60) 小时 \(total % 60) 分"
    }
}

struct HealthSleepResponse: Decodable {
    let from: String?
    let to: String?
    let items: [HealthSleepItem]?
}

struct HealthShareItem: Decodable, Identifiable {
    let id: Int64
    let token: String?
    let path: String?
    let cards: [String]?
    let includeSensitive: Bool?
    let anchorDate: String?
    let createdAt: String?
    let expireAt: String?
    let remainingDays: Int?
    let viewCount: Int?
}

struct HealthShareRequest: Encodable {
    var cards: [String]?
    var includeSensitive: Bool?
    var date: String?
}

struct HealthConsent: Decodable {
    let reproductive: Bool?
}

struct HealthConsentRequest: Encodable {
    let reproductive: Bool
    let clearData: Bool?
}

struct HealthTokenItem: Decodable, Identifiable {
    let id: Int64
    let name: String?
    let tokenPrefix: String?
    let lastUsedAt: String?
    let lastIngestAt: String?
    let revoked: Bool?
    let createdAt: String?
}

struct HealthTokenList: Decodable {
    let tokens: [HealthTokenItem]?
}

struct HealthTokenCreated: Decodable {
    let id: Int64?
    let name: String?
    let token: String?
    let tokenPrefix: String?
}

struct HealthTokenRequest: Encodable {
    let name: String?
}

/// 健康:严格本人数据的概览、睡眠、分享链接、敏感授权与设备令牌。
struct HealthView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var summary: HealthSummary?
    @State private var sleepItems: [HealthSleepItem] = []
    @State private var shares: [HealthShareItem] = []
    @State private var consent = false
    @State private var tokens: [HealthTokenItem] = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var infoMessage: String?
    @State private var busy = false
    @State private var newToken: String?
    @State private var showCreateShare = false
    @State private var creating = false
    @State private var shareDays = 7
    @State private var includeSensitive = false
    @State private var tokenName = ""

    private let shareDayOptions = [7, 14, 30]

    private var shareDateRange: (from: String, to: String) {
        let to = IhomyFormat.todayISO()
        let from = IhomyFormat.iso(offsetDays: -(shareDays - 1))
        return (from, to)
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && summary == nil && sleepItems.isEmpty {
                    LoadingBlock()
                } else {
                    summaryCard(palette: palette)
                    latestCard(palette: palette)
                    sleepCard(palette: palette)
                    shareCard(palette: palette)
                    consentCard(palette: palette)
                    tokenCard(palette: palette)
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("健康")
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .refreshable { await load() }
        .alert("提示", isPresented: Binding(get: { infoMessage != nil }, set: { if !$0 { infoMessage = nil } })) {
            Button("好", role: .cancel) {}
        } message: {
            Text(infoMessage ?? "")
        }
        .sheet(isPresented: $showCreateShare) {
            shareEditorSheet(palette: palette)
        }
    }

    // MARK: - 概览

    private func summaryCard(palette: ThemePalette) -> some View {
        let days = shareDays
        let items = (summary?.items ?? []).suffix(days)
        return CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    SectionTitle(title: "近 \(days) 天概览", trailing: latestSleepText())
                    Picker("范围", selection: $shareDays) {
                        ForEach(shareDayOptions, id: \.self) { value in
                            Text("\(value) 天").tag(value)
                        }
                    }
                    .pickerStyle(.segmented)
                    .frame(width: 170)
                    .onChange(of: shareDays) { _, _ in Task { await load() } }
                }
                if summary?.hasData == false || items.isEmpty {
                    Text("还没有健康数据。可通过 iOS 快捷指令、HealthKit 或 Android Health Connect 导入。")
                        .font(.footnote)
                        .foregroundStyle(palette.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                } else {
                    let list = Array(items)
                    if let last = list.last {
                        HStack(spacing: 10) {
                            StatTile(label: "步数", value: formatInt(last.steps))
                            StatTile(label: "活动能耗", value: formatInt(last.activeEnergy))
                            StatTile(label: "运动分钟", value: formatInt(last.exerciseMin))
                        }
                        HStack(spacing: 10) {
                            StatTile(label: "睡眠", value: formatDuration(last.sleepMin))
                            StatTile(label: "静息心率", value: last.restingHr.map { String(format: "%.0f", $0) } ?? "—")
                            StatTile(label: "距离(km)", value: last.distance.map { String(format: "%.2f", $0) } ?? "—")
                        }
                    }
                    VStack(spacing: 4) {
                        HStack {
                            Text("日期").frame(width: 78, alignment: .leading)
                            Text("步数").frame(maxWidth: .infinity, alignment: .trailing)
                            Text("睡眠").frame(maxWidth: .infinity, alignment: .trailing)
                            Text("能耗").frame(maxWidth: .infinity, alignment: .trailing)
                        }
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(palette.textTertiary)
                        ForEach(list.reversed()) { day in
                            HStack {
                                Text(String(day.date.suffix(5)))
                                    .frame(width: 78, alignment: .leading)
                                Text(formatInt(day.steps))
                                    .frame(maxWidth: .infinity, alignment: .trailing)
                                Text(formatDuration(day.sleepMin))
                                    .frame(maxWidth: .infinity, alignment: .trailing)
                                Text(formatInt(day.activeEnergy))
                                    .frame(maxWidth: .infinity, alignment: .trailing)
                            }
                            .font(.caption2.monospacedDigit())
                            .foregroundStyle(palette.textSecondary)
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func latestCard(palette: ThemePalette) -> some View {
        if let latest = summary?.latest, !latest.isEmpty {
            CardBox(padding: 14) {
                VStack(alignment: .leading, spacing: 8) {
                    SectionTitle(title: "最新指标")
                    ForEach(latest.keys.sorted(), id: \.self) { key in
                        if let value = latest[key] ?? nil, let number = value.value {
                            HStack {
                                Text(metricLabel(key))
                                    .font(.footnote)
                                    .foregroundStyle(palette.text)
                                Spacer()
                                Text("\(formatNumber(number)) \(value.unit ?? "")")
                                    .font(.footnote.monospacedDigit())
                                    .foregroundStyle(palette.textSecondary)
                                if let time = value.startTime, time.count >= 16 {
                                    Text(String(time.dropFirst(5).prefix(11)))
                                        .font(.caption2)
                                        .foregroundStyle(palette.textTertiary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private func metricLabel(_ key: String) -> String {
        switch key {
        case "HEART_RATE": return "心率"
        case "SPO2": return "血氧"
        case "WEIGHT": return "体重"
        case "BLOOD_PRESSURE": return "血压"
        case "HRV": return "HRV"
        case "BODY_TEMPERATURE": return "体温"
        default: return key
        }
    }

    private func latestSleepText() -> String? {
        guard let sleep = sleepItems.first else { return nil }
        return sleep.startTime?.count ?? 0 >= 10 ? String((sleep.startTime ?? "").prefix(10)) : nil
    }

    // MARK: - 睡眠

    private func sleepCard(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                SectionTitle(title: "最近睡眠", trailing: "\(sleepItems.count) 晚")
                let range = shareDateRange
                Text("\(range.from) 至 \(range.to)")
                    .font(.caption2)
                    .foregroundStyle(palette.textTertiary)
                if sleepItems.isEmpty {
                    Text("这段时间还没有睡眠记录。")
                        .font(.footnote)
                        .foregroundStyle(palette.textSecondary)
                } else {
                    ForEach(sleepItems.prefix(10)) { item in
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                Text(item.sleepDate ?? "—")
                                    .font(.footnote.weight(.semibold))
                                    .foregroundStyle(palette.text)
                                Spacer()
                                Text(item.durationText)
                                    .font(.footnote.monospacedDigit())
                                    .foregroundStyle(palette.brand)
                            }
                            if let start = item.startTime, let end = item.endTime {
                                Text("\(start) → \(end)")
                                    .font(.caption2)
                                    .foregroundStyle(palette.textTertiary)
                            }
                            HStack(spacing: 10) {
                                Text("深睡 \(item.deepMin ?? 0) 分")
                                Text("浅睡 \(item.lightMin ?? 0) 分")
                                Text("REM \(item.remMin ?? 0) 分")
                                if let awake = item.awakeMin, awake > 0 {
                                    Text("清醒 \(awake) 分")
                                }
                            }
                            .font(.caption2)
                            .foregroundStyle(palette.textSecondary)
                        }
                        .padding(.vertical, 4)
                        if item.id != sleepItems.prefix(10).last?.id {
                            Divider().overlay(palette.border)
                        }
                    }
                }
            }
        }
    }

    // MARK: - 分享

    private func shareCard(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    SectionTitle(title: "健康报告分享")
                    Button("新建分享") {
                        includeSensitive = false
                        showCreateShare = true
                    }
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(palette.brand)
                }
                Text("分享链接 7 天有效,读取的是创建时的冻结快照,对方无需登录。")
                    .font(.caption)
                    .foregroundStyle(palette.textTertiary)
                if shares.isEmpty {
                    Text("当前没有有效的分享链接。")
                        .font(.footnote)
                        .foregroundStyle(palette.textSecondary)
                } else {
                    ForEach(shares) { share in
                        VStack(alignment: .leading, spacing: 4) {
                            HStack(spacing: 8) {
                                Text("快照日期 \(share.anchorDate ?? "—")")
                                    .font(.footnote.weight(.semibold))
                                    .foregroundStyle(palette.text)
                                if share.includeSensitive == true {
                                    TagChip(text: "含敏感项", tint: palette.warning)
                                }
                                Spacer()
                                Text("剩余 \(share.remainingDays ?? 0) 天")
                                    .font(.caption)
                                    .foregroundStyle(palette.textTertiary)
                            }
                            if let path = share.path, !path.isEmpty {
                                Text("\(AppConfig.serverOrigin.absoluteString)\(path)")
                                    .font(.caption2.monospaced())
                                    .foregroundStyle(palette.textSecondary)
                                    .lineLimit(1)
                                    .truncationMode(.middle)
                            }
                            HStack(spacing: 14) {
                                Button("复制链接") {
                                    if let path = share.path {
                                        UIPasteboard.general.string = "\(AppConfig.serverOrigin.absoluteString)\(path)"
                                        infoMessage = "分享链接已复制"
                                    }
                                }
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(palette.brand)
                                Text("已查看 \(share.viewCount ?? 0) 次")
                                    .font(.caption2)
                                    .foregroundStyle(palette.textTertiary)
                                Spacer()
                                Button("撤销") { Task { await deleteShare(share) } }
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(palette.danger)
                            }
                        }
                        .padding(.vertical, 6)
                        if share.id != shares.last?.id {
                            Divider().overlay(palette.border)
                        }
                    }
                }
            }
        }
    }

    private func shareEditorSheet(palette: ThemePalette) -> some View {
        NavigationStack {
            Form {
                Section("冻结快照") {
                    Toggle("包含敏感项(如经期)", isOn: $includeSensitive)
                    Text("敏感项需要先开启下方的「敏感数据授权」。")
                        .font(.caption)
                        .foregroundStyle(palette.textTertiary)
                }
                .listRowBackground(palette.card)
                if let errorText {
                    Section {
                        Text(errorText).font(.footnote).foregroundStyle(palette.danger)
                    }
                    .listRowBackground(palette.card)
                }
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("新建健康分享")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { showCreateShare = false }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("生成链接") { Task { await createShare() } }
                        .disabled(creating)
                }
            }
        }
    }

    // MARK: - 同意与令牌

    private func consentCard(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                SectionTitle(title: "敏感数据授权")
                Toggle(isOn: Binding(get: { consent }, set: { value in consent = value })) {
                    Text("允许处理生殖健康等敏感数据")
                        .font(.footnote)
                        .foregroundStyle(palette.text)
                }
                .tint(palette.brand)
                Text("关闭后不会展示敏感指标,可选择同时清除已导入的敏感样本。")
                    .font(.caption2)
                    .foregroundStyle(palette.textTertiary)
                Button("保存授权") { Task { await saveConsent() } }
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(palette.brand)
            }
        }
    }

    private func tokenCard(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                SectionTitle(title: "导入设备令牌", trailing: "\(tokens.filter { $0.revoked != true }.count) 个有效")
                Text("在 iOS 快捷指令或 Android Health Connect 导入器里填写服务地址与令牌。")
                    .font(.caption)
                    .foregroundStyle(palette.textTertiary)
                if let newToken {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("新令牌(只显示这一次):")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(palette.warning)
                        Text(newToken)
                            .font(.caption2.monospaced())
                            .foregroundStyle(palette.text)
                            .textSelection(.enabled)
                        Button("复制令牌") {
                            UIPasteboard.general.string = newToken
                            infoMessage = "令牌已复制"
                        }
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.brand)
                    }
                    .padding(10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(palette.warning.opacity(0.1), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
                HStack(spacing: 8) {
                    TextField("新令牌名称", text: $tokenName)
                        .font(.subheadline)
                        .ihomyField(palette: palette)
                    Button("生成") { Task { await createToken() } }
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.brandText)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .background(palette.brand, in: Capsule())
                        .disabled(busy)
                }
                ForEach(tokens) { token in
                    HStack(spacing: 8) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(token.name ?? "设备令牌")
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(palette.text)
                            Text("\(token.tokenPrefix ?? "")… · 最近导入 \(token.lastIngestAt ?? "从未")")
                                .font(.caption2)
                                .foregroundStyle(palette.textTertiary)
                        }
                        Spacer()
                        if token.revoked == true {
                            TagChip(text: "已吊销", tint: palette.textSecondary)
                        } else {
                            Button("吊销") { Task { await deleteToken(token) } }
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(palette.danger)
                        }
                    }
                }
            }
        }
    }

    // MARK: - 数据

    private func formatInt(_ value: Double?) -> String {
        guard let value else { return "—" }
        return String(format: "%.0f", value)
    }

    private func formatNumber(_ value: Double) -> String {
        value == value.rounded() ? String(format: "%.0f", value) : String(format: "%.1f", value)
    }

    private func formatDuration(_ minutes: Int?) -> String {
        guard let minutes, minutes > 0 else { return "—" }
        return "\(minutes / 60)h\(minutes % 60)m"
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        let range = shareDateRange
        do {
            summary = try await env.api.get("/health/summary", query: [URLQueryItem(name: "days", value: "\(shareDays)")])
            let sleep: HealthSleepResponse = try await env.api.get("/health/sleep", query: [
                URLQueryItem(name: "from", value: range.from),
                URLQueryItem(name: "to", value: range.to)
            ])
            sleepItems = sleep.items ?? []
            shares = try await env.api.get("/health/share")
        } catch {
            errorText = apiMessage(error)
        }
        if let value: HealthConsent = try? await env.api.get("/health/consent") {
            consent = value.reproductive ?? false
        }
        if let list: HealthTokenList = try? await env.api.get("/health/token") {
            tokens = list.tokens ?? []
        }
    }

    private func createShare() async {
        creating = true
        errorText = nil
        defer { creating = false }
        let request = HealthShareRequest(cards: nil, includeSensitive: includeSensitive ? true : nil, date: nil)
        do {
            let created: HealthShareItem = try await env.api.post("/health/share", body: request)
            showCreateShare = false
            if let path = created.path {
                UIPasteboard.general.string = "\(AppConfig.serverOrigin.absoluteString)\(path)"
                infoMessage = "分享链接已生成并复制"
            }
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func deleteShare(_ share: HealthShareItem) async {
        do {
            try await env.api.deleteVoid("/health/share/\(share.id)")
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func saveConsent() async {
        do {
            let _: HealthConsent = try await env.api.put("/health/consent", body: HealthConsentRequest(reproductive: consent, clearData: false))
            infoMessage = "授权设置已保存"
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func createToken() async {
        busy = true
        defer { busy = false }
        let trimmed = tokenName.trimmingCharacters(in: .whitespacesAndNewlines)
        let request = HealthTokenRequest(name: trimmed.isEmpty ? nil : trimmed)
        do {
            let created: HealthTokenCreated = try await env.api.post("/health/token", body: request)
            newToken = created.token
            tokenName = ""
            if let list: HealthTokenList = try? await env.api.get("/health/token") {
                tokens = list.tokens ?? []
            }
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func deleteToken(_ token: HealthTokenItem) async {
        do {
            try await env.api.deleteVoid("/health/token/\(token.id)")
            if let list: HealthTokenList = try? await env.api.get("/health/token") {
                tokens = list.tokens ?? []
            }
        } catch {
            errorText = apiMessage(error)
        }
    }
}
