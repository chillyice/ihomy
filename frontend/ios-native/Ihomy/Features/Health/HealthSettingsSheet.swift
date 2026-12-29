import SwiftUI
import UIKit
import UniformTypeIdentifiers

// MARK: - 健康同步设置(令牌 / 敏感授权 / CSV 导出 / Apple Health XML 导入)

struct HealthSettingsSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    @State private var consent = false
    @State private var savingConsent = false
    @State private var tokens: [HealthTokenItem] = []
    @State private var tokenName = ""
    @State private var newToken: String?
    @State private var busy = false
    @State private var errorText: String?
    @State private var infoText: String?

    // 导出
    @State private var exportFrom = Date().addingTimeInterval(-6 * 86400)
    @State private var exportTo = Date()
    @State private var exporting = false
    @State private var exportedURL: URL?
    @State private var exportingError: String?

    // 导入
    @State private var showImporter = false
    @State private var importFileName = ""
    @State private var fileTask: Task<Void, Never>?
    @State private var parsed: HealthImportPlan?
    @State private var parseError: String?
    private var parsing: Bool { fileTask != nil && parsed == nil }
    private var importing: Bool { fileTask != nil && parsed != nil }
    @State private var importProgress = ""
    @State private var importResult: HealthIngestResult?
    @State private var importError: String?

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let errorText {
                        ErrorBanner(message: errorText) { Task { await reload() } }
                    }
                    if let infoText {
                        HStack(spacing: 8) {
                            Image(systemName: "checkmark.circle.fill").foregroundStyle(palette.green)
                            Text(infoText)
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                        }
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(palette.green.opacity(0.1), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }

                    AppleHealthSyncCard(tokens: tokens) {
                        await reload()
                    }
                    consentCard(palette: palette)
                    DisclosureGroup("上报令牌") {
                        tokenCard(palette: palette)
                    }
                    exportCard(palette: palette)
                    importCard(palette: palette)
                }
                .padding(16)
                .frame(maxWidth: 760)
                .frame(maxWidth: .infinity)
            }
            .background(
                palette.isWarm
                    ? AnyView(WarmStudioPaperBackground(palette: palette).ignoresSafeArea())
                    : AnyView(palette.background.ignoresSafeArea())
            )
            .navigationTitle("同步设置")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(importing ? "停止并关闭" : "完成") {
                        fileTask?.cancel()
                        dismiss()
                    }
                    .foregroundStyle(palette.brand)
                }
            }
        }
        .task { await reload() }
        .interactiveDismissDisabled(importing)
        .onDisappear { fileTask?.cancel() }
        .onChange(of: env.session.sessionGeneration) { _, _ in
            fileTask?.cancel()
            showImporter = false
            parsed = nil
            dismiss()
        }
        .fileImporter(isPresented: $showImporter, allowedContentTypes: [.xml], allowsMultipleSelection: false) { result in
            handlePicked(result)
        }
    }

    // MARK: 敏感授权

    private func consentCard(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                Text("敏感数据授权")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.text)
                Toggle(isOn: $consent) {
                    Text("采集生殖健康类指标")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.text)
                }
                .tint(palette.brand)
                Button {
                    Task { await saveConsent() }
                } label: {
                    if savingConsent { ProgressView().tint(palette.brandText) } else { Text("保存授权") }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                .disabled(savingConsent)
            }
        }
    }

    // MARK: 令牌

    private func tokenCard(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text("导入设备令牌")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Spacer()
                    Text("\(tokens.filter { $0.revoked != true }.count) 个有效")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                }
                Text("\(AppConfig.apiBaseURL.absoluteString)/health/ingest")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                if let newToken {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("新令牌(只显示这一次):")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(palette.warning)
                        Text(newToken)
                            .font(.system(size: 12).monospaced())
                            .foregroundStyle(palette.text)
                            .textSelection(.enabled)
                        Button("复制令牌") {
                            UIPasteboard.general.string = newToken
                            infoText = "令牌已复制"
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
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
                        .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                        .disabled(busy)
                }
                ForEach(tokens) { token in
                    VStack(spacing: 0) {
                        HStack(spacing: 8) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(token.name ?? "设备令牌")
                                    .font(.system(size: 13, weight: .semibold))
                                    .foregroundStyle(palette.text)
                                Text("\(token.tokenPrefix ?? "")… · 最近导入 \(HealthCatalog.isoText(token.lastIngestAt))")
                                    .font(.system(size: 11))
                                    .foregroundStyle(palette.textTertiary)
                            }
                            Spacer()
                            if token.revoked == true {
                                TagChip(text: "已吊销", tint: palette.textSecondary)
                            } else {
                                Button("吊销") { Task { await revokeToken(token) } }
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundStyle(palette.danger)
                                    .buttonStyle(.plain)
                            }
                        }
                        .padding(.vertical, 6)
                        Rectangle().fill(palette.line).frame(height: 1)
                    }
                }
            }
        }
    }

    // MARK: 导出

    private func exportCard(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                Text("导出健康数据")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.text)
                HStack(spacing: 10) {
                    HealthDateButton(title: "导出开始日期", date: exportFrom) { exportFrom = $0 }
                    Text("至").font(.system(size: 12)).foregroundStyle(palette.textSecondary)
                    HealthDateButton(title: "导出结束日期", date: exportTo) { exportTo = $0 }
                    Spacer()
                }
                let clamped = HealthRangeUtil.clampRange(from: exportFrom.isoDay, to: exportTo.isoDay)
                Text("\(clamped.from) 至 \(clamped.to)")
                    .font(.system(size: 11).monospacedDigit())
                    .foregroundStyle(palette.textTertiary)
                HStack(spacing: 10) {
                    Button {
                        Task { await exportCSV() }
                    } label: {
                        if exporting { ProgressView().tint(palette.brandText) } else { Text("导出 CSV") }
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                    .disabled(exporting)
                    if let exportedURL {
                        ShareLink(item: exportedURL) {
                            Text("分享文件")
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    }
                }
                if let exportingError {
                    Text(exportingError)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.danger)
                }
            }
        }
    }

    // MARK: 导入

    private func importCard(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                Text("导入 Apple 健康导出包")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.text)
                HStack(spacing: 10) {
                    Button {
                        showImporter = true
                    } label: {
                        Text("选择 export.xml")
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                    .disabled(parsing || importing)
                    if !importFileName.isEmpty {
                        Text(importFileName)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                            .truncationMode(.middle)
                    }
                }
                if parsing {
                    HStack(spacing: 8) {
                        ProgressView().tint(palette.brand)
                        Text("正在解析 export.xml…")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    }
                }
                if let parseError {
                    Text(parseError)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.danger)
                }
                if let parsed {
                    HStack(spacing: 6) {
                        TagChip(text: "\(parsed.from) 至 \(parsed.to)")
                        TagChip(text: "样本 \(parsed.sampleCount)", tint: palette.green)
                        if parsed.sleepCount > 0 {
                            TagChip(text: "睡眠 \(parsed.sleepCount)", tint: palette.green)
                        }
                        if parsed.workoutCount > 0 {
                            TagChip(text: "训练 \(parsed.workoutCount)", tint: palette.green)
                        }
                    }
                    HStack(spacing: 10) {
                        Button {
                            startImport(parsed)
                        } label: {
                            if importing { ProgressView().tint(palette.brandText) } else { Text("开始导入") }
                        }
                        .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                        .disabled(importing)
                        Button("取消") {
                            self.parsed = nil
                            importFileName = ""
                            importResult = nil
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        .disabled(importing)
                    }
                    if importing {
                        Text("\(importProgress) 停止后不再发送后续批次，已提交的记录会保留。")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    }
                }
                if let result = importResult {
                    HStack(spacing: 6) {
                        TagChip(text: "已接收 \(result.accepted ?? 0)", tint: palette.green)
                        TagChip(text: "重复 \(result.duplicated ?? 0)", tint: palette.textSecondary)
                        TagChip(text: "拒绝 \(result.rejected ?? 0)", tint: palette.warning)
                        TagChip(text: "跳过 \(result.skipped ?? 0)", tint: palette.textSecondary)
                    }
                }
                if let importError {
                    Text(importError)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.danger)
                }
            }
        }
    }

    // MARK: 数据操作

    private func reload() async {
        errorText = nil
        if let consent: HealthConsent = try? await env.api.get("/health/consent") {
            self.consent = consent.reproductive ?? false
        }
        if let list: HealthTokenList = try? await env.api.get("/health/token") {
            tokens = list.tokens ?? []
        }
    }

    private func saveConsent() async {
        savingConsent = true
        errorText = nil
        defer { savingConsent = false }
        do {
            let _: HealthConsent = try await env.api.put("/health/consent", body: HealthConsentRequest(reproductive: consent, clearData: false))
            infoText = "授权设置已保存"
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func createToken() async {
        busy = true
        errorText = nil
        defer { busy = false }
        let trimmed = tokenName.trimmingCharacters(in: .whitespacesAndNewlines)
        do {
            let created: HealthTokenCreated = try await env.api.post("/health/token", body: HealthTokenRequest(name: trimmed.isEmpty ? nil : trimmed))
            newToken = created.token
            tokenName = ""
            if let list: HealthTokenList = try? await env.api.get("/health/token") {
                tokens = list.tokens ?? []
            }
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func revokeToken(_ token: HealthTokenItem) async {
        errorText = nil
        do {
            try await env.api.deleteVoid("/health/token/\(token.id)")
            if let list: HealthTokenList = try? await env.api.get("/health/token") {
                tokens = list.tokens ?? []
            }
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func exportCSV() async {
        exporting = true
        exportingError = nil
        exportedURL = nil
        defer { exporting = false }
        let range = HealthRangeUtil.clampRange(from: exportFrom.isoDay, to: exportTo.isoDay)
        guard var components = URLComponents(url: AppConfig.apiBaseURL.appendingPathComponent("health/export"), resolvingAgainstBaseURL: false) else {
            exportingError = "导出地址无效"
            return
        }
        components.queryItems = [
            URLQueryItem(name: "from", value: range.from),
            URLQueryItem(name: "to", value: range.to)
        ]
        guard let url = components.url else {
            exportingError = "导出地址无效"
            return
        }
        do {
            let data = try await env.api.rawFileData(url: url)
            let fileURL = FileManager.default.temporaryDirectory.appendingPathComponent("ihomy-health-\(range.from)-\(range.to).csv")
            try data.write(to: fileURL, options: .atomic)
            exportedURL = fileURL
            infoText = "CSV 已导出"
        } catch {
            exportingError = apiMessage(error)
        }
    }

    private func handlePicked(_ result: Result<[URL], Error>) {
        guard fileTask == nil else { return }
        parseError = nil
        parsed = nil
        importFileName = ""
        importResult = nil
        importError = nil
        infoText = nil
        switch result {
        case .failure(let error):
            parseError = error.localizedDescription
        case .success(let urls):
            guard let url = urls.first else { return }
            importFileName = url.lastPathComponent
            let generation = env.session.sessionGeneration
            fileTask = Task { @MainActor in
                defer { fileTask = nil }
                do {
                    let plan = try await HealthAppleXMLCollector.read(url)
                    guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
                    if plan.sampleCount == 0 && plan.sleepCount == 0 && plan.workoutCount == 0 {
                        parseError = "文件里没有可识别的健康记录"
                    } else {
                        parsed = plan
                    }
                } catch {
                    if !Task.isCancelled { parseError = error.localizedDescription }
                }
            }
        }
    }

    private func startImport(_ plan: HealthImportPlan) {
        guard fileTask == nil, env.session.isLoggedIn else { return }
        let generation = env.session.sessionGeneration
        importProgress = "正在准备导入。"
        importError = nil
        importResult = nil
        fileTask = Task { @MainActor in
            defer { fileTask = nil }
            await runImport(plan, generation: generation)
        }
    }

    private func runImport(_ plan: HealthImportPlan, generation: Int) async {
        var accepted = 0
        var duplicated = 0
        var rejected = 0
        var skipped = 0
        let tz = TimeZone.current.secondsFromGMT() / 60
        let sign = tz < 0 ? "-" : "+"
        let absMin = abs(tz)
        let timezone = String(format: "%@%02d:%02d", sign, absMin / 60, absMin % 60)
        do {
            try await plan.upload(timezone: timezone, isCurrent: {
                env.session.isLoggedIn && generation == env.session.sessionGeneration
            }, send: { request in
                try await env.api.post("/health/ingest", body: request)
            }) { res, done, total in
                accepted += res.accepted ?? 0
                duplicated += res.duplicated ?? 0
                rejected += res.rejected ?? 0
                skipped += res.skipped ?? 0
                importProgress = "已发送 \(done)/\(total) 批"
            }
            importResult = HealthIngestResult(accepted: accepted, duplicated: duplicated, rejected: rejected, skipped: skipped)
            infoText = "导入完成"
        } catch {
            guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
            importResult = HealthIngestResult(accepted: accepted, duplicated: duplicated, rejected: rejected, skipped: skipped)
            importError = apiMessage(error)
        }
    }
}

// MARK: - 导入计划与 Apple Health XML 解析器

struct HealthImportPlan {
    let samples: [HealthIngestSample]
    let sleep: [HealthIngestSleep]
    let workouts: [HealthIngestWorkout]
    let from: String
    let to: String

    var sampleCount: Int { samples.count }
    var sleepCount: Int { sleep.count }
    var workoutCount: Int { workouts.count }

    /// 单次请求的会话校验不能阻止关窗后继续发送下一批，因此每批前后都核对。
    @MainActor
    func upload(timezone: String, isCurrent: () -> Bool,
                send: (HealthIngestRequest) async throws -> HealthIngestResult,
                progress: (HealthIngestResult, Int, Int) -> Void) async throws {
        let total = (samples.count + 999) / 1000 + (sleep.isEmpty ? 0 : 1) + (workouts.isEmpty ? 0 : 1)
        var done = 0
        func submit(_ request: HealthIngestRequest) async throws {
            guard !Task.isCancelled, isCurrent() else { throw CancellationError() }
            let result = try await send(request)
            guard !Task.isCancelled, isCurrent() else { throw CancellationError() }
            done += 1
            progress(result, done, total)
        }
        for start in stride(from: 0, to: samples.count, by: 1000) {
            let batch = Array(samples[start..<min(start + 1000, samples.count)])
            try await submit(HealthIngestRequest(provider: "SHORTCUT", timezone: timezone, samples: batch))
        }
        if !sleep.isEmpty {
            try await submit(HealthIngestRequest(provider: "SHORTCUT", timezone: timezone, sleep: sleep))
        }
        if !workouts.isEmpty {
            try await submit(HealthIngestRequest(provider: "SHORTCUT", timezone: timezone, workouts: workouts))
        }
    }
}

/// 简化版 Apple Health XML 解析:把常见 Record / SleepAnalysis / Workout 归一成上报样本。
/// 与 Web utils/health/appleHealthImport.js 同接口方向,但不覆盖其全部来源归并细节。
private final class HealthAppleXMLCollector: NSObject, XMLParserDelegate {
    static func read(_ url: URL) async throws -> HealthImportPlan {
        try Task.checkCancellation()
        let accessed = url.startAccessingSecurityScopedResource()
        defer { if accessed { url.stopAccessingSecurityScopedResource() } }
        guard let parser = XMLParser(contentsOf: url) else { throw CocoaError(.fileReadCorruptFile) }
        let collector = HealthAppleXMLCollector()
        parser.delegate = collector
        guard parser.parse() else { throw parser.parserError ?? CocoaError(.fileReadCorruptFile) }
        try Task.checkCancellation()
        return collector.buildPlan()
    }

    private var daySums: [String: Double] = [:]
    private var avgAcc: [String: (sum: Double, count: Int)] = [:]
    private var samples: [HealthIngestSample] = []
    private var sleep: [HealthIngestSleep] = []
    private var workouts: [HealthIngestWorkout] = []

    private let sumMetrics: [String: String] = [
        "HKQuantityTypeIdentifierStepCount": "STEPS",
        "HKQuantityTypeIdentifierDistanceWalkingRunning": "DISTANCE",
        "HKQuantityTypeIdentifierActiveEnergyBurned": "ACTIVE_ENERGY",
        "HKQuantityTypeIdentifierFlightsClimbed": "FLIGHTS",
        "HKQuantityTypeIdentifierAppleExerciseTime": "EXERCISE_MIN",
        "HKQuantityTypeIdentifierAppleStandTime": "STAND_TIME_MIN",
        "HKQuantityTypeIdentifierMindfulSession": "MINDFUL_MIN"
    ]

    private let pointMetrics: [String: (metric: String, scale: Double)] = [
        "HKQuantityTypeIdentifierHeartRate": ("HEART_RATE", 1),
        "HKQuantityTypeIdentifierOxygenSaturation": ("SPO2", 100),
        "HKQuantityTypeIdentifierBodyTemperature": ("BODY_TEMP", 1),
        "HKQuantityTypeIdentifierBloodGlucose": ("BLOOD_GLUCOSE", 1),
        "HKQuantityTypeIdentifierBloodPressureSystolic": ("BP_SYSTOLIC", 1),
        "HKQuantityTypeIdentifierBloodPressureDiastolic": ("BP_DIASTOLIC", 1),
        "HKQuantityTypeIdentifierBodyMass": ("WEIGHT", 1),
        "HKQuantityTypeIdentifierBodyFatPercentage": ("BODY_FAT", 100),
        "HKQuantityTypeIdentifierBodyMassIndex": ("BMI", 1),
        "HKQuantityTypeIdentifierHeight": ("HEIGHT", 1),
        "HKQuantityTypeIdentifierWaistCircumference": ("WAIST", 1)
    ]

    private let avgMetrics: [String: (metric: String, scale: Double)] = [
        "HKQuantityTypeIdentifierRestingHeartRate": ("RESTING_HR", 1),
        "HKQuantityTypeIdentifierHeartRateVariabilitySDNN": ("HRV", 1),
        "HKQuantityTypeIdentifierRespiratoryRate": ("RESP_RATE", 1),
        "HKQuantityTypeIdentifierBasalBodyTemperature": ("BASAL_TEMP", 1),
        "HKQuantityTypeIdentifierWalkingSpeed": ("WALKING_SPEED", 1),
        "HKQuantityTypeIdentifierWalkingStepLength": ("WALKING_STEP_LENGTH", 1),
        "HKQuantityTypeIdentifierWalkingDoubleSupportPercentage": ("WALKING_DOUBLE_SUPPORT", 100),
        "HKQuantityTypeIdentifierWalkingAsymmetryPercentage": ("WALKING_ASYMMETRY", 100),
        "HKQuantityTypeIdentifierAppleWalkingSteadiness": ("WALKING_STEADINESS", 100),
        "HKQuantityTypeIdentifierHeadphoneAudioExposure": ("HEADPHONE_AUDIO", 1),
        "HKQuantityTypeIdentifierEnvironmentalAudioExposure": ("AMBIENT_AUDIO", 1),
        "HKQuantityTypeIdentifierVO2Max": ("VO2MAX", 1),
        "HKQuantityTypeIdentifierRunningSpeed": ("RUNNING_SPEED", 1),
        "HKQuantityTypeIdentifierRunningPower": ("RUNNING_POWER", 1),
        "HKQuantityTypeIdentifierRunningStrideLength": ("RUNNING_STRIDE_LENGTH", 1),
        "HKQuantityTypeIdentifierRunningGroundContactTime": ("RUNNING_GROUND_CONTACT_TIME", 1),
        "HKQuantityTypeIdentifierRunningVerticalOscillation": ("RUNNING_VERTICAL_OSCILLATION", 1),
        "HKQuantityTypeIdentifierRunningCadence": ("RUNNING_CADENCE", 1)
    ]

    private func cleanDate(_ raw: String?) -> String {
        guard let raw, raw.count >= 19 else { return raw ?? "" }
        let first = String(raw.prefix(19))
        return first.replacingOccurrences(of: " ", with: "T")
    }

    func parser(_ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?, qualifiedName qName: String?, attributes: [String: String] = [:]) {
        guard !Task.isCancelled else { parser.abortParsing(); return }
        if elementName == "Record" {
            handleRecord(attributes)
        } else if elementName == "Workout" {
            handleWorkout(attributes)
        }
    }

    private func handleRecord(_ attrs: [String: String]) {
        guard let type = attrs["type"] else { return }
        let start = cleanDate(attrs["startDate"])
        let end = cleanDate(attrs["endDate"])

        if type == "HKCategoryTypeIdentifierSleepAnalysis" {
            let value = attrs["value"] ?? ""
            let stage: String
            if value.contains("Awake") { stage = "AWAKE" }
            else if value.contains("Deep") { stage = "DEEP" }
            else if value.contains("REM") { stage = "REM" }
            else if value.contains("Core") || value.contains("Asleep") { stage = "LIGHT" }
            else if value.contains("InBed") { stage = "INBED" }
            else { stage = "UNKNOWN" }
            if !start.isEmpty, !end.isEmpty, start < end {
                sleep.append(HealthIngestSleep(start: start, end: end, stage: stage, source: "APPLE", sourceApp: "APPLE_HEALTH"))
            }
            return
        }

        if type == "HKQuantityTypeIdentifierMenstrualFlow" {
            guard let value = attrs["value"], !start.isEmpty else { return }
            let day = String(start.prefix(10))
            let mapped: Double
            switch value {
            case "HKMenstrualFlowLight": mapped = 1
            case "HKMenstrualFlowMedium": mapped = 2
            case "HKMenstrualFlowHeavy": mapped = 3
            default: mapped = 0
            }
            if mapped > 0 {
                samples.append(HealthIngestSample(metric: "MENSTRUAL_FLOW", period: "DAY", date: day, at: nil, start: nil, end: nil, value: mapped, source: "APPLE", sourceApp: "APPLE_HEALTH"))
            }
            return
        }

        guard let rawValue = attrs["value"].flatMap({ Double($0) }) else { return }
        let day = String(start.prefix(10))

        if let metric = sumMetrics[type] {
            let key = "\(metric)|\(day)"
            daySums[key, default: 0] += rawValue
        } else if let def = pointMetrics[type] {
            let scaled = rawValue * def.scale
            samples.append(HealthIngestSample(metric: def.metric, period: "POINT", date: nil, at: start, start: nil, end: nil, value: scaled, source: "APPLE", sourceApp: "APPLE_HEALTH"))
        } else if let def = avgMetrics[type] {
            let key = "\(def.metric)|\(day)"
            let scaled = rawValue * def.scale
            var acc = avgAcc[key] ?? (0, 0)
            acc.sum += scaled
            acc.count += 1
            avgAcc[key] = acc
        }
    }

    private func handleWorkout(_ attrs: [String: String]) {
        let rawType = (attrs["workoutActivityType"] ?? "Other").replacingOccurrences(of: "HKWorkoutActivityType", with: "")
        let typeMap: [String: String] = [
            "Walking": "WALKING", "Running": "RUNNING", "Cycling": "CYCLING", "Hiking": "HIKING",
            "Swimming": "SWIMMING", "Badminton": "BADMINTON", "Basketball": "BASKETBALL", "Football": "FOOTBALL",
            "TraditionalStrengthTraining": "STRENGTH", "FunctionalStrengthTraining": "STRENGTH",
            "Yoga": "YOGA", "MixedCardio": "CARDIO", "MindAndBody": "MIND_BODY"
        ]
        let type = typeMap[rawType] ?? "OTHER"
        let start = cleanDate(attrs["startDate"])
        let end = cleanDate(attrs["endDate"])
        var durationMin: Double?
        if let duration = attrs["duration"].flatMap({ Double($0) }) {
            let unit = (attrs["durationUnit"] ?? "min").lowercased()
            if unit.contains("sec") { durationMin = duration / 60 }
            else if unit.contains("hour") { durationMin = duration * 60 }
            else { durationMin = duration }
        }
        var distanceKm: Double?
        if let distance = attrs["totalDistance"].flatMap({ Double($0) }) {
            let unit = (attrs["totalDistanceUnit"] ?? "km").lowercased()
            if unit == "m" { distanceKm = distance / 1000 }
            else if unit == "mi" { distanceKm = distance * 1.60934 }
            else { distanceKm = distance }
        }
        let energy = attrs["totalEnergyBurned"].flatMap { Double($0) }
        workouts.append(HealthIngestWorkout(type: type, start: start, end: end, durationMin: durationMin, distanceKm: distanceKm, energyKcal: energy, avgHr: nil, source: "APPLE", sourceApp: "APPLE_HEALTH"))
    }

    func buildPlan() -> HealthImportPlan {
        var allSamples = samples
        for (key, value) in daySums.sorted(by: { $0.key < $1.key }) {
            let parts = key.split(separator: "|")
            guard parts.count == 2 else { continue }
            let metric = String(parts[0])
            let day = String(parts[1])
            allSamples.append(HealthIngestSample(metric: metric, period: "DAY", date: day, at: nil, start: nil, end: nil, value: (value * 100).rounded() / 100, source: "APPLE", sourceApp: "APPLE_HEALTH"))
        }
        for (key, acc) in avgAcc.sorted(by: { $0.key < $1.key }) {
            let parts = key.split(separator: "|")
            guard parts.count == 2, acc.count > 0 else { continue }
            let metric = String(parts[0])
            let day = String(parts[1])
            let avg = acc.sum / Double(acc.count)
            allSamples.append(HealthIngestSample(metric: metric, period: "DAY", date: day, at: nil, start: nil, end: nil, value: (avg * 100).rounded() / 100, source: "APPLE", sourceApp: "APPLE_HEALTH"))
        }
        allSamples.sort { ($0.date ?? $0.at ?? "") < ($1.date ?? $1.at ?? "") }
        let dates = allSamples.compactMap { $0.date ?? $0.at.flatMap { String($0.prefix(10)) } }.sorted()
        return HealthImportPlan(
            samples: allSamples,
            sleep: sleep.sorted { $0.start < $1.start },
            workouts: workouts.sorted { $0.start < $1.start },
            from: dates.first ?? "—",
            to: dates.last ?? "—"
        )
    }
}
