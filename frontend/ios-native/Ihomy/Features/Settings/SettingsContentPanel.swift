import SwiftUI

private struct SettingsContentEmptyBody: Encodable {}

// MARK: - 天气模型

struct SettingsWeatherLocation: Decodable, Identifiable {
    let rawId: SettingsJSONValue?
    let name: String?
    let adm1: String?
    let latRaw: SettingsJSONValue?
    let lngRaw: SettingsJSONValue?

    var id: String { rawId?.stringValue ?? "\(name ?? "")|\(adm1 ?? "")" }
    var lat: Double? { latRaw?.doubleValue }
    var lng: Double? { lngRaw?.doubleValue }
    enum CodingKeys: String, CodingKey { case rawId = "id", name, adm1, latRaw = "lat", lngRaw = "lng" }
}

private struct SettingsWeatherAlertPush: Decodable {
    let enabled: Bool?
}

struct SettingsWeatherCredential: Decodable, Identifiable {
    let rawId: Int64?
    let name: String?
    let env: String?
    let provider: String?
    let apiHost: String?
    let projectId: String?
    let keyId: String?
    let remark: String?
    let status: Int?
    let apiKeySet: Bool?
    let privateKeySet: Bool?
    let publicKeySet: Bool?

    var id: Int64 { rawId ?? 0 }
    enum CodingKeys: String, CodingKey {
        case rawId = "id", name, env, provider, apiHost, projectId, keyId, remark, status, apiKeySet, privateKeySet, publicKeySet
    }
}

extension Notification.Name {
    static let ihomyWeatherLocationChanged = Notification.Name("ihomy.weather.locationChanged")
}

struct SettingsWeatherRegionRequest: Encodable {
    let weatherCity: String?
    let weatherLat: Double?
    let weatherLng: Double?

    enum CodingKeys: String, CodingKey { case weatherCity, weatherLat, weatherLng }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        if let weatherCity { try container.encode(weatherCity, forKey: .weatherCity) } else { try container.encodeNil(forKey: .weatherCity) }
        if let weatherLat { try container.encode(weatherLat, forKey: .weatherLat) } else { try container.encodeNil(forKey: .weatherLat) }
        if let weatherLng { try container.encode(weatherLng, forKey: .weatherLng) } else { try container.encodeNil(forKey: .weatherLng) }
    }
}

private struct SettingsWeatherCredentialRequest: Encodable {
    let name: String
    let env: String
    let provider: String
    let remark: String
    let apiHost: String?
    let projectId: String?
    let keyId: String?
    let privateKey: String?
    let publicKey: String?
    let apiKey: String?

    enum CodingKeys: String, CodingKey { case name, env, provider, remark, apiHost, projectId, keyId, privateKey, publicKey, apiKey }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode(name, forKey: .name)
        try container.encode(env, forKey: .env)
        try container.encode(provider, forKey: .provider)
        try container.encode(remark, forKey: .remark)
        if let apiHost { try container.encode(apiHost, forKey: .apiHost) }
        if let projectId { try container.encode(projectId, forKey: .projectId) }
        if let keyId { try container.encode(keyId, forKey: .keyId) }
        if let privateKey, !privateKey.isEmpty { try container.encode(privateKey, forKey: .privateKey) }
        if let publicKey, !publicKey.isEmpty { try container.encode(publicKey, forKey: .publicKey) }
        if let apiKey, !apiKey.isEmpty { try container.encode(apiKey, forKey: .apiKey) }
    }
}

private struct SettingsWeatherCredentialForm {
    var id: Int64?
    var name = ""
    var env = "prod"
    var provider = "QWEATHER"
    var apiHost = ""
    var projectId = ""
    var keyId = ""
    var privateKey = ""
    var publicKey = ""
    var apiKey = ""
    var remark = ""
    var privateKeySet = false
    var publicKeySet = false
    var apiKeySet = false
}

// MARK: - 首页内容面板

struct SettingsContentPanel: View {
    @Environment(AppEnvironment.self) private var env

    @State private var imageOn = true
    @State private var knowledgeOn = true
    @State private var knowledgeTypes: Set<String> = ["history", "life"]
    @State private var dailyInfo: String?
    @State private var confirmResetLayout = false
    @State private var layoutInfo: String?

    @State private var weatherCity = ""
    @State private var weatherLat: Double?
    @State private var weatherLng: Double?
    @State private var weatherLoading = false
    @State private var savingWeather = false
    @State private var alertPushEnabled = true
    @State private var savingAlertPush = false
    @State private var showLocationPicker = false
    @State private var creds: [SettingsWeatherCredential] = []
    @State private var credLoading = false
    @State private var showCredSheet = false
    @State private var credForm = SettingsWeatherCredentialForm()
    @State private var savingCred = false
    @State private var pendingDeleteCred: SettingsWeatherCredential?
    @State private var pendingDefaultCred: SettingsWeatherCredential?
    @State private var weatherError: String?
    @State private var weatherInfo: String?

    private var canManageFamily: Bool {
        env.session.user?.role == "OWNER" || (env.session.user?.permissions?.contains("family:manage") ?? false)
    }

    private let knowledgeOptions: [(String, String)] = [
        ("history", "历史"), ("science", "科学"), ("literature", "文学"), ("life", "生活")
    ]

    var body: some View {
        let palette = env.theme.palette
        LazyVStack(alignment: .leading, spacing: 14) {
            dailyCard(palette: palette).id("daily")
            layoutCard(palette: palette)
            if canManageFamily {
                weatherRegionCard(palette: palette).id("weather")
                weatherCredCard(palette: palette)
            }
        }
        .task {
            loadDaily()
            await loadWeather()
        }
        .confirmationDialog("确定恢复首页与浮窗的默认位置和大小?当前自定义布局将被清除。", isPresented: $confirmResetLayout, titleVisibility: .visible) {
            Button("恢复默认", role: .destructive) { resetPanelLayout() }
            Button("取消", role: .cancel) {}
        }
        .sheet(isPresented: $showLocationPicker) {
            SettingsWeatherLocationPicker { location in
                Task { await saveRegion(city: location.name ?? "", lat: location.lat, lng: location.lng) }
            }
        }
        .sheet(isPresented: $showCredSheet) {
            credEditorSheet
        }
        .confirmationDialog("设为默认后,其他凭证将自动变为备用,确定?", isPresented: Binding(get: { pendingDefaultCred != nil }, set: { if !$0 { pendingDefaultCred = nil } }), titleVisibility: .visible) {
            Button("设为默认") {
                if let cred = pendingDefaultCred { Task { await enableCred(cred) } }
            }
            Button("取消", role: .cancel) {}
        }
        .confirmationDialog("确定删除该凭证?删除后不可恢复。", isPresented: Binding(get: { pendingDeleteCred != nil }, set: { if !$0 { pendingDeleteCred = nil } }), titleVisibility: .visible) {
            Button("删除", role: .destructive) {
                if let cred = pendingDeleteCred { Task { await deleteCred(cred) } }
            }
            Button("取消", role: .cancel) {}
        }
    }

    // MARK: - 每日内容

    private func dailyCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "每日内容") {
            if let dailyInfo {
                SettingsInfoBanner(text: dailyInfo)
            }
            SettingsToggleCard(title: "显示每日一图", isOn: $imageOn)
            SettingsToggleCard(title: "显示每日知识", isOn: $knowledgeOn)
            SettingsFormLabel(text: "知识类型与方向")
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 110), spacing: 8)], alignment: .leading, spacing: 8) {
                ForEach(knowledgeOptions.indices, id: \.self) { index in
                    let key = knowledgeOptions[index].0
                    let label = knowledgeOptions[index].1
                    let selected = knowledgeTypes.contains(key)
                    Button {
                        if selected {
                            knowledgeTypes.remove(key)
                        } else {
                            knowledgeTypes.insert(key)
                        }
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: selected ? "checkmark.square.fill" : "square")
                                .foregroundStyle(selected ? palette.brand : palette.textTertiary)
                            Text(label)
                                .font(.system(size: 13))
                                .foregroundStyle(palette.text)
                            Spacer(minLength: 0)
                        }
                        .padding(.horizontal, 10)
                        .padding(.vertical, 8)
                        .background(palette.backgroundSecondary.opacity(0.4), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
            }
            SettingsTipText(text: "每日知识只从这些分类出题")
            SettingsActionButton(title: "保存设置") {
                saveDaily()
            }
        }
    }

    private func loadDaily() {
        let stored = SettingsLocalStore.dictionary("ihomy-daily")
        if let value = stored["imageOn"] as? Bool { imageOn = value }
        else if let number = stored["imageOn"] as? NSNumber { imageOn = number.boolValue }
        if let value = stored["knowledgeOn"] as? Bool { knowledgeOn = value }
        else if let number = stored["knowledgeOn"] as? NSNumber { knowledgeOn = number.boolValue }
        if let raw = stored["types"] as? [String] {
            knowledgeTypes = Set(raw)
        }
    }

    private func saveDaily() {
        let ordered = knowledgeOptions.map(\.0).filter { knowledgeTypes.contains($0) }
        let payload: [String: Any] = [
            "imageOn": imageOn,
            "knowledgeOn": knowledgeOn,
            "types": ordered
        ]
        SettingsLocalStore.saveDictionary(payload, key: "ihomy-daily")
        dailyInfo = "每日内容设置已保存"
    }

    // MARK: - 画面布局

    private func layoutCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "画面布局") {
            SettingsTipText(text: "首页与各类浮窗面板的位置、大小都存在这台设备上,摆乱了可以一键恢复默认。")
            if let layoutInfo {
                SettingsInfoBanner(text: layoutInfo)
            }
            SettingsInlineButton(title: "恢复默认画面布局", icon: "arrow.counterclockwise", destructive: true) {
                confirmResetLayout = true
            }
        }
    }

    private func resetPanelLayout() {
        let keys = [
            "ihomy:vinyl:pos",
            "ihomy:music:pos",
            "ihomy:chat:float:v1",
            "ihomy:chat:panel:v1",
            "ihomy:chat:sheet:v1",
            "ihomy:chat:rail:v1",
            "ihomy:chat:rail:w:v1",
            "ihomy:chat:text:v1",
            "ihomy:games:lastRoomGame",
            "ihomy:room:autoReady",
            "ihomy:room:chat:v1",
            "ihomy:mahjong3d:view",
            "ihomy:call:mini:v1",
            "ihomy:last-doing:float:v1",
            "ihomy:last-doing:float:collapsed"
        ]
        let prefixKeys = UserDefaults.standard.dictionaryRepresentation().keys.filter { $0.hasPrefix("ihomy:panel:") }
        SettingsLocalStore.remove(keys + prefixKeys)
        layoutInfo = "画面布局已重置"
    }

    // MARK: - 天气地区与预警

    private func weatherRegionCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "天气地区与预警") {
            if let weatherError {
                ErrorBanner(message: weatherError) { Task { await loadWeather() } }
            }
            if let weatherInfo, !weatherInfo.isEmpty {
                SettingsInfoBanner(text: weatherInfo)
            }
            SettingsFormLabel(text: "天气地区")
            HStack(spacing: 8) {
                Button {
                    showLocationPicker = true
                } label: {
                    HStack {
                        Text(weatherCity.isEmpty ? "搜索城市名(如:济南)" : weatherCity)
                            .font(.subheadline)
                            .foregroundStyle(weatherCity.isEmpty ? palette.textTertiary : palette.text)
                            .lineLimit(1)
                        Spacer()
                        Image(systemName: "magnifyingglass")
                            .foregroundStyle(palette.textSecondary)
                    }
                    .ihomyField(palette: palette)
                }
                .buttonStyle(.plain)
                if !weatherCity.isEmpty {
                    SettingsInlineButton(title: "使用 IP 定位", icon: "location") {
                        Task { await saveRegion(city: nil, lat: nil, lng: nil) }
                    }
                    .disabled(savingWeather)
                }
            }
            SettingsTipText(text: "当前地区: \(weatherCity.isEmpty ? "IP 自动定位" : weatherCity) · 选择城市后自动保存并生效")
            Toggle(isOn: Binding(get: { alertPushEnabled }, set: { value in
                alertPushEnabled = value
                Task { await saveAlertPush(value) }
            })) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("推送到通知铃铛")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(palette.text)
                    SettingsTipText(text: "当地发布气象预警时通知全家人（可能延迟半小时左右）")
                }
            }
            .tint(palette.brand)
            .disabled(savingAlertPush)
        }
    }

    private func loadWeather() async {
        weatherLoading = true
        defer { weatherLoading = false }
        async let familyTask: FamilyInfo? = try? await env.api.get("/family")
        async let alertTask: SettingsWeatherAlertPush? = try? await env.api.get("/family/weather-alert-push")
        let (family, alert) = await (familyTask, alertTask)
        if let family {
            weatherCity = family.weatherCity ?? ""
            weatherLat = family.weatherLat
            weatherLng = family.weatherLng
        }
        alertPushEnabled = alert?.enabled ?? true
        if canManageFamily {
            await loadCreds()
        }
    }

    private func saveRegion(city: String?, lat: Double?, lng: Double?) async {
        guard !savingWeather, canManageFamily else { return }
        let generation = env.session.sessionGeneration
        savingWeather = true
        weatherError = nil
        defer { savingWeather = false }
        do {
            let request = SettingsWeatherRegionRequest(weatherCity: city, weatherLat: lat, weatherLng: lng)
            let _: FamilyInfo = try await env.api.put("/family", body: request)
            guard generation == env.session.sessionGeneration else { return }
            NotificationCenter.default.post(name: .ihomyWeatherLocationChanged, object: env.session.familyScopeKey)
            weatherCity = city ?? ""
            weatherLat = lat
            weatherLng = lng
            weatherInfo = "天气地区已更新"
        } catch {
            guard generation == env.session.sessionGeneration else { return }
            weatherError = apiMessage(error)
        }
    }

    private func saveAlertPush(_ enabled: Bool) async {
        guard !savingAlertPush else { return }
        savingAlertPush = true
        weatherError = nil
        defer { savingAlertPush = false }
        do {
            try await env.api.putVoid(
                "/family/weather-alert-push",
                query: [URLQueryItem(name: "enabled", value: enabled ? "true" : "false")],
                body: SettingsContentEmptyBody()
            )
        } catch {
            alertPushEnabled = !enabled
            weatherError = apiMessage(error)
        }
    }

    // MARK: - 天气 API 凭证

    private func weatherCredCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "天气 API 配置") {
            SettingsTipText(text: "可添加多条，只有默认那条生效；密钥保存后不再显示。")
            HStack {
                Spacer()
                SettingsInlineButton(title: "新增凭证", icon: "plus") {
                    credForm = SettingsWeatherCredentialForm()
                    showCredSheet = true
                }
            }
            if credLoading && creds.isEmpty {
                LoadingBlock()
            } else if creds.isEmpty {
                EmptyStateView(icon: "cloud.sun", title: "暂无凭证", message: "点击「新增凭证」添加")
            } else {
                ForEach(creds) { cred in
                    HStack(spacing: 8) {
                        Text(cred.name ?? "未命名凭证")
                            .font(.system(size: 14, weight: .medium))
                            .foregroundStyle(palette.text)
                            .lineLimit(1)
                        if cred.status == 1 {
                            TagChip(text: "默认", tint: palette.green)
                        }
                        Spacer(minLength: 4)
                        if cred.status != 1 {
                            Button("设为默认") {
                                pendingDefaultCred = cred
                            }
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(palette.brand)
                            .buttonStyle(.plain)
                        }
                        Button {
                            credForm = SettingsWeatherCredentialForm(
                                id: cred.rawId,
                                name: cred.name ?? "",
                                env: cred.env ?? "prod",
                                provider: cred.provider ?? "QWEATHER",
                                apiHost: cred.apiHost ?? "",
                                projectId: cred.projectId ?? "",
                                keyId: cred.keyId ?? "",
                                privateKey: "",
                                publicKey: "",
                                apiKey: "",
                                remark: cred.remark ?? "",
                                privateKeySet: cred.privateKeySet ?? false,
                                publicKeySet: cred.publicKeySet ?? false,
                                apiKeySet: cred.apiKeySet ?? false
                            )
                            showCredSheet = true
                        } label: {
                            Image(systemName: "pencil")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                                .frame(width: 28, height: 28)
                        }
                        .buttonStyle(.plain)
                        Button {
                            pendingDeleteCred = cred
                        } label: {
                            Image(systemName: "trash")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.danger)
                                .frame(width: 28, height: 28)
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(10)
                    .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
            }
        }
    }

    private func loadCreds() async {
        credLoading = true
        defer { credLoading = false }
        do {
            creds = try await env.api.get("/weather/credentials")
        } catch {
            creds = []
        }
    }

    private func enableCred(_ cred: SettingsWeatherCredential) async {
        pendingDefaultCred = nil
        weatherError = nil
        do {
            try await env.api.putVoid("/weather/credentials/\(cred.id)/enable", body: SettingsContentEmptyBody())
            weatherInfo = "已保存"
            await loadCreds()
        } catch {
            weatherError = apiMessage(error)
        }
    }

    private func deleteCred(_ cred: SettingsWeatherCredential) async {
        pendingDeleteCred = nil
        weatherError = nil
        do {
            try await env.api.deleteVoid("/weather/credentials/\(cred.id)")
            weatherInfo = "已删除"
            await loadCreds()
        } catch {
            weatherError = apiMessage(error)
        }
    }

    private var credEditorSheet: some View {
        let palette = env.theme.palette
        let isQ = credForm.provider == "QWEATHER"
        return NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    if let weatherError {
                        ErrorBanner(message: weatherError) { self.weatherError = nil }
                    }
                    SettingsFormLabel(text: "凭证名称")
                    TextField("如:Windows 测试 / Linux 生产", text: $credForm.name)
                        .font(.subheadline)
                        .ihomyField(palette: palette)
                    SettingsFormLabel(text: "环境")
                    SettingsSegmentedPicker(options: [("test", "test"), ("prod", "prod")], selection: $credForm.env)
                    SettingsFormLabel(text: "天气源")
                    SettingsSegmentedPicker(options: [("和风天气", "QWEATHER"), ("OpenWeather", "OPENWEATHER"), ("高德地图", "AMAP")], selection: $credForm.provider)

                    if isQ {
                        SettingsFormLabel(text: "API Host")
                        TextField("如:xxx.qweatherapi.com", text: $credForm.apiHost)
                            .font(.subheadline).textInputAutocapitalization(.never).autocorrectionDisabled()
                            .ihomyField(palette: palette)
                        SettingsFormLabel(text: "项目 ID")
                        TextField("和风控制台的项目 ID(JWT sub)", text: $credForm.projectId)
                            .font(.subheadline).textInputAutocapitalization(.never).autocorrectionDisabled()
                            .ihomyField(palette: palette)
                        SettingsFormLabel(text: "凭证 ID")
                        TextField("和风控制台的凭证 ID(JWT kid)", text: $credForm.keyId)
                            .font(.subheadline).textInputAutocapitalization(.never).autocorrectionDisabled()
                            .ihomyField(palette: palette)
                        SettingsFormLabel(text: "私钥")
                        TextField(credForm.privateKeySet ? "留空保留原私钥" : "Ed25519 私钥 PEM(-----BEGIN PRIVATE KEY-----)", text: $credForm.privateKey, axis: .vertical)
                            .lineLimit(4...8)
                            .font(.caption.monospaced())
                            .textInputAutocapitalization(.never).autocorrectionDisabled()
                            .ihomyField(palette: palette)
                        SettingsFormLabel(text: "公钥(可选)")
                        TextField(credForm.publicKeySet ? "留空保留原公钥" : "Ed25519 公钥 PEM,仅作对照", text: $credForm.publicKey, axis: .vertical)
                            .lineLimit(3...6)
                            .font(.caption.monospaced())
                            .textInputAutocapitalization(.never).autocorrectionDisabled()
                            .ihomyField(palette: palette)
                    } else {
                        SettingsFormLabel(text: "API Key")
                        SecureField(credForm.apiKeySet ? "留空保留原 API Key" : "该天气源的 API Key", text: $credForm.apiKey)
                            .font(.subheadline)
                            .ihomyField(palette: palette)
                    }
                    SettingsFormLabel(text: "备注")
                    TextField("可选", text: $credForm.remark)
                        .font(.subheadline)
                        .ihomyField(palette: palette)
                }
                .padding(16)
            }
            .ihomyPageBackground(palette)
            .navigationTitle(credForm.id == nil ? "新增凭证" : "编辑")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { showCredSheet = false }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(savingCred ? "保存中…" : "保存") { Task { await saveCred() } }
                        .disabled(savingCred)
                }
            }
        }
        .presentationDetents([.large])
    }

    private func saveCred() async {
        let name = credForm.name.trimmingCharacters(in: .whitespacesAndNewlines)
        let isQ = credForm.provider == "QWEATHER"
        if name.isEmpty || credForm.env.isEmpty {
            weatherError = "请填写凭证名称/环境,和风天气还需 API Host/项目 ID/凭证 ID"
            return
        }
        if isQ && (credForm.apiHost.isEmpty || credForm.projectId.isEmpty || credForm.keyId.isEmpty) {
            weatherError = "请填写凭证名称/环境,和风天气还需 API Host/项目 ID/凭证 ID"
            return
        }
        if !isQ && credForm.apiKey.isEmpty && credForm.apiKeySet != true {
            weatherError = "该天气源需要填写 API Key"
            return
        }
        guard !savingCred else { return }
        savingCred = true
        weatherError = nil
        defer { savingCred = false }
        let request = SettingsWeatherCredentialRequest(
            name: name,
            env: credForm.env,
            provider: credForm.provider,
            remark: credForm.remark,
            apiHost: isQ ? credForm.apiHost : nil,
            projectId: isQ ? credForm.projectId : nil,
            keyId: isQ ? credForm.keyId : nil,
            privateKey: isQ && !credForm.privateKey.isEmpty ? credForm.privateKey : nil,
            publicKey: isQ && !credForm.publicKey.isEmpty ? credForm.publicKey : nil,
            apiKey: !isQ && !credForm.apiKey.isEmpty ? credForm.apiKey : nil
        )
        do {
            if let id = credForm.id {
                try await env.api.putVoid("/weather/credentials/\(id)", body: request)
            } else {
                try await env.api.postVoid("/weather/credentials", body: request)
            }
            showCredSheet = false
            weatherInfo = "已保存"
            await loadCreds()
        } catch {
            weatherError = apiMessage(error)
        }
    }
}

// MARK: - 城市选择器

private struct SettingsWeatherLocationPicker: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let onPick: (SettingsWeatherLocation) -> Void

    @State private var keyword = ""
    @State private var loading = false
    @State private var results: [SettingsWeatherLocation] = []
    @State private var searched = false
    @State private var errorText: String?

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 10) {
                    if let errorText {
                        ErrorBanner(message: errorText) { self.errorText = nil }
                    }
                    HStack(spacing: 8) {
                        TextField("搜索城市名(如:济南)", text: $keyword)
                            .font(.subheadline)
                            .foregroundStyle(palette.text)
                            .submitLabel(.search)
                            .onSubmit { Task { await search() } }
                            .ihomyField(palette: palette)
                        Button("搜索") { Task { await search() } }
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(palette.brand)
                            .disabled(keyword.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || loading)
                    }
                    if loading && results.isEmpty {
                        LoadingBlock()
                    } else if results.isEmpty && searched {
                        EmptyStateView(icon: "magnifyingglass", title: "没有找到匹配的城市", message: "换个关键字试试")
                    } else {
                        ForEach(results) { loc in
                            Button {
                                onPick(loc)
                                dismiss()
                            } label: {
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(loc.name ?? "城市")
                                            .font(.system(size: 14, weight: .medium))
                                            .foregroundStyle(palette.text)
                                        if let adm1 = loc.adm1, !adm1.isEmpty {
                                            Text(adm1)
                                                .font(.caption)
                                                .foregroundStyle(palette.textSecondary)
                                        }
                                    }
                                    Spacer()
                                    Image(systemName: "chevron.right")
                                        .font(.caption)
                                        .foregroundStyle(palette.textTertiary)
                                }
                                .padding(11)
                                .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .padding(14)
            }
            .ihomyPageBackground(palette)
            .navigationTitle("天气地区")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
        }
    }

    private func search() async {
        let value = keyword.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty, !loading else { return }
        loading = true
        errorText = nil
        defer {
            loading = false
            searched = true
        }
        do {
            results = try await env.api.get("/public/weather/locations", query: [URLQueryItem(name: "keyword", value: value)])
        } catch {
            results = []
            errorText = apiMessage(error)
        }
    }
}
