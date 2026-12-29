import SwiftUI

private struct SettingsAdminEmptyBody: Encodable {}

// MARK: - 积分规则

struct SettingsPointsRule: Decodable, Identifiable {
    let featureCode: String?
    let group: String?
    let enabled: Bool?
    let points: Int?
    let hasPoints: Bool?

    var id: String { featureCode ?? UUID().uuidString }
}

private struct SettingsPointsRuleSave: Encodable {
    let featureCode: String?
    let enabled: Bool
    let points: Int?

    enum CodingKeys: String, CodingKey { case featureCode, enabled, points }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encodeIfPresent(featureCode, forKey: .featureCode)
        try container.encode(enabled, forKey: .enabled)
        if let points {
            try container.encode(points, forKey: .points)
        } else {
            try container.encodeNil(forKey: .points)
        }
    }
}

struct SettingsPointsRulePanel: View {
    @Environment(AppEnvironment.self) private var env

    @State private var rules: [SettingsPointsRule] = []
    @State private var loading = false
    @State private var saving = false
    @State private var errorText: String?
    @State private var infoMessage: String?
    @State private var pointsDraft: [String: Int] = [:]

    private let groups: [(code: String, title: String)] = [
        ("content", "内容"),
        ("task", "任务"),
        ("game", "游戏"),
        ("garden", "小院")
    ]

    private var canManage: Bool {
        env.session.user?.role == "OWNER" || (env.session.user?.permissions?.contains("points:manage") ?? false)
    }

    var body: some View {
        let palette = env.theme.palette
        LazyVStack(alignment: .leading, spacing: 14) {
            if let errorText {
                ErrorBanner(message: errorText) { Task { await load() } }
            }
            if let infoMessage, !infoMessage.isEmpty {
                SettingsInfoBanner(text: infoMessage)
            }
            SettingsSectionCard(title: "积分获取规则") {
                if !canManage {
                    SettingsTipText(text: "仅家长可配置积分规则。")
                } else if loading && rules.isEmpty {
                    LoadingBlock()
                } else if rules.isEmpty && errorText == nil {
                    EmptyStateView(icon: "star.circle", title: "暂无积分规则", message: nil)
                } else {
                    ForEach(groups.indices, id: \.self) { index in
                        let group = groups[index]
                        let items = rules.filter { $0.group == group.code }
                        if !items.isEmpty {
                            Text(group.title)
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(palette.text)
                                .padding(.top, 6)
                            ForEach(items) { rule in
                                ruleRow(rule, palette: palette)
                            }
                        }
                    }
                    if canManage {
                        SettingsActionButton(title: "保存", busy: saving, disabled: saving) {
                            Task { await save() }
                        }
                    }
                }
            }
        }
        .task { await load() }
    }

    private func ruleRow(_ rule: SettingsPointsRule, palette: ThemePalette) -> some View {
        let code = rule.featureCode ?? ""
        let enabled = rule.enabled ?? false
        let hasPoints = rule.hasPoints ?? ((rule.points ?? 0) > 0)
        return HStack(spacing: 10) {
            Text(featureTitle(code))
                .font(.system(size: 13))
                .foregroundStyle(palette.text)
                .lineLimit(2)
            Spacer(minLength: 4)
            Toggle("", isOn: Binding(get: { enabled }, set: { value in
                updateRule(code) { old in
                    SettingsPointsRule(featureCode: old.featureCode, group: old.group, enabled: value, points: old.points, hasPoints: old.hasPoints)
                }
            }))
            .labelsHidden()
            .tint(palette.brand)
            .disabled(!canManage)
            if hasPoints {
                TextField("分值", value: Binding(get: { pointsDraft[code] ?? rule.points ?? 0 }, set: { pointsDraft[code] = max(0, min(9999, $0)) }), format: .number)
                    .keyboardType(.numberPad)
                    .multilineTextAlignment(.trailing)
                    .font(.subheadline)
                    .foregroundStyle(palette.text)
                    .frame(width: 68)
                    .ihomyField(palette: palette)
                    .disabled(!canManage)
            } else {
                Text("分值由任务自身设定")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
        }
        .padding(.vertical, 2)
    }

    private func updateRule(_ code: String, transform: (SettingsPointsRule) -> SettingsPointsRule) {
        guard let index = rules.firstIndex(where: { $0.featureCode == code }) else { return }
        rules[index] = transform(rules[index])
    }

    private func featureTitle(_ code: String) -> String {
        switch code {
        case "checkin": return "每日签到(基础分)"
        case "blog": return "发布博客"
        case "diary": return "写日记"
        case "photo": return "上传照片(每张)"
        case "video": return "发布视频"
        case "task": return "完成任务"
        case "game_petlink": return "宠物连连看通关"
        case "game_sudoku": return "数独完成"
        case "game_2048": return "2048 达成"
        case "game_minesweeper": return "扫雷通关"
        case "game_solitaire": return "纸牌接龙完成"
        case "game_spider": return "蜘蛛纸牌完成"
        case "game_freecell": return "空当接龙完成"
        case "game_tetris": return "俄罗斯方块消行"
        case "game_snake": return "贪吃蛇得分"
        case "game_homestead": return "生活技能升级"
        case "garden_harvest": return "家圃收获"
        case "garden_plant": return "家圃种植"
        default: return code
        }
    }

    private func load() async {
        guard env.session.state == .authenticated, canManage else { return }
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            let loaded: [SettingsPointsRule] = try await env.api.get("/points/rules")
            rules = loaded
            pointsDraft = Dictionary(uniqueKeysWithValues: loaded.compactMap { rule in
                guard let code = rule.featureCode else { return nil }
                return (code, rule.points ?? 0)
            })
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func save() async {
        guard canManage, !saving else { return }
        saving = true
        errorText = nil
        defer { saving = false }
        let body = rules.map { rule -> SettingsPointsRuleSave in
            let code = rule.featureCode ?? ""
            let hasPoints = rule.hasPoints ?? ((rule.points ?? 0) > 0)
            return SettingsPointsRuleSave(
                featureCode: rule.featureCode,
                enabled: rule.enabled ?? false,
                points: hasPoints ? (pointsDraft[code] ?? rule.points ?? 0) : nil
            )
        }
        do {
            let _: EmptyData = try await env.api.put("/points/rules", body: body)
            infoMessage = "积分规则已保存"
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

// MARK: - AI 配置

struct SettingsAiModel: Decodable, Identifiable {
    let rawId: Int64?
    let name: String?
    let type: String?
    let provider: String?
    let baseUrl: String?
    let model: String?
    let timeoutRaw: SettingsJSONValue?
    let chatRounds: Int?
    let chatMaxTokens: Int?
    let chatTemperature: Double?
    let chatProtocol: String?
    let chatThinking: String?
    let chatEffort: String?
    let apiKeySet: Bool?
    let secretKeySet: Bool?
    let builtin: Bool?

    var id: Int64 { rawId ?? 0 }
    var timeoutInt: Int? { Int(timeoutRaw?.doubleValue ?? 0) == 0 ? nil : Int(timeoutRaw?.doubleValue ?? 0) }
    enum CodingKeys: String, CodingKey {
        case rawId = "id", name, type, provider, baseUrl, model
        case timeoutRaw = "timeoutMs", apiKeySet, secretKeySet, builtin
        case chatRounds
        case chatMaxTokens
        case chatTemperature
        case chatProtocol
        case chatThinking
        case chatEffort
    }
}

struct SettingsAiFeature: Decodable, Identifiable {
    let featureCode: String?
    let modelTypes: [String]?
    var modelId: Int64?
    var fallbackModelId: Int64?
    let available: Bool?

    var id: String { featureCode ?? UUID().uuidString }

    enum Selection { case primary(Int64?), fallback(Int64?) }

    func selecting(_ selection: Selection) -> Self {
        var next = self
        switch selection {
        case .primary(let id):
            next.modelId = id
            if id == fallbackModelId { next.fallbackModelId = nil }
        case .fallback(let id):
            if id != modelId || id == nil { next.fallbackModelId = id }
        }
        return next
    }
}

private struct SettingsAiStatus: Decodable {
    let enabled: Bool?
}

private struct SettingsAiToggleRequest: Encodable {
    let enabled: Bool
}

private struct SettingsAiModelRequest: Encodable {
    let name: String
    let type: String
    let provider: String
    let baseUrl: String
    let apiKey: String?
    let secretKey: String?
    let model: String
    let timeoutMs: String
    let chatRounds: String
    let chatMaxTokens: String
    let chatTemperature: String
    let chatProtocol: String
    let chatThinking: String
    let chatEffort: String

    enum CodingKeys: String, CodingKey { case name, type, provider, baseUrl, apiKey, secretKey, model, timeoutMs, chatRounds, chatMaxTokens, chatTemperature, chatProtocol, chatThinking, chatEffort }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode(name, forKey: .name)
        try container.encode(type, forKey: .type)
        try container.encode(provider, forKey: .provider)
        try container.encode(baseUrl, forKey: .baseUrl)
        if let apiKey, !apiKey.isEmpty { try container.encode(apiKey, forKey: .apiKey) }
        if let secretKey, !secretKey.isEmpty { try container.encode(secretKey, forKey: .secretKey) }
        try container.encode(model, forKey: .model)
        try container.encode(timeoutMs, forKey: .timeoutMs)
        try container.encode(chatRounds, forKey: .chatRounds)
        try container.encode(chatMaxTokens, forKey: .chatMaxTokens)
        try container.encode(chatTemperature, forKey: .chatTemperature)
        try container.encode(chatProtocol, forKey: .chatProtocol)
        try container.encode(chatThinking, forKey: .chatThinking)
        try container.encode(chatEffort, forKey: .chatEffort)
    }
}

private struct SettingsAiBindRequest: Encodable {
    let modelId: Int64?
    let fallbackModelId: Int64?

    enum CodingKeys: String, CodingKey { case modelId, fallbackModelId }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        if let modelId { try container.encode(modelId, forKey: .modelId) } else { try container.encodeNil(forKey: .modelId) }
        if let fallbackModelId { try container.encode(fallbackModelId, forKey: .fallbackModelId) } else { try container.encodeNil(forKey: .fallbackModelId) }
    }
}

private struct SettingsAiModelForm {
    var id: Int64?
    var name = ""
    var type = "LLM"
    var provider = "OPENAI"
    var baseUrl = ""
    var apiKey = ""
    var secretKey = ""
    var model = ""
    var timeoutMs = ""
    var chatRounds = ""
    var chatMaxTokens = ""
    var chatTemperature = ""
    var chatProtocol = "CHAT"
    var chatThinking = "DEFAULT"
    var chatEffort = "MEDIUM"
    var apiKeySet = false
    var secretKeySet = false
}

struct SettingsAiPanel: View {
    @Environment(AppEnvironment.self) private var env

    @State private var models: [SettingsAiModel] = []
    @State private var features: [SettingsAiFeature] = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var infoMessage: String?
    @State private var assistantEnabled: Bool?
    @State private var assistantSaving = false
    @State private var photoCaptionEnabled: Bool?
    @State private var photoCaptionSaving = false
    @State private var blogCoverEnabled: Bool?
    @State private var blogCoverSaving = false
    @State private var showModelSheet = false
    @State private var savingModel = false
    @State private var modelForm = SettingsAiModelForm()
    @State private var pendingProbe: SettingsAiModel?
    @State private var probingId: Int64?
    @State private var pendingDelete: SettingsAiModel?
    @State private var bindingFeature: String?

    private var canManage: Bool {
        env.session.user?.role == "OWNER" || (env.session.user?.permissions?.contains("family:manage") ?? false)
    }

    var body: some View {
        let palette = env.theme.palette
        LazyVStack(alignment: .leading, spacing: 14) {
            if let errorText {
                ErrorBanner(message: errorText) { Task { await load() } }
            }
            if let infoMessage, !infoMessage.isEmpty {
                SettingsInfoBanner(text: infoMessage)
            }
            SettingsSectionCard(title: "家庭 AI 配置(模型池 + 功能绑定)") {
                if !canManage {
                    SettingsTipText(text: "仅家长可编辑 AI 配置。")
                } else if loading && models.isEmpty && features.isEmpty {
                    LoadingBlock()
                } else {
                    toggleRow(
                        title: "启用本家庭的 AI 助手",
                        value: assistantEnabled,
                        saving: assistantSaving,
                        palette: palette
                    ) { value in
                        await setAssistantToggle(value)
                    }
                    toggleRow(
                        title: "为新上传照片自动生成标题描述",
                        value: photoCaptionEnabled,
                        saving: photoCaptionSaving,
                        palette: palette
                    ) { value in
                        await setPhotoCaptionToggle(value)
                    }
                    toggleRow(
                        title: "允许博客使用 AI 生成封面",
                        value: blogCoverEnabled,
                        saving: blogCoverSaving,
                        palette: palette
                    ) { value in
                        await setBlogCoverToggle(value)
                    }

                    Rectangle().fill(palette.line).frame(height: 1).padding(.vertical, 2)

                    HStack {
                        Text("模型池")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(palette.text)
                        Spacer()
                        SettingsInlineButton(title: "添加模型", icon: "plus") {
                            modelForm = SettingsAiModelForm()
                            showModelSheet = true
                        }
                    }
                    if models.isEmpty {
                        SettingsTipText(text: "还没有模型，点击「添加模型」开始配置。")
                    } else {
                        VStack(spacing: 8) {
                            ForEach(models) { item in
                                modelRow(item, palette: palette)
                            }
                        }
                    }

                    Rectangle().fill(palette.line).frame(height: 1).padding(.vertical, 2)

                    Text("功能绑定")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                    ForEach(features) { feature in
                        featureRow(feature, palette: palette)
                    }
                }
            }
        }
        .task { await load() }
        .sheet(isPresented: $showModelSheet) {
            modelEditorSheet
        }
        .confirmationDialog("向已保存的模型发送简短请求，可能产生费用，不会发送聊天记录。", isPresented: Binding(get: { pendingProbe != nil }, set: { if !$0 { pendingProbe = nil } }), titleVisibility: .visible, presenting: pendingProbe) { model in
            Button("测试连接") { Task { await probeModel(model) } }
            Button("取消", role: .cancel) {}
        }
        .confirmationDialog("删除该模型后,绑定它的功能将变为未配置(停用)。确定删除?", isPresented: Binding(get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } }), titleVisibility: .visible) {
            Button("删除", role: .destructive) {
                if let target = pendingDelete { Task { await deleteModel(target) } }
            }
            Button("取消", role: .cancel) {}
        }
    }

    private func toggleRow(title: String, value: Bool?, saving: Bool, palette: ThemePalette, onChange: @escaping (Bool) async -> Void) -> some View {
        HStack(alignment: .center, spacing: 10) {
            Text(title)
                .font(.system(size: 14, weight: .medium))
                .foregroundStyle(palette.text)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 8)
            if saving {
                ProgressView().controlSize(.small)
            }
            Toggle("", isOn: Binding(get: { value == true }, set: { next in
                Task { await onChange(next) }
            }))
            .labelsHidden()
            .tint(palette.brand)
            .disabled(value == nil || saving)
        }
        .padding(.vertical, 2)
    }

    private func modelRow(_ item: SettingsAiModel, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 6) {
                Text(item.name ?? "未命名模型")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                TagChip(text: typeLabel(item.type), tint: palette.brand)
                if item.provider == "BAIDU" {
                    TagChip(text: "百度短语音", tint: palette.accent)
                } else if item.builtin == true {
                    TagChip(text: "内置", tint: palette.textTertiary)
                }
                Spacer(minLength: 0)
                if item.builtin != true {
                    Button {
                        modelForm = SettingsAiModelForm(
                            id: item.rawId,
                            name: item.name ?? "",
                            type: item.type ?? "LLM",
                            provider: item.provider ?? "OPENAI",
                            baseUrl: item.baseUrl ?? "",
                            apiKey: "",
                            secretKey: "",
                            model: item.model ?? "",
                            timeoutMs: item.timeoutInt.map(String.init) ?? "",
                            chatRounds: item.chatRounds.map { String($0) } ?? "",
                            chatMaxTokens: item.chatMaxTokens.map { String($0) } ?? "",
                            chatTemperature: item.chatTemperature.map { String($0) } ?? "",
                            chatProtocol: item.chatProtocol ?? "CHAT",
                            chatThinking: item.chatThinking ?? "DEFAULT",
                            chatEffort: item.chatEffort ?? "MEDIUM",
                            apiKeySet: item.apiKeySet ?? false,
                            secretKeySet: item.secretKeySet ?? false
                        )
                        showModelSheet = true
                    } label: {
                        Image(systemName: "pencil")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(palette.brand)
                            .frame(width: 28, height: 28)
                    }
                    .buttonStyle(.plain)
                    Button {
                        pendingDelete = item
                    } label: {
                        Image(systemName: "trash")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(palette.danger)
                            .frame(width: 28, height: 28)
                    }
                    .buttonStyle(.plain)
                }
            }
            if item.type == "LLM" && canManage {
                Button(probingId == item.id ? "连接测试中…" : "测试连接") { pendingProbe = item }
                    .disabled(probingId != nil)
            }
            Text("\(item.model ?? "—") · \(item.baseUrl?.isEmpty == false ? (item.baseUrl ?? "") : "默认地址")")
                .font(.caption)
                .foregroundStyle(palette.textSecondary)
                .lineLimit(1)
        }
        .padding(10)
        .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }

    private func featureRow(_ feature: SettingsAiFeature, palette: ThemePalette) -> some View {
        let code = feature.featureCode ?? ""
        let candidates = models.filter { (feature.modelTypes ?? []).contains($0.type ?? "") }
        let fallbackCandidates = candidates.filter { $0.rawId != feature.modelId }
        return VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 6) {
                Text(featureTitle(code))
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 4)
                if bindingFeature == code {
                    ProgressView().controlSize(.small)
                }
                Image(systemName: feature.available == true ? "checkmark.circle.fill" : "xmark.circle")
                    .foregroundStyle(feature.available == true ? palette.green : palette.textTertiary)
                    .font(.system(size: 15))
                    .accessibilityLabel(feature.available == true ? "可用" : "未配置")
            }
            HStack(spacing: 8) {
                IhomyMenu("主模型") {
                    IhomyMenuButton("未选择(该功能停用)") {
                        Task { await bindFeature(code, .primary(nil)) }
                    }
                    ForEach(candidates) { item in
                        IhomyMenuButton("\(item.name ?? "模型") (\(item.model ?? ""))") {
                            Task { await bindFeature(code, .primary(item.rawId)) }
                        }
                    }
                } label: {
                    pickerLabel(selectedModelText(feature.modelId, models: models, placeholder: "未选择(该功能停用)"), palette: palette)
                }
                IhomyMenu("兜底模型") {
                    IhomyMenuButton("兜底模型(可选)") {
                        Task { await bindFeature(code, .fallback(nil)) }
                    }
                    ForEach(fallbackCandidates) { item in
                        IhomyMenuButton("\(item.name ?? "模型") (\(item.model ?? ""))") {
                            Task { await bindFeature(code, .fallback(item.rawId)) }
                        }
                    }
                } label: {
                    pickerLabel(selectedModelText(feature.fallbackModelId, models: models, placeholder: "兜底模型(可选)"), palette: palette)
                }
            }
            .disabled(loading || bindingFeature != nil)
        }
        .padding(10)
        .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }

    private func pickerLabel(_ text: String, palette: ThemePalette) -> some View {
        HStack(spacing: 4) {
            Text(text)
                .font(.system(size: 12))
                .foregroundStyle(palette.text)
                .lineLimit(1)
            Spacer(minLength: 0)
            Image(systemName: "chevron.up.chevron.down")
                .font(.system(size: 9))
                .foregroundStyle(palette.textTertiary)
        }
        .padding(.horizontal, 9)
        .frame(height: 34)
        .frame(maxWidth: .infinity)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    private var modelEditorSheet: some View {
        let palette = env.theme.palette
        return NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    if let errorText {
                        ErrorBanner(message: errorText) { self.errorText = nil }
                    }
                    SettingsFormLabel(text: "模型名称")
                    TextField("如 GLM 快模型", text: $modelForm.name)
                        .font(.subheadline)
                        .ihomyField(palette: palette)

                    SettingsFormLabel(text: "类型")
                    SettingsSegmentedPicker(options: [("语言模型", "LLM"), ("图片模型", "IMAGE"), ("语音模型", "ASR")], selection: Binding(get: { modelForm.type }, set: { value in
                        modelForm.type = value
                        if value != "ASR" { modelForm.provider = "OPENAI" }
                    }))

                    if modelForm.type == "ASR" {
                        SettingsFormLabel(text: "协议/服务商")
                        SettingsSegmentedPicker(options: [("OpenAI 兼容", "OPENAI"), ("百度短语音", "BAIDU")], selection: $modelForm.provider)
                    }

                    SettingsFormLabel(text: modelForm.provider == "BAIDU" ? "识别接口地址(百度 server_api)" : "服务地址（含版本号，如 /v1）")
                    TextField(modelForm.provider == "BAIDU" ? "https://vop.baidu.com/server_api" : "https://api.deepseek.com", text: $modelForm.baseUrl)
                        .font(.subheadline)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .ihomyField(palette: palette)

                    SettingsFormLabel(text: "API Key")
                    SecureField(modelForm.apiKeySet ? "已配置,留空保留原值" : "必填", text: $modelForm.apiKey)
                        .font(.subheadline)
                        .ihomyField(palette: palette)

                    if modelForm.provider == "BAIDU" {
                        SettingsFormLabel(text: "Secret Key")
                        SecureField(modelForm.secretKeySet ? "已配置,留空保留原值" : "百度 Secret Key(换 access_token)", text: $modelForm.secretKey)
                            .font(.subheadline)
                            .ihomyField(palette: palette)
                    }

                    SettingsFormLabel(text: "模型标识")
                    TextField(modelForm.provider == "BAIDU" ? "dev_pid 如 1537(普通话)" : "如 deepseek-chat", text: $modelForm.model)
                        .font(.subheadline)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .ihomyField(palette: palette)

                    if modelForm.type == "LLM" {
                        IhomyChoiceField("聊天协议", selection: $modelForm.chatProtocol, options: [
                            ("CHAT", "OpenAI Chat Completions"), ("RESPONSES", "OpenAI Responses"),
                            ("ANTHROPIC", "Anthropic Messages"), ("QWEN", "Qwen / vLLM"), ("DEEPSEEK", "DeepSeek")
                        ], showsTitle: true)
                        IhomyChoiceField("思考模式", selection: $modelForm.chatThinking, options: [
                            ("DEFAULT", "跟随模型"), ("OFF", "关闭"), ("ON", "开启")
                        ], showsTitle: true)
                        if modelForm.chatThinking == "ON" && !["QWEN", "DEEPSEEK"].contains(modelForm.chatProtocol) {
                            IhomyChoiceField("推理等级", selection: $modelForm.chatEffort, options: [
                                ("LOW", "低"), ("MEDIUM", "中"), ("HIGH", "高")
                            ], showsTitle: true)
                        }
                        SettingsFormLabel(text: "聊天历史轮数（默认 6）")
                        TextField("0–12，留空用默认值", text: $modelForm.chatRounds)
                            .keyboardType(.numberPad)
                            .ihomyField(palette: palette)
                        SettingsFormLabel(text: "聊天最大输出 Token")
                        TextField("1–32768，留空用默认值", text: $modelForm.chatMaxTokens)
                            .keyboardType(.numberPad)
                            .ihomyField(palette: palette)
                        SettingsFormLabel(text: "聊天温度（0–2）")
                        TextField("0–2，留空用默认值", text: $modelForm.chatTemperature)
                            .keyboardType(.decimalPad)
                            .ihomyField(palette: palette)
                    }
                    SettingsFormLabel(text: "调用超时(毫秒)")
                    TextField("缺省 30000", text: $modelForm.timeoutMs)
                        .font(.subheadline)
                        .keyboardType(.numberPad)
                        .ihomyField(palette: palette)
                }
                .padding(16)
            }
            .ihomyPageBackground(palette)
            .navigationTitle(modelForm.id == nil ? "添加模型" : "编辑")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { showModelSheet = false }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(savingModel ? "保存中…" : "保存") { Task { await saveModel() } }
                        .disabled(savingModel)
                }
            }
        }
        .presentationDetents([.large])
    }

    private func setAssistantToggle(_ value: Bool) async {
        guard !assistantSaving else { return }
        assistantSaving = true
        errorText = nil
        defer { assistantSaving = false }
        do {
            try await env.api.putVoid("/ai/assistant/settings", body: SettingsAiToggleRequest(enabled: value))
            assistantEnabled = value
            infoMessage = "已保存"
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func setPhotoCaptionToggle(_ value: Bool) async {
        guard !photoCaptionSaving else { return }
        photoCaptionSaving = true
        errorText = nil
        defer { photoCaptionSaving = false }
        do {
            try await env.api.putVoid("/photo/ai-caption/settings", body: SettingsAiToggleRequest(enabled: value))
            photoCaptionEnabled = value
            infoMessage = "已保存"
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func setBlogCoverToggle(_ value: Bool) async {
        guard !blogCoverSaving else { return }
        blogCoverSaving = true
        errorText = nil
        defer { blogCoverSaving = false }
        do {
            try await env.api.putVoid("/blog/ai-cover/settings", body: SettingsAiToggleRequest(enabled: value))
            blogCoverEnabled = value
            infoMessage = "已保存"
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func saveModel() async {
        let name = modelForm.name.trimmingCharacters(in: .whitespacesAndNewlines)
        let model = modelForm.model.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty, !model.isEmpty else {
            errorText = "请填写模型名称、类型与模型标识"
            return
        }
        guard !savingModel else { return }
        savingModel = true
        errorText = nil
        defer { savingModel = false }
        var baseUrl = modelForm.baseUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        if modelForm.provider == "BAIDU" && baseUrl.isEmpty { baseUrl = "https://vop.baidu.com/server_api" }
        let timeout = modelForm.timeoutMs.trimmingCharacters(in: .whitespacesAndNewlines)
        let request = SettingsAiModelRequest(
            name: name,
            type: modelForm.type,
            provider: modelForm.provider,
            baseUrl: baseUrl,
            apiKey: modelForm.apiKey.isEmpty ? nil : modelForm.apiKey,
            secretKey: modelForm.secretKey.isEmpty ? nil : modelForm.secretKey,
            model: model,
            timeoutMs: timeout,
            chatRounds: modelForm.chatRounds,
            chatMaxTokens: modelForm.chatMaxTokens,
            chatTemperature: modelForm.chatTemperature.replacingOccurrences(of: ",", with: "."),
            chatProtocol: modelForm.chatProtocol,
            chatThinking: modelForm.chatThinking,
            chatEffort: modelForm.chatEffort
        )
        do {
            if let id = modelForm.id {
                try await env.api.putVoid("/ai/models/\(id)", body: request)
            } else {
                try await env.api.postVoid("/ai/models", body: request)
            }
            showModelSheet = false
            infoMessage = "已保存"
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private struct ProbeResult: Decodable { let elapsedMs: Int }

    private func probeModel(_ item: SettingsAiModel) async {
        guard probingId == nil else { return }
        probingId = item.id
        defer { probingId = nil }
        errorText = nil
        infoMessage = nil
        do {
            let result: ProbeResult = try await env.api.post("/ai/models/\(item.id)/probe", body: [String:String]())
            infoMessage = "连接成功 · \(result.elapsedMs) ms"
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func deleteModel(_ item: SettingsAiModel) async {
        pendingDelete = nil
        errorText = nil
        do {
            try await env.api.deleteVoid("/ai/models/\(item.id)")
            infoMessage = "模型已删除"
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func bindFeature(_ code: String, _ selection: SettingsAiFeature.Selection) async {
        guard !loading, bindingFeature == nil, !code.isEmpty,
              let current = features.first(where: { $0.featureCode == code }) else { return }
        let next = current.selecting(selection)
        guard next.modelId != current.modelId || next.fallbackModelId != current.fallbackModelId else { return }
        let generation = env.session.sessionGeneration
        bindingFeature = code
        errorText = nil
        infoMessage = nil
        defer { bindingFeature = nil }
        do {
            try await env.api.putVoid("/ai/features/\(code)", body: SettingsAiBindRequest(modelId: next.modelId, fallbackModelId: next.fallbackModelId))
            guard generation == env.session.sessionGeneration else { return }
            if let index = features.firstIndex(where: { $0.featureCode == code }) { features[index] = next }
            infoMessage = "已保存"
            await load()
        } catch {
            guard generation == env.session.sessionGeneration else { return }
            errorText = apiMessage(error)
        }
    }

    private func load() async {
        guard env.session.state == .authenticated, canManage else { return }
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            async let modelsTask: [SettingsAiModel] = env.api.get("/ai/models")
            async let featuresTask: [SettingsAiFeature] = env.api.get("/ai/features")
            async let statusTask: SettingsAiStatus = env.api.get("/ai/assistant/status")
            async let captionTask: SettingsAiStatus = env.api.get("/photo/ai-caption")
            async let coverTask: SettingsAiStatus = env.api.get("/blog/ai-cover")
            let (loadedModels, loadedFeatures, status, caption, cover) = try await (modelsTask, featuresTask, statusTask, captionTask, coverTask)
            models = loadedModels
            features = loadedFeatures
            assistantEnabled = status.enabled
            photoCaptionEnabled = caption.enabled ?? false
            blogCoverEnabled = cover.enabled ?? false
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func selectedModelText(_ id: Int64?, models: [SettingsAiModel], placeholder: String) -> String {
        guard let id, let found = models.first(where: { $0.rawId == id }) else { return placeholder }
        return "\(found.name ?? "模型") (\(found.model ?? ""))"
    }

    private func typeLabel(_ type: String?) -> String {
        switch type {
        case "IMAGE": return "图片模型"
        case "ASR": return "语音模型"
        case "LOCAL": return "本地规则"
        default: return "语言模型"
        }
    }

    private func featureTitle(_ code: String) -> String {
        switch code {
        case "ITEM_FIND": return "物品寻找"
        case "ITEM_PUT": return "物品放物"
        case "CHAT": return "AI 对话"
        case "IMAGE": return "图片生成"
        case "WEATHER_IMAGE": return "天气生图"
        case "ASR": return "语音识别"
        case "OSS_UPGRADE_EVAL": return "升级评估"
        case "ASSISTANT": return "AI 助手"
        case "PHOTO_CAPTION": return "照片看图"
        default: return code
        }
    }
}

// MARK: - 家庭数据导出

struct SettingsBackupJob: Decodable, Identifiable {
    let rawId: Int64?
    let startedAt: String?
    let sizeBytes: Double?
    let fileCount: Int?
    let status: String?
    let message: String?

    var id: Int64 { rawId ?? 0 }
    enum CodingKeys: String, CodingKey { case rawId = "id", startedAt, sizeBytes, fileCount, status, message }
}

private struct SettingsBackupJobsResponse: Decodable {
    let records: [SettingsBackupJob]?
}

struct SettingsBackupPanel: View {
    @Environment(AppEnvironment.self) private var env

    @State private var jobs: [SettingsBackupJob] = []
    @State private var loading = false
    @State private var creating = false
    @State private var errorText: String?
    @State private var infoMessage: String?
    @State private var exportingId: Int64?
    @State private var exportURL: URL?
    @State private var confirmCreate = false
    @State private var pendingDelete: SettingsBackupJob?
    @State private var pollTask: Task<Void, Never>?

    private var canManage: Bool {
        env.session.user?.role == "OWNER" || (env.session.user?.permissions?.contains("family:manage") ?? false)
    }

    private var running: Bool { jobs.contains { $0.status == "RUNNING" } }

    var body: some View {
        let palette = env.theme.palette
        LazyVStack(alignment: .leading, spacing: 14) {
            if let errorText {
                ErrorBanner(message: errorText) { Task { await load() } }
            }
            if let infoMessage, !infoMessage.isEmpty {
                SettingsInfoBanner(text: infoMessage)
            }
            SettingsSectionCard(title: "家庭数据导出") {
                SettingsInfoBanner(text: "包里包含:家庭成员与账号关系、全部内容记录(博客/日记/照片/视频/愿望/图书/记账/日程等)、被这些记录引用的上传文件,以及一份恢复说明。不包含系统级配置与其他家庭的数据。")
                if !canManage {
                    SettingsTipText(text: "仅家长可导出家庭数据。")
                } else {
                    HStack(spacing: 8) {
                        SettingsInlineButton(title: "生成数据包", icon: "shippingbox") {
                            confirmCreate = true
                        }
                        SettingsInlineButton(title: "刷新", icon: "arrow.clockwise") {
                            Task { await load() }
                        }
                        if running {
                            Text("正在生成,完成后可在列表中下载…")
                                .font(.caption)
                                .foregroundStyle(palette.textSecondary)
                        }
                        Spacer(minLength: 0)
                    }
                    if let exportURL {
                        ShareLink(item: exportURL) {
                            Label("保存/分享已下载的数据包", systemImage: "square.and.arrow.up")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(palette.brand)
                        }
                    }
                    if loading && jobs.isEmpty {
                        LoadingBlock()
                    } else if jobs.isEmpty {
                        EmptyStateView(icon: "shippingbox", title: "还没有导出记录", message: nil)
                    } else {
                        VStack(spacing: 8) {
                            ForEach(jobs) { job in
                                jobRow(job, palette: palette)
                            }
                        }
                    }
                    SettingsTipText(text: "恢复方式:下载后按包内的 RESTORE.md 在服务器上导入;站内不提供直接覆盖恢复,避免误操作。导出包由运维按保留策略清理,重要的请下载到本地保存。")
                }
            }
        }
        .task {
            await load()
            if running { startPolling() }
        }
        .onDisappear { pollTask?.cancel() }
        .confirmationDialog("将把本家庭的数据库记录与引用文件打包,数据较多时需要几分钟。确定现在生成吗?", isPresented: $confirmCreate, titleVisibility: .visible) {
            Button("生成数据包") { Task { await create() } }
            Button("取消", role: .cancel) {}
        }
        .confirmationDialog("删除后该数据包无法再下载,确定删除吗?", isPresented: Binding(get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } }), titleVisibility: .visible) {
            Button("删除", role: .destructive) {
                if let job = pendingDelete { Task { await delete(job) } }
            }
            Button("取消", role: .cancel) {}
        }
    }

    private func jobRow(_ job: SettingsBackupJob, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 8) {
                Text(IhomyFormat.dateTime(job.startedAt) ?? "—")
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.text)
                TagChip(text: statusLabel(job.status), tint: statusTint(job.status, palette: palette))
                Spacer(minLength: 4)
                if exportingId == job.id {
                    ProgressView().controlSize(.small)
                } else if job.status == "SUCCESS" {
                    Button {
                        Task { await download(job) }
                    } label: {
                        Image(systemName: "arrow.down.circle")
                            .font(.system(size: 16))
                            .foregroundStyle(palette.brand)
                            .frame(width: 30, height: 30)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("下载")
                }
                if job.status != "RUNNING" {
                    Button {
                        pendingDelete = job
                    } label: {
                        Image(systemName: "trash")
                            .font(.system(size: 14))
                            .foregroundStyle(palette.danger)
                            .frame(width: 30, height: 30)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("删除")
                }
            }
            HStack(spacing: 10) {
                Text(SettingsFormat.bytes(job.sizeBytes))
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)
                Text("\(job.fileCount ?? 0) 个文件")
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)
            }
            if let message = job.message, !message.isEmpty {
                Text(message)
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(2)
            }
        }
        .padding(10)
        .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }

    private func statusLabel(_ status: String?) -> String {
        switch status {
        case "RUNNING": return "生成中"
        case "SUCCESS": return "已完成"
        case "FAILED": return "失败"
        case "PURGED": return "已清理"
        default: return status ?? "未知"
        }
    }

    private func statusTint(_ status: String?, palette: ThemePalette) -> Color {
        switch status {
        case "SUCCESS": return palette.green
        case "FAILED": return palette.danger
        case "RUNNING": return palette.warning
        default: return palette.textTertiary
        }
    }

    private func load() async {
        guard env.session.state == .authenticated, canManage else { return }
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            let data: SettingsBackupJobsResponse = try await env.api.get("/backup/jobs", query: [
                URLQueryItem(name: "current", value: "1"),
                URLQueryItem(name: "size", value: "10")
            ])
            jobs = data.records ?? []
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func create() async {
        guard !creating else { return }
        creating = true
        errorText = nil
        defer { creating = false }
        do {
            try await env.api.postVoid("/backup/jobs", body: SettingsAdminEmptyBody())
            infoMessage = "已开始生成,完成后可在列表下载"
            await load()
            startPolling()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func download(_ job: SettingsBackupJob) async {
        exportingId = job.id
        errorText = nil
        defer { exportingId = nil }
        do {
            let data = try await SettingsRawClient.data(env: env, path: "/backup/jobs/\(job.id)/download")
            let url = FileManager.default.temporaryDirectory.appendingPathComponent("ihomy-family-\(job.id).zip")
            try data.write(to: url, options: .atomic)
            exportURL = url
            infoMessage = "数据包已下载,可点击「保存/分享已下载的数据包」导出"
        } catch {
            errorText = "下载失败:\(apiMessage(error))"
        }
    }

    private func delete(_ job: SettingsBackupJob) async {
        pendingDelete = nil
        errorText = nil
        do {
            try await env.api.deleteVoid("/backup/jobs/\(job.id)")
            infoMessage = "已删除数据包"
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func startPolling() {
        pollTask?.cancel()
        pollTask = Task {
            for _ in 0..<120 {
                if Task.isCancelled { return }
                try? await Task.sleep(nanoseconds: 5_000_000_000)
                if Task.isCancelled { return }
                await load()
                if !running { return }
            }
        }
    }
}
