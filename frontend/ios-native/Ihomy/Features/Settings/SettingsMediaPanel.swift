import SwiftUI

// MARK: - 放映厅模型

struct SettingsMediaMine: Decodable {
    let configured: Bool?
    let usable: Bool?
    let engineReady: Bool?
    let username: String?
    let message: String?
    var safeEngineReady: Bool { engineReady == true }
    var safeConfigured: Bool { configured == true }
    var safeUsable: Bool { usable == true }
}

struct SettingsMediaConfig: Decodable {
    let configured: Bool?
    let serverType: String?
    let serverUrl: String?
    let publicUrl: String?
    let username: String?
    let hasPassword: Bool?
    let enabled: Bool?
    let lastConnectedAt: String?
}

struct SettingsMediaLibrary: Decodable {
    let name: String?
}

struct SettingsMediaCounts: Decodable {
    let movies: Int?
    let series: Int?
    let episodes: Int?
}

struct SettingsMediaStatus: Decodable {
    let configured: Bool?
    let connected: Bool?
    let enabled: Bool?
    let libraries: [SettingsMediaLibrary]?
    let counts: SettingsMediaCounts?
}

private struct SettingsMediaAccountRequest: Encodable {
    let username: String
    let password: String
    var passwordOrNil: String? { password.isEmpty ? nil : password }

    enum CodingKeys: String, CodingKey { case username, password }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode(username, forKey: .username)
        if password.isEmpty { try container.encodeNil(forKey: .password) } else { try container.encode(password, forKey: .password) }
    }
}

private struct SettingsMediaConfigRequest: Encodable {
    let serverType: String
    let serverUrl: String
    let publicUrl: String
    let username: String
    let password: String
    let enabled: Bool
}

private struct SettingsMediaSaveResponse: Decodable {
    let connected: Bool?
    let ok: Bool?
    let message: String?
}

private struct SettingsMediaTestResponse: Decodable {
    let ok: Bool?
    let serverName: String?
    let version: String?
    let message: String?
}

private struct SettingsMediaRemoveResponse: Decodable {
    let deleted: Bool?
}

struct SettingsMediaPanel: View {
    @Environment(AppEnvironment.self) private var env

    @State private var loading = false
    @State private var errorText: String?
    @State private var infoMessage: String?

    @State private var mine = SettingsMediaMine(configured: false, usable: false, engineReady: false, username: nil, message: nil)
    @State private var mineUsername = ""
    @State private var minePassword = ""
    @State private var mineSaving = false
    @State private var confirmRemoveMine = false

    @State private var cfg = SettingsMediaConfig(configured: false, serverType: nil, serverUrl: nil, publicUrl: nil, username: nil, hasPassword: nil, enabled: nil, lastConnectedAt: nil)
    @State private var status = SettingsMediaStatus(configured: nil, connected: nil, enabled: nil, libraries: nil, counts: nil)
    @State private var serverType = "JELLYFIN"
    @State private var serverUrl = ""
    @State private var publicUrl = ""
    @State private var username = ""
    @State private var password = ""
    @State private var enabled = true
    @State private var saving = false
    @State private var testing = false
    @State private var confirmRemoveConfig = false

    private var canManage: Bool {
        env.session.user?.role == "OWNER" || (env.session.user?.permissions?.contains("storage:manage") ?? false)
    }

    private var insecureUrl: Bool {
        guard AppConfig.apiBaseURL.scheme?.lowercased() == "https" else { return false }
        return [serverUrl, publicUrl].contains { $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased().hasPrefix("http://") }
    }

    var body: some View {
        let palette = env.theme.palette
        LazyVStack(alignment: .leading, spacing: 14) {
            if let errorText {
                ErrorBanner(message: errorText) { Task { await loadMedia() } }
            }
            if let infoMessage, !infoMessage.isEmpty {
                SettingsInfoBanner(text: infoMessage)
            }
            if mine.safeEngineReady {
                mineCard(palette: palette)
            } else if !canManage {
                SettingsSectionCard(title: "我的播放档案") {
                    SettingsTipText(text: "引擎由家长配置；这里可以设置你自己的播放档案。")
                }
            }
            if canManage {
                configCard(palette: palette)
            }
        }
        .task { await loadMedia() }
        .confirmationDialog("确认清除我的播放档案?之后会回到与家人共用一份观看进度。", isPresented: $confirmRemoveMine, titleVisibility: .visible) {
            Button("清除我的档案", role: .destructive) { Task { await removeMine() } }
            Button("取消", role: .cancel) {}
        }
        .confirmationDialog("确认移除放映厅配置？媒体服务器上的影片不受影响,只是 ihomy 不再连接它。", isPresented: $confirmRemoveConfig, titleVisibility: .visible) {
            Button("移除配置", role: .destructive) { Task { await removeConfig() } }
            Button("取消", role: .cancel) {}
        }
    }

    // MARK: - 我的播放档案

    private func mineCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "我的播放档案") {
            SettingsTipText(text: "每位家人各用一个账号，「继续观看」互不打扰。")
            HStack(spacing: 8) {
                TagChip(text: mineTagText, tint: mineTagTint(palette))
                if mine.safeConfigured, let name = mine.username, !name.isEmpty {
                    Text(name)
                        .font(.caption)
                        .foregroundStyle(palette.textSecondary)
                }
                if let message = mine.message, !message.isEmpty {
                    Text(message)
                        .font(.caption)
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(2)
                }
                Spacer(minLength: 0)
            }
            SettingsFormLabel(text: "我的账号")
            TextField("账号", text: $mineUsername)
                .font(.subheadline)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .ihomyField(palette: palette)
            SettingsFormLabel(text: "密码")
            SecureField(mine.safeConfigured ? "留空表示不修改" : "该账号没有密码就留空", text: $minePassword)
                .font(.subheadline)
                .ihomyField(palette: palette)
            HStack(spacing: 8) {
                SettingsActionButton(title: "保存", busy: mineSaving, disabled: mineSaving) {
                    Task { await saveMine() }
                }
                if mine.safeConfigured {
                    SettingsActionButton(title: "清除我的档案", destructive: true) {
                        confirmRemoveMine = true
                    }
                }
            }
        }
    }

    private var mineTagText: String {
        if !mine.safeConfigured { return "未设置" }
        return mine.safeUsable ? "使用中" : "连接失败"
    }

    private func mineTagTint(_ palette: ThemePalette) -> Color {
        if !mine.safeConfigured { return palette.textTertiary }
        return mine.safeUsable ? palette.green : palette.warning
    }

    // MARK: - 引擎配置

    private func configCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "放映厅引擎") {
            SettingsTipText(text: "填好服务器地址与账号后，家里的影片就会出现在放映厅。")
            if loading && cfg.serverUrl == nil {
                LoadingBlock()
            } else {
                HStack(spacing: 8) {
                    TagChip(text: statusText, tint: statusTint(palette))
                    if let last = cfg.lastConnectedAt, !last.isEmpty {
                        Text("最近连接：\(IhomyFormat.dateTime(last))")
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                    }
                    Spacer(minLength: 0)
                }
                if status.connected == true, let counts = status.counts {
                    Text("影片 \(counts.movies ?? 0) 部 · 剧集 \(counts.series ?? 0) 部 · 分集 \(counts.episodes ?? 0) 集")
                        .font(.caption)
                        .foregroundStyle(palette.textSecondary)
                }
                if status.connected == true, let libs = status.libraries, !libs.isEmpty {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 100), spacing: 6)], alignment: .leading, spacing: 6) {
                        ForEach(Array(libs.enumerated()), id: \.offset) { _, lib in
                            if let name = lib.name, !name.isEmpty {
                                TagChip(text: name, tint: palette.textSecondary)
                            }
                        }
                    }
                }

                SettingsFormLabel(text: "引擎类型")
                SettingsSegmentedPicker(options: [("Jellyfin", "JELLYFIN"), ("Emby", "EMBY")], selection: $serverType)
                SettingsFormLabel(text: "服务器地址")
                TextField("http://192.168.1.10:8096", text: $serverUrl)
                    .font(.subheadline)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .ihomyField(palette: palette)
                SettingsTipText(text: "家里能访问到的地址,例如 http://192.168.1.10:8096")
                SettingsFormLabel(text: "播放地址")
                TextField("http://192.168.1.10:8096", text: $publicUrl)
                    .font(.subheadline)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .ihomyField(palette: palette)
                SettingsTipText(text: "手机/平板不在家里时用的地址;留空则与上面的地址相同")
                if insecureUrl {
                    SettingsInfoBanner(text: "你现在用 HTTPS 打开本站,填 HTTP 地址的作品会播不出来(浏览器会拦下这类请求)。请改用 HTTPS 地址,或让媒体服务器也走同一站点的加密入口。")
                }
                SettingsFormLabel(text: "账号")
                TextField("账号", text: $username)
                    .font(.subheadline)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .ihomyField(palette: palette)
                SettingsFormLabel(text: "密码")
                SecureField((cfg.hasPassword == true) ? "留空表示不修改" : "密码", text: $password)
                    .font(.subheadline)
                    .ihomyField(palette: palette)
                Toggle(isOn: $enabled) {
                    Text("启用放映厅")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(palette.text)
                }
                .tint(palette.brand)
                HStack(spacing: 8) {
                    SettingsActionButton(title: "保存", busy: saving, disabled: saving || testing) {
                        Task { await saveConfig() }
                    }
                    SettingsActionButton(title: "测试连接", busy: testing, disabled: saving || testing) {
                        Task { await testConfig() }
                    }
                    if cfg.configured == true {
                        SettingsActionButton(title: "移除配置", destructive: true) {
                            confirmRemoveConfig = true
                        }
                    }
                }
            }
        }
    }

    private var statusText: String {
        if cfg.configured != true { return "未配置" }
        if cfg.enabled == false { return "已停用" }
        return status.connected == true ? "已连接" : "连接失败"
    }

    private func statusTint(_ palette: ThemePalette) -> Color {
        if cfg.configured != true || cfg.enabled == false { return palette.textTertiary }
        return status.connected == true ? palette.green : palette.warning
    }

    // MARK: - API

    private func loadMedia() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            let fetchedMine: SettingsMediaMine = try await env.api.get("/media/my-account")
            mine = fetchedMine
            if mineUsername.isEmpty { mineUsername = fetchedMine.username ?? "" }
        } catch {
            mine = SettingsMediaMine(configured: false, usable: false, engineReady: false, username: nil, message: nil)
        }
        guard canManage else { return }
        do {
            let fetchedCfg: SettingsMediaConfig = try await env.api.get("/media/config")
            cfg = fetchedCfg
            serverType = fetchedCfg.serverType ?? "JELLYFIN"
            serverUrl = fetchedCfg.serverUrl ?? ""
            publicUrl = fetchedCfg.publicUrl ?? ""
            username = fetchedCfg.username ?? ""
            password = ""
            enabled = fetchedCfg.enabled != false
            let fetchedStatus: SettingsMediaStatus = try await env.api.get("/media/status")
            status = fetchedStatus
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func saveMine() async {
        let name = mineUsername.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty else {
            errorText = "请填写账号"
            return
        }
        guard !mineSaving else { return }
        mineSaving = true
        errorText = nil
        defer { mineSaving = false }
        do {
            let response: SettingsMediaMine = try await env.api.put("/media/my-account", body: SettingsMediaAccountRequest(username: name, password: minePassword))
            mine = response
            minePassword = ""
            infoMessage = response.safeUsable ? "已保存,之后用这个账号记录观看进度" : (response.message ?? "已保存,但这个账号连不上,先按家人共用进度播放")
            await loadMedia()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func removeMine() async {
        confirmRemoveMine = false
        errorText = nil
        do {
            try await env.api.deleteVoid("/media/my-account")
            minePassword = ""
            infoMessage = "已删除"
            await loadMedia()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func saveConfig() async {
        let url = serverUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        let user = username.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !url.isEmpty else { errorText = "请填写服务器地址"; return }
        guard !user.isEmpty else { errorText = "请填写账号"; return }
        if cfg.configured != true && password.isEmpty {
            errorText = "请填写密码"
            return
        }
        guard !saving else { return }
        saving = true
        errorText = nil
        defer { saving = false }
        let request = SettingsMediaConfigRequest(
            serverType: serverType,
            serverUrl: url,
            publicUrl: publicUrl.trimmingCharacters(in: .whitespacesAndNewlines),
            username: user,
            password: password,
            enabled: enabled
        )
        do {
            let response: SettingsMediaSaveResponse = try await env.api.put("/media/config", body: request)
            infoMessage = response.connected == true ? "已保存并连接成功" : "已保存,但暂时连不上,请检查地址与账号"
            await loadMedia()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func testConfig() async {
        guard !testing else { return }
        testing = true
        errorText = nil
        defer { testing = false }
        let request = SettingsMediaConfigRequest(
            serverType: serverType,
            serverUrl: serverUrl.trimmingCharacters(in: .whitespacesAndNewlines),
            publicUrl: publicUrl.trimmingCharacters(in: .whitespacesAndNewlines),
            username: username.trimmingCharacters(in: .whitespacesAndNewlines),
            password: password,
            enabled: enabled
        )
        do {
            let response: SettingsMediaTestResponse = try await env.api.post("/media/test", body: request)
            if response.ok == true {
                infoMessage = "连接成功：\(response.serverName ?? "") \(response.version ?? "")"
            } else {
                errorText = response.message?.isEmpty == false ? (response.message ?? "连接失败") : "连接失败"
            }
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func removeConfig() async {
        confirmRemoveConfig = false
        errorText = nil
        do {
            try await env.api.deleteVoid("/media/config")
            infoMessage = "已删除"
            await loadMedia()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
