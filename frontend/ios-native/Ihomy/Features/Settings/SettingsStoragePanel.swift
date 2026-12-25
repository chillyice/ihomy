import SwiftUI
import UIKit

// MARK: - 存储管理(对应 Web views/storage/Storage.vue)

struct SettingsStoragePanel: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var scenePhase

    @State private var devices: [StorageDevice] = []
    @State private var loadingDevices = false
    @State private var devicesError: String?
    @State private var defaultDeviceId: Int64 = Int64(UserDefaults.standard.integer(forKey: "ihomy:default-storage"))

    @State private var baidu: StorageBaiduCredential?
    @State private var loadingBaidu = false
    @State private var baiduError: String?
    @State private var authorizingBaidu = false

    @State private var clearingThumbs = false
    @State private var infoMessage: String?
    @State private var actionError: String?

    @State private var showEditor = false
    @State private var editingDevice: StorageDevice?
    @State private var deleteTarget: StorageDevice?
    @State private var showDeleteConfirm = false
    @State private var syncVisible = false
    @State private var browseTarget: StorageDevice?

    private var isMobile: Bool { env.layout.isMobileLayout }
    private var isOwner: Bool { env.session.isOwner }

    var body: some View {
        let palette = env.theme.palette
        LazyVStack(alignment: .leading, spacing: 14) {
            if let actionError, !actionError.isEmpty {
                ErrorBanner(message: actionError) { Task { await refreshAll() } }
            }
            if let infoMessage, !infoMessage.isEmpty {
                SettingsInfoBanner(text: infoMessage)
            }
            devicesCard(palette: palette)
            if isOwner {
                baiduCard(palette: palette)
            }
            syncCard(palette: palette)
        }
        .task { await refreshAll() }
        .refreshable { await refreshAll() }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active, isOwner {
                Task { await loadBaidu() }
            }
        }
        .sheet(isPresented: $showEditor) {
            SettingsStorageDeviceEditor(editing: editingDevice, baidu: baidu) {
                Task {
                    await loadDevices()
                    if isOwner { await loadBaidu() }
                }
            }
        }
        .sheet(isPresented: $syncVisible) {
            StorageSyncSheet()
        }
        .fullScreenCover(item: $browseTarget) { device in
            NavigationStack {
                StorageFilesView(deviceId: device.id)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("关闭") { browseTarget = nil }
                                .foregroundStyle(palette.brand)
                        }
                    }
            }
        }
        .confirmationDialog("删除确认", isPresented: $showDeleteConfirm, titleVisibility: .visible, presenting: deleteTarget) { device in
            Button("删除", role: .destructive) { Task { await removeDevice(device) } }
            Button("取消", role: .cancel) {}
        } message: { _ in
            Text("确定删除吗？删除后无法恢复。")
        }
    }

    // MARK: - 设备管理

    private func devicesCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "存储设备", trailing: devices.isEmpty ? nil : "\(devices.count) 个") {
            if isOwner {
                HStack {
                    SettingsInlineButton(title: "添加设备", icon: "plus") {
                        editingDevice = nil
                        showEditor = true
                    }
                    Spacer(minLength: 0)
                }
            }
            if let devicesError, !devicesError.isEmpty {
                ErrorBanner(message: devicesError) { Task { await loadDevices() } }
            }
            if loadingDevices && devices.isEmpty {
                LoadingBlock()
            } else if devices.isEmpty && devicesError == nil {
                EmptyStateView(icon: "externaldrive", title: "暂无存储设备", message: isOwner ? "点击「添加设备」接入 NAS、WebDAV 或百度网盘。" : "请让家长先添加存储设备。")
            } else {
                VStack(spacing: 8) {
                    ForEach(devices) { device in
                        deviceRow(device, palette: palette)
                    }
                }
            }
        }
    }

    private func deviceRow(_ device: StorageDevice, palette: ThemePalette) -> some View {
        let isDefault = device.id == defaultDeviceId
        let canBrowse = device.isCustom
        let canSetDefault = device.isCustom && !isDefault && isOwner
        let canEdit = device.isCustom && isOwner
        return Group {
            if isMobile {
                VStack(alignment: .leading, spacing: 8) {
                    HStack(spacing: 8) {
                        Text(device.icon).font(.system(size: 20))
                        VStack(alignment: .leading, spacing: 2) {
                            HStack(spacing: 6) {
                                Text(device.name)
                                    .font(.system(size: 13.5, weight: .semibold))
                                    .foregroundStyle(palette.text)
                                    .lineLimit(1)
                                if isDefault { defaultTag(palette: palette) }
                            }
                            Text("\(device.typeLabel)\(device.isCustom ? " · \(device.displayRootPath)" : "")")
                                .font(.system(size: 11))
                                .foregroundStyle(palette.textSecondary)
                                .lineLimit(1)
                                .truncationMode(.middle)
                        }
                        Spacer(minLength: 0)
                    }
                    HStack(spacing: 6) {
                        Spacer(minLength: 0)
                        if canBrowse {
                            iconAction("folder", label: "浏览", palette: palette) { browseTarget = device }
                        }
                        if canSetDefault {
                            iconAction("star", label: "设为默认", palette: palette, tint: palette.green) { setDefault(device) }
                        }
                        if canEdit {
                            iconAction("pencil", label: "编辑", palette: palette) {
                                editingDevice = device
                                showEditor = true
                            }
                            iconAction("trash", label: "删除", palette: palette, tint: palette.danger) {
                                deleteTarget = device
                                showDeleteConfirm = true
                            }
                        }
                    }
                }
            } else {
                HStack(spacing: 10) {
                    Text(device.icon).font(.system(size: 20))
                    HStack(spacing: 6) {
                        Text(device.name)
                            .font(.system(size: 13.5, weight: .semibold))
                            .foregroundStyle(palette.text)
                            .lineLimit(1)
                        if isDefault { defaultTag(palette: palette) }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    Text(device.typeLabel)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 96, alignment: .leading)
                    Text(device.displayRootPath.isEmpty ? "—" : device.displayRootPath)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                        .truncationMode(.middle)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    HStack(spacing: 4) {
                        if canBrowse {
                            iconAction("folder", label: "浏览", palette: palette) { browseTarget = device }
                        }
                        if canSetDefault {
                            iconAction("star", label: "设为默认", palette: palette, tint: palette.green) { setDefault(device) }
                        }
                        if canEdit {
                            iconAction("pencil", label: "编辑", palette: palette) {
                                editingDevice = device
                                showEditor = true
                            }
                            iconAction("trash", label: "删除", palette: palette, tint: palette.danger) {
                                deleteTarget = device
                                showDeleteConfirm = true
                            }
                        }
                    }
                    .frame(width: 136, alignment: .trailing)
                }
            }
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.cardSecondary.opacity(palette.isWarm ? 0.45 : 0.32), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private func defaultTag(palette: ThemePalette) -> some View {
        Text("默认")
            .font(.system(size: 10, weight: .semibold))
            .foregroundStyle(palette.green)
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .background(palette.green.opacity(0.14), in: RoundedRectangle(cornerRadius: 5, style: .continuous))
    }

    private func iconAction(_ symbol: String, label: String, palette: ThemePalette, tint: Color? = nil, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(tint ?? palette.textSecondary)
                .frame(width: 30, height: 30)
                .background(palette.card.opacity(0.75), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }

    // MARK: - 百度网盘接入

    private func baiduCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "百度网盘接入") {
            if let baiduError, !baiduError.isEmpty {
                ErrorBanner(message: baiduError) { Task { await loadBaidu() } }
            }
            if loadingBaidu && baidu == nil {
                LoadingBlock()
            } else if let baidu, baidu.configured {
                HStack(spacing: 8) {
                    statusTag(
                        text: baidu.isAuthorized ? "已授权" : "未授权",
                        color: baidu.isAuthorized ? palette.green : palette.textSecondary,
                        palette: palette
                    )
                    Button {
                        Task { await startBaiduAuth(baidu) }
                    } label: {
                        HStack(spacing: 5) {
                            if authorizingBaidu {
                                ProgressView().controlSize(.small).tint(palette.brand)
                            }
                            Text(baidu.isAuthorized ? "重新授权" : "授权百度网盘")
                        }
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    .disabled(!baidu.hasSecretKey || authorizingBaidu)
                    .opacity(baidu.hasSecretKey ? 1 : 0.55)
                    Spacer(minLength: 0)
                }
                if isMobile {
                    VStack(alignment: .leading, spacing: 6) {
                        callbackLabel(palette: palette)
                        HStack(alignment: .top, spacing: 8) {
                            callbackValue(palette: palette)
                            Button("复制") { copyCallbackURL() }
                                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        }
                    }
                } else {
                    HStack(alignment: .center, spacing: 8) {
                        callbackLabel(palette: palette)
                        callbackValue(palette: palette)
                        Button("复制") { copyCallbackURL() }
                            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    }
                }
                if baidu.isAuthorized, let expires = baidu.tokenExpiresAt, !expires.isEmpty {
                    Text("授权有效期至 \(StorageFormat.formatTokenExpiry(expires)),到期后请重新授权")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
            } else {
                Text("尚未配置：请通过「添加设备」选择类型「百度网盘」并填写 API 凭证（AppID/AppKey/SecretKey/SignKey）")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(palette.backgroundSecondary.opacity(palette.isWarm ? 0.5 : 0.32), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
        }
    }

    private func callbackLabel(palette: ThemePalette) -> some View {
        Text("回调页地址(需与开放平台「授权回调页地址」一致):")
            .font(.system(size: 12))
            .foregroundStyle(palette.textSecondary)
    }

    private func callbackValue(palette: ThemePalette) -> some View {
        Text(StorageURLs.baiduCallbackURLString)
            .font(.system(size: 11, design: .monospaced))
            .foregroundStyle(palette.text)
            .textSelection(.enabled)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
    }

    private func statusTag(text: String, color: Color, palette: ThemePalette) -> some View {
        Text(text)
            .font(.system(size: 11, weight: .semibold))
            .foregroundStyle(color)
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .background(color.opacity(0.14), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
    }

    // MARK: - 目录映射同步

    private func syncCard(palette: ThemePalette) -> some View {
        SettingsSectionCard(title: "从设备同步（目录映射）") {
            SettingsTipText(text: "勾选设备目录后建立同层级相册映射：照片以记录形式展示，文件保留在原设备，不拷贝到 ihomy 服务器。删除映射相册不影响设备文件。")
            if isOwner {
                HStack(spacing: 8) {
                    Button {
                        Task { await clearThumbs() }
                    } label: {
                        HStack(spacing: 5) {
                            if clearingThumbs {
                                ProgressView().controlSize(.small).tint(palette.textSecondary)
                            }
                            Text("清理缩略图")
                        }
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    .disabled(clearingThumbs)
                    Button("从设备同步") { syncVisible = true }
                        .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                    Spacer(minLength: 0)
                }
            }
        }
    }

    // MARK: - 数据与操作

    private func refreshAll() async {
        await loadDevices()
        if isOwner { await loadBaidu() }
    }

    @MainActor
    private func loadDevices() async {
        loadingDevices = true
        devicesError = nil
        defer { loadingDevices = false }
        do {
            let result: [StorageDevice] = try await env.api.get("/storage/device/list")
            devices = result
        } catch is CancellationError {
        } catch {
            devicesError = apiMessage(error)
        }
    }

    @MainActor
    private func loadBaidu() async {
        guard isOwner else { return }
        loadingBaidu = true
        baiduError = nil
        defer { loadingBaidu = false }
        do {
            baidu = try await env.api.get("/storage/baidu/credential")
        } catch is CancellationError {
        } catch {
            baiduError = apiMessage(error)
        }
    }

    private func setDefault(_ device: StorageDevice) {
        defaultDeviceId = device.id
        UserDefaults.standard.set(Int(device.id), forKey: "ihomy:default-storage")
        env.showMobileToast("操作成功", style: .success)
    }

    @MainActor
    private func removeDevice(_ device: StorageDevice) async {
        deleteTarget = nil
        actionError = nil
        do {
            try await env.api.deleteVoid("/storage/device/\(device.id)")
            env.showMobileToast("操作成功", style: .success)
            if defaultDeviceId == device.id {
                defaultDeviceId = 0
                UserDefaults.standard.set(0, forKey: "ihomy:default-storage")
            }
            await loadDevices()
            if isOwner { await loadBaidu() }
        } catch {
            actionError = apiMessage(error)
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    @MainActor
    private func startBaiduAuth(_ credential: StorageBaiduCredential) async {
        guard credential.hasSecretKey else {
            env.showMobileToast("请先完善 SecretKey 后再发起授权", style: .warning)
            return
        }
        guard !authorizingBaidu else { return }
        authorizingBaidu = true
        defer { authorizingBaidu = false }
        actionError = nil
        do {
            let result: StorageBaiduAuthUrl = try await env.api.get(
                "/storage/baidu/auth/url",
                query: [URLQueryItem(name: "redirectUri", value: StorageURLs.baiduCallbackURLString)]
            )
            guard let raw = result.url, let url = URL(string: raw) else {
                actionError = "授权地址无效"
                return
            }
            _ = await openURL(url)
        } catch {
            actionError = apiMessage(error)
        }
    }

    private func copyCallbackURL() {
        if SettingsPasteboard.copy(StorageURLs.baiduCallbackURLString) {
            env.showMobileToast("已复制", style: .success)
        } else {
            env.showMobileToast("复制失败", style: .error)
        }
    }

    @MainActor
    private func clearThumbs() async {
        guard !clearingThumbs else { return }
        clearingThumbs = true
        actionError = nil
        defer { clearingThumbs = false }
        do {
            let count: Int = try await env.api.delete("/storage/thumbs")
            infoMessage = "已清理 \(count) 个缩略图,下次打开相册会重新生成"
            env.showMobileToast("已清理 \(count) 个缩略图,下次打开相册会重新生成", style: .success)
        } catch {
            actionError = apiMessage(error)
            env.showMobileToast("操作失败", style: .error)
        }
    }
}

// MARK: - 设备编辑(对应 Web Storage.vue el-dialog)

private struct SettingsStorageTypeChoice: Identifiable {
    let id: String
    let label: String
    var title: String { label.isEmpty ? id : label }
}

private let settingsStorageTypeChoices: [SettingsStorageTypeChoice] = [
    SettingsStorageTypeChoice(id: "NAS", label: "NAS"),
    SettingsStorageTypeChoice(id: "REMOTE", label: "REMOTE"),
    SettingsStorageTypeChoice(id: "MOUNT", label: "MOUNT"),
    SettingsStorageTypeChoice(id: "NEXTCLOUD", label: "Nextcloud"),
    SettingsStorageTypeChoice(id: "WEBDAV", label: "WebDAV"),
    SettingsStorageTypeChoice(id: "BAIDU", label: "百度网盘"),
]

private struct SettingsStorageDeviceEditor: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let editing: StorageDevice?
    let baidu: StorageBaiduCredential?
    let onSaved: () -> Void

    @State private var name: String
    @State private var deviceType: String
    @State private var rootPath: String
    @State private var serverUrl: String
    @State private var username: String
    @State private var password: String
    @State private var appId: String
    @State private var appKey: String
    @State private var secretKey: String
    @State private var signKey: String
    @State private var saving = false
    @State private var errorText: String?

    private let secretKeySet: Bool
    private let signKeySet: Bool

    init(editing: StorageDevice?, baidu: StorageBaiduCredential?, onSaved: @escaping () -> Void) {
        self.editing = editing
        self.baidu = baidu
        self.onSaved = onSaved
        _name = State(initialValue: editing?.name ?? "")
        _deviceType = State(initialValue: editing?.deviceType ?? "NAS")
        _rootPath = State(initialValue: editing?.rootPath ?? "")
        var initialServer = ""
        var initialUser = ""
        if let editing, editing.isWebDav, let raw = editing.rootPath, raw.contains("|") {
            let parts = raw.split(separator: "|", omittingEmptySubsequences: false).map(String.init)
            initialServer = parts.first ?? ""
            initialUser = parts.count > 1 ? parts[1] : ""
        }
        _serverUrl = State(initialValue: initialServer)
        _username = State(initialValue: initialUser)
        _password = State(initialValue: "")
        let isEditingBaidu = editing?.isBaidu == true
        _appId = State(initialValue: isEditingBaidu ? (baidu?.appId ?? "") : "")
        _appKey = State(initialValue: isEditingBaidu ? (baidu?.appKey ?? "") : "")
        _secretKey = State(initialValue: "")
        _signKey = State(initialValue: "")
        secretKeySet = isEditingBaidu && (baidu?.hasSecretKey ?? false)
        signKeySet = isEditingBaidu && (baidu?.hasSignKey ?? false)
    }

    private var isWebDav: Bool {
        deviceType == "WEBDAV" || deviceType == "NEXTCLOUD"
    }

    private var isBaidu: Bool { deviceType == "BAIDU" }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let errorText, !errorText.isEmpty {
                        ErrorBanner(message: errorText)
                    }
                    field("设备名称", text: $name, placeholder: "如：客厅 NAS", palette: palette)
                    VStack(alignment: .leading, spacing: 5) {
                        SettingsFormLabel(text: "设备类型")
                        Picker("设备类型", selection: $deviceType) {
                            ForEach(settingsStorageTypeChoices) { choice in
                                Text(choice.title).tag(choice.id)
                            }
                        }
                        .pickerStyle(.menu)
                        .tint(palette.brand)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    if isWebDav {
                        field(
                            "服务器地址",
                            text: $serverUrl,
                            placeholder: deviceType == "NEXTCLOUD"
                                ? "Nextcloud 地址，如 https://cloud.example.com（自动拼接 DAV 路径）"
                                : "DAV 地址，如 https://dav.jianguoyun.com/dav 或 NAS 的 WebDAV 地址",
                            palette: palette,
                            noCapitalize: true,
                            keyboard: .URL
                        )
                        field("账号", text: $username, placeholder: "登录账号（Nextcloud 用户名 / 坚果云账号）", palette: palette, noCapitalize: true)
                        field(
                            "应用密码",
                            text: $password,
                            placeholder: editing != nil
                                ? "已配置，留空保持不变"
                                : "应用专用密码（Nextcloud 设置-安全 / 坚果云-安全选项 生成）",
                            palette: palette,
                            secure: true
                        )
                    } else if isBaidu {
                        field("AppID", text: $appId, placeholder: "百度网盘开放平台 AppID", palette: palette, noCapitalize: true)
                        field("AppKey", text: $appKey, placeholder: "百度网盘开放平台 AppKey", palette: palette, noCapitalize: true)
                        field(
                            "SecretKey",
                            text: $secretKey,
                            placeholder: secretKeySet ? "已配置，留空保持不变" : "请输入 SecretKey",
                            palette: palette,
                            secure: true
                        )
                        field(
                            "SignKey",
                            text: $signKey,
                            placeholder: signKeySet ? "已配置，留空保持不变" : "请输入 SignKey",
                            palette: palette,
                            secure: true
                        )
                    } else {
                        field("根路径", text: $rootPath, placeholder: "服务器可访问目录，如 /mnt/nas/photo", palette: palette, noCapitalize: true)
                    }
                }
                .padding(16)
                .frame(maxWidth: 560)
                .frame(maxWidth: .infinity)
            }
            .background(editorBackground(palette))
            .navigationTitle(editing == nil ? "添加设备" : "编辑设备")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                        .foregroundStyle(palette.textSecondary)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button {
                        Task { await save() }
                    } label: {
                        if saving {
                            ProgressView().tint(palette.brand)
                        } else {
                            Text("确定").foregroundStyle(palette.brand)
                        }
                    }
                    .disabled(saving)
                }
            }
        }
        .presentationDetents([.large])
    }

    @ViewBuilder
    private func editorBackground(_ palette: ThemePalette) -> some View {
        if palette.isWarm {
            WarmStudioPaperBackground(palette: palette).ignoresSafeArea()
        } else {
            palette.background.ignoresSafeArea()
        }
    }

    @ViewBuilder
    private func field(
        _ label: String,
        text: Binding<String>,
        placeholder: String,
        palette: ThemePalette,
        secure: Bool = false,
        noCapitalize: Bool = false,
        keyboard: UIKeyboardType = .default
    ) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            SettingsFormLabel(text: label)
            Group {
                if secure {
                    SecureField(placeholder, text: text)
                } else {
                    TextField(placeholder, text: text)
                        .keyboardType(keyboard)
                }
            }
            .font(.system(size: 13))
            .foregroundStyle(palette.text)
            .ihomyField(palette: palette)
            .textInputAutocapitalization(noCapitalize ? .never : .sentences)
            .autocorrectionDisabled(noCapitalize)
        }
    }

    @MainActor
    private func save() async {
        guard !saving else { return }
        errorText = nil
        let trimmedName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedName.isEmpty else {
            showWarning("名称不能为空")
            return
        }
        saving = true
        defer { saving = false }
        do {
            if isBaidu {
                let id = appId.trimmingCharacters(in: .whitespacesAndNewlines)
                let key = appKey.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !id.isEmpty, !key.isEmpty else {
                    showWarning("AppID 和 AppKey 不能为空")
                    return
                }
                let credentialPayload = StorageBaiduCredentialPayload(
                    appId: id,
                    appKey: key,
                    secretKey: secretKey,
                    signKey: signKey
                )
                try await env.api.putVoid("/storage/baidu/credential", body: credentialPayload)
                let payload = StorageDevicePayload(name: trimmedName, deviceType: "BAIDU", rootPath: "/")
                if let editing {
                    try await env.api.putVoid("/storage/device/\(editing.id)", body: payload)
                } else {
                    let _: EmptyData = try await env.api.post("/storage/device", body: payload)
                }
            } else if isWebDav {
                let server = serverUrl.trimmingCharacters(in: .whitespacesAndNewlines)
                let user = username.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !server.isEmpty, !user.isEmpty else {
                    showWarning("服务器地址与账号不能为空")
                    return
                }
                if editing == nil && password.isEmpty {
                    showWarning("请填写应用密码")
                    return
                }
                let payload = StorageDevicePayload(
                    name: trimmedName,
                    deviceType: deviceType,
                    rootPath: server,
                    username: user,
                    password: password
                )
                if let editing {
                    try await env.api.putVoid("/storage/device/\(editing.id)", body: payload)
                } else {
                    let _: EmptyData = try await env.api.post("/storage/device", body: payload)
                }
            } else {
                let root = rootPath.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !root.isEmpty else {
                    showWarning("根路径不能为空")
                    return
                }
                let payload = StorageDevicePayload(name: trimmedName, deviceType: deviceType, rootPath: root)
                if let editing {
                    try await env.api.putVoid("/storage/device/\(editing.id)", body: payload)
                } else {
                    let _: EmptyData = try await env.api.post("/storage/device", body: payload)
                }
            }
            env.showMobileToast("操作成功", style: .success)
            onSaved()
            dismiss()
        } catch is CancellationError {
        } catch {
            errorText = apiMessage(error)
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    private func showWarning(_ message: String) {
        errorText = message
        env.showMobileToast(message, style: .warning)
    }
}
