import SwiftUI
import UIKit

// MARK: - 存储管理(对应 Web views/storage/Storage.vue + SyncDialog 入口)

struct StorageSettingsSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var scenePhase

    @Binding var defaultDeviceId: Int64
    var onBrowse: (StorageDevice) -> Void = { _ in }
    var onDevicesChanged: () -> Void = {}

    @State private var devices: [StorageDevice] = []
    @State private var loadingDevices = false
    @State private var devicesError: String?
    @State private var baidu: StorageBaiduCredential?
    @State private var loadingBaidu = false
    @State private var baiduError: String?
    @State private var clearingThumbs = false
    @State private var authorizingBaidu = false
    @State private var showDeviceEditor = false
    @State private var editingDevice: StorageDevice?
    @State private var deviceToDelete: StorageDevice?
    @State private var showDeleteDeviceConfirm = false
    @State private var syncVisible = false

    private var isMobile: Bool { env.layout.isMobileLayout }
    private var isOwner: Bool { env.session.isOwner }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    devicesCard(palette: palette)
                    if isOwner {
                        baiduCard(palette: palette)
                    }
                    syncCard(palette: palette)
                }
                .padding(16)
                .frame(maxWidth: 900)
                .frame(maxWidth: .infinity)
            }
            .background(sheetBackground(palette))
            .navigationTitle("存储管理")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                        .foregroundStyle(palette.brand)
                }
            }
        }
        .presentationDetents([.large])
        .task {
            await loadDevices()
            if isOwner { await loadBaidu() }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active, isOwner {
                Task { await loadBaidu() }
            }
        }
        .sheet(isPresented: $showDeviceEditor) {
            StorageDeviceEditorSheet(editing: editingDevice, baidu: baidu) {
                Task {
                    await loadDevices()
                    if isOwner { await loadBaidu() }
                    onDevicesChanged()
                }
            }
        }
        .sheet(isPresented: $syncVisible) {
            StorageSyncSheet()
        }
        .confirmationDialog(
            "删除确认",
            isPresented: $showDeleteDeviceConfirm,
            titleVisibility: .visible,
            presenting: deviceToDelete
        ) { device in
            Button("删除", role: .destructive) { Task { await removeDevice(device) } }
            Button("取消", role: .cancel) {}
        } message: { _ in
            Text("确定删除吗？删除后无法恢复。")
        }
    }

    @ViewBuilder
    private func sheetBackground(_ palette: ThemePalette) -> some View {
        if palette.isWarm {
            WarmStudioPaperBackground(palette: palette).ignoresSafeArea()
        } else {
            palette.background.ignoresSafeArea()
        }
    }

    // MARK: - 设备管理卡

    @ViewBuilder
    private func devicesCard(palette: ThemePalette) -> some View {
        CardBox(padding: 16) {
            VStack(alignment: .leading, spacing: 12) {
                sectionLabel("存储设备", palette: palette)
                if isOwner {
                    Button {
                        editingDevice = nil
                        showDeviceEditor = true
                    } label: {
                        Text("添加设备")
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                }
                if let devicesError, !devicesError.isEmpty {
                    ErrorBanner(message: devicesError) { Task { await loadDevices() } }
                }
                if loadingDevices && devices.isEmpty {
                    LoadingBlock()
                } else if devices.isEmpty {
                    EmptyStateView(icon: "externaldrive", title: "暂无数据")
                } else {
                    VStack(spacing: 8) {
                        ForEach(devices) { device in
                            deviceRow(device, palette: palette)
                        }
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
                            Text("\(device.deviceType)\(device.isCustom ? " · \(device.displayRootPath)" : "")")
                                .font(.system(size: 11))
                                .foregroundStyle(palette.textSecondary)
                                .lineLimit(1)
                        }
                        Spacer(minLength: 0)
                    }
                    HStack(spacing: 6) {
                        Spacer()
                        if canBrowse {
                            iconAction("folder", label: "浏览", palette: palette) { onBrowse(device) }
                        }
                        if canSetDefault {
                            iconAction("star", label: "设为默认", palette: palette, tint: palette.green) { setDefault(device) }
                        }
                        if canEdit {
                            iconAction("pencil", label: "编辑", palette: palette) {
                                editingDevice = device
                                showDeviceEditor = true
                            }
                            iconAction("trash", label: "删除", palette: palette, tint: palette.danger) {
                                deviceToDelete = device
                                showDeleteDeviceConfirm = true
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
                    Text(device.deviceType)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 90, alignment: .leading)
                    Text(device.displayRootPath.isEmpty ? "—" : device.displayRootPath)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                        .truncationMode(.middle)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    HStack(spacing: 4) {
                        if canBrowse {
                            iconAction("folder", label: "浏览", palette: palette) { onBrowse(device) }
                        }
                        if canSetDefault {
                            iconAction("star", label: "设为默认", palette: palette, tint: palette.green) { setDefault(device) }
                        }
                        if canEdit {
                            iconAction("pencil", label: "编辑", palette: palette) {
                                editingDevice = device
                                showDeviceEditor = true
                            }
                            iconAction("trash", label: "删除", palette: palette, tint: palette.danger) {
                                deviceToDelete = device
                                showDeleteDeviceConfirm = true
                            }
                        }
                    }
                    .frame(width: 130, alignment: .trailing)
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

    // MARK: - 百度网盘接入卡

    @ViewBuilder
    private func baiduCard(palette: ThemePalette) -> some View {
        CardBox(padding: 16) {
            VStack(alignment: .leading, spacing: 12) {
                sectionLabel("百度网盘接入", palette: palette)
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
                        Spacer()
                    }
                    callbackURLRow(palette: palette)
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
    }

    private func callbackURLRow(palette: ThemePalette) -> some View {
        let url = StorageURLs.baiduCallbackURLString
        return Group {
            if isMobile {
                VStack(alignment: .leading, spacing: 6) {
                    Text("回调页地址(需与开放平台「授权回调页地址」一致):")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                    HStack(alignment: .top, spacing: 8) {
                        Text(url)
                            .font(.system(size: 11, design: .monospaced))
                            .foregroundStyle(palette.text)
                            .textSelection(.enabled)
                            .fixedSize(horizontal: false, vertical: true)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                        Button("复制") { copyCallbackURL() }
                            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    }
                }
            } else {
                HStack(alignment: .center, spacing: 8) {
                    Text("回调页地址(需与开放平台「授权回调页地址」一致):")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                    Text(url)
                        .font(.system(size: 11, design: .monospaced))
                        .foregroundStyle(palette.text)
                        .textSelection(.enabled)
                        .lineLimit(2)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                    Button("复制") { copyCallbackURL() }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                }
            }
        }
    }

    private func statusTag(text: String, color: Color, palette: ThemePalette) -> some View {
        Text(text)
            .font(.system(size: 11, weight: .semibold))
            .foregroundStyle(color)
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .background(color.opacity(0.14), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
    }

    // MARK: - 目录映射同步卡

    private func syncCard(palette: ThemePalette) -> some View {
        CardBox(padding: 16) {
            VStack(alignment: .leading, spacing: 10) {
                sectionLabel("从设备同步（目录映射）", palette: palette)
                Text("勾选设备目录后建立同层级相册映射：照片以记录形式展示，文件保留在原设备，不拷贝到 ihomy 服务器。删除映射相册不影响设备文件。")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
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
                    }
                }
            }
        }
    }

    private func sectionLabel(_ text: String, palette: ThemePalette) -> some View {
        Text(text)
            .font(.system(size: 12, weight: .semibold))
            .foregroundStyle(palette.textSecondary)
    }

    private func iconAction(_ symbol: String, label: String, palette: ThemePalette, tint: Color? = nil, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(tint ?? palette.textSecondary)
                .frame(width: 28, height: 28)
                .background(palette.card.opacity(0.7), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }

    // MARK: - 数据与操作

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
        deviceToDelete = nil
        do {
            try await env.api.deleteVoid("/storage/device/\(device.id)")
            env.showMobileToast("操作成功", style: .success)
            if defaultDeviceId == device.id {
                defaultDeviceId = 0
                UserDefaults.standard.set(0, forKey: "ihomy:default-storage")
            }
            await loadDevices()
            onDevicesChanged()
        } catch {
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
        do {
            let result: StorageBaiduAuthUrl = try await env.api.get(
                "/storage/baidu/auth/url",
                query: [URLQueryItem(name: "redirectUri", value: StorageURLs.baiduCallbackURLString)]
            )
            guard let raw = result.url, let url = URL(string: raw) else {
                env.showMobileToast("授权地址无效", style: .error)
                return
            }
            _ = await openURL(url)
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    private func copyCallbackURL() {
        UIPasteboard.general.string = StorageURLs.baiduCallbackURLString
        env.showMobileToast("已复制", style: .success)
    }

    @MainActor
    private func clearThumbs() async {
        guard !clearingThumbs else { return }
        clearingThumbs = true
        defer { clearingThumbs = false }
        do {
            let count: Int = try await env.api.delete("/storage/thumbs")
            env.showMobileToast("已清理 \(count) 个缩略图,下次打开相册会重新生成", style: .success)
        } catch {
            env.showMobileToast("操作失败", style: .error)
        }
    }
}

// MARK: - 设备编辑弹窗(对应 Web Storage.vue el-dialog)

private struct StorageDeviceTypeChoice: Identifiable {
    let id: String
    let label: String
    var title: String { label.isEmpty ? id : label }
}

private let storageDeviceTypeChoices: [StorageDeviceTypeChoice] = [
    StorageDeviceTypeChoice(id: "NAS", label: "NAS"),
    StorageDeviceTypeChoice(id: "REMOTE", label: "REMOTE"),
    StorageDeviceTypeChoice(id: "MOUNT", label: "MOUNT"),
    StorageDeviceTypeChoice(id: "NEXTCLOUD", label: "Nextcloud"),
    StorageDeviceTypeChoice(id: "WEBDAV", label: "WebDAV"),
    StorageDeviceTypeChoice(id: "BAIDU", label: "百度网盘"),
]

private struct StorageDeviceEditorSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let editing: StorageDevice?
    let baidu: StorageBaiduCredential?
    var onSaved: () -> Void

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

    private var secretKeySet: Bool
    private var signKeySet: Bool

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
                        fieldLabel("设备类型", palette: palette)
                        Picker("设备类型", selection: $deviceType) {
                            ForEach(storageDeviceTypeChoices) { choice in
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
            .background(sheetBackground(palette))
            .navigationTitle(editing == nil ? "添加设备" : "编辑")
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
    private func sheetBackground(_ palette: ThemePalette) -> some View {
        if palette.isWarm {
            WarmStudioPaperBackground(palette: palette).ignoresSafeArea()
        } else {
            palette.background.ignoresSafeArea()
        }
    }

    private func fieldLabel(_ text: String, palette: ThemePalette) -> some View {
        Text(text)
            .font(.system(size: 12, weight: .semibold))
            .foregroundStyle(palette.textSecondary)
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
            fieldLabel(label, palette: palette)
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
            env.showMobileToast("名称不能为空", style: .warning)
            return
        }
        saving = true
        defer { saving = false }
        do {
            if isBaidu {
                let id = appId.trimmingCharacters(in: .whitespacesAndNewlines)
                let key = appKey.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !id.isEmpty, !key.isEmpty else {
                    env.showMobileToast("AppID 和 AppKey 不能为空", style: .warning)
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
                    env.showMobileToast("服务器地址与账号不能为空", style: .warning)
                    return
                }
                if editing == nil && password.isEmpty {
                    env.showMobileToast("请填写应用密码", style: .warning)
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
                    env.showMobileToast("根路径不能为空", style: .warning)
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
}
