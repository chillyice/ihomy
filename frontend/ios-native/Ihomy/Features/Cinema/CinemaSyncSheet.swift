import SwiftUI

/// 从设备同步的目标类型：映射目录为放映厅视频或音乐曲库。
enum CinemaSyncTarget: String {
    case video
    case music

    var title: String { "从设备同步" }
    var hint: String {
        switch self {
        case .video: return "选择要同步的存储设备，勾选的目录下的视频将映射进视频库"
        case .music: return "选择要同步的存储设备，勾选的目录下的音频将映射进曲库"
        }
    }
}

/// 从设备同步向导：对应 Web `SyncDialog.vue`（target = video / music）。
/// 选设备 → 懒加载目录树勾选（仅列目录）→ 提交目录映射 → 每秒轮询进度。
struct CinemaSyncSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let target: CinemaSyncTarget
    var onSynced: () -> Void = {}

    @State private var step = 1
    @State private var devices: [CinemaStorageDevice] = []
    @State private var loadingDevices = false
    @State private var selectedDevice: CinemaStorageDevice?

    @State private var children: [String: [CinemaStorageNode]] = [:]
    @State private var browse = DirectoryBrowseRequests()
    @State private var expanded: Set<String> = []
    @State private var checked: Set<String> = []

    @State private var syncing = false
    @State private var progress: CinemaStorageProgress?
    @State private var resultMessage: String?
    @State private var pollTask: Task<Void, Never>?
    @State private var activeTaskId: String?
    @State private var syncGeneration: Int?
    @State private var toastText: String?
    @State private var toastStyle: MobileToastStyle = .normal
    @State private var toastTask: Task<Void, Never>?

    private var palette: ThemePalette { env.theme.palette }
    private var deviceId: Int64 { selectedDevice?.id ?? 0 }
    private var deviceName: String { selectedDevice?.displayName ?? "" }

    private var rootPath: String {
        guard let selectedDevice else { return "" }
        let type = (selectedDevice.deviceType ?? "").uppercased()
        return ["BAIDU", "NEXTCLOUD", "WEBDAV"].contains(type) ? "/" : ""
    }

    private var visibleRows: [CinemaSyncVisibleRow] {
        var rows: [CinemaSyncVisibleRow] = []
        func append(parent: String, level: Int) {
            guard let nodes = children[parent] else { return }
            for node in nodes {
                rows.append(CinemaSyncVisibleRow(node: node, level: level))
                if expanded.contains(node.path) {
                    append(parent: node.path, level: level + 1)
                }
            }
        }
        append(parent: rootPath, level: 0)
        return rows
    }

    /// 勾选的目录：剔除已被勾选祖先覆盖的子目录（后端递归整个子树）。
    private var checkedPaths: [String] {
        var result: [String] = []
        for row in visibleRows where checked.contains(row.node.path) {
            let path = row.node.path
            let covered = result.contains { parent in
                if parent == "/" { return path != "/" && path.hasPrefix("/") }
                return path.hasPrefix(parent + "/")
            }
            if !covered { result.append(path) }
        }
        return result
    }

    private var progressPct: Int {
        guard let progress, let total = progress.totalDirs, total > 0 else { return 0 }
        let done = progress.doneDirs ?? 0
        return min(100, Int((Double(done) / Double(total) * 100).rounded()))
    }

    private var progressMessage: String {
        if let last = progress?.lastAlbum, !last.isEmpty {
            return "同步中… · \(last)"
        }
        return "同步中…"
    }

    var body: some View {
        let palette = self.palette
        VStack(spacing: 0) {
            header
            Rectangle().fill(palette.border).frame(height: 1)
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    if loadingDevices && devices.isEmpty {
                        LoadingBlock()
                    } else if step == 1 {
                        deviceStep
                    } else {
                        treeStep
                    }
                    if syncing {
                        VStack(alignment: .leading, spacing: 6) {
                            ProgressView(value: Double(progressPct), total: 100)
                                .tint(progress?.status == "DONE" ? palette.green : palette.brand)
                            Text(progressMessage)
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)
                        }
                        .padding(.top, 12)
                    } else if let resultMessage, !resultMessage.isEmpty {
                        Text(resultMessage)
                            .font(.system(size: 13))
                            .foregroundStyle(palette.text)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                            .padding(.top, 8)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 14)
            }
            .frame(maxHeight: .infinity)
            footer
        }
        .background(palette.card.ignoresSafeArea())
        .overlay(alignment: .top) {
            if let toastText {
                Text(toastText)
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.brandText)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(
                        (toastStyle == .error ? palette.danger : toastStyle == .success ? palette.green : palette.brand),
                        in: Capsule()
                    )
                    .padding(.top, 6)
                    .transition(.move(edge: .top).combined(with: .opacity))
                    .allowsHitTesting(false)
                    .zIndex(30)
            }
        }
        .task { await loadDevices() }
        .onDisappear {
            pollTask?.cancel()
            pollTask = nil
            if syncing, let activeTaskId, syncGeneration == env.session.sessionGeneration {
                CinemaSyncBackground.shared.handOff(taskId: activeTaskId, env: env, target: target)
            }
            syncing = false
            toastTask?.cancel()
        }
    }

    // MARK: - 头部 / 底部

    private var header: some View {
        let palette = self.palette
        return HStack(alignment: .center, spacing: 8) {
            Text(target.title)
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(palette.text)
            Spacer(minLength: 8)
            Button {
                dismiss()
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 30, height: 30)
                    .background(palette.backgroundSecondary.opacity(0.7), in: Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("关闭")
        }
        .padding(.horizontal, 20)
        .padding(.top, 16)
        .padding(.bottom, 12)
    }

    private var footer: some View {
        let palette = self.palette
        return VStack(spacing: 0) {
            Rectangle().fill(palette.border).frame(height: 1)
            HStack(spacing: 8) {
                Spacer(minLength: 0)
                if step == 2 && !syncing {
                    Button("返回") {
                        browse = DirectoryBrowseRequests()
                        step = 1
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                }
                Button(syncing ? "后台运行" : "取消") {
                    if syncing {
                        dismiss()
                    } else {
                        dismiss()
                    }
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette))
                if step == 2 && !syncing {
                    Button("同步 \(checkedPaths.count) 个目录") {
                        start()
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                    .opacity(checkedPaths.isEmpty ? 0.5 : 1)
                    .disabled(checkedPaths.isEmpty)
                }
            }
            .padding(.horizontal, 20)
            .padding(.top, 12)
            .padding(.bottom, 14)
        }
    }

    // MARK: - 步骤一：选择设备

    @ViewBuilder
    private var deviceStep: some View {
        let palette = self.palette
        Text(target.hint)
            .font(.system(size: 13))
            .foregroundStyle(palette.textSecondary)
            .padding(.bottom, 12)
        if devices.isEmpty {
            EmptyStateView(icon: "externaldrive", title: "还没有自定义设备，请先添加")
        } else {
            VStack(spacing: 10) {
                ForEach(devices) { device in
                    deviceRow(device)
                }
            }
        }
    }

    private func deviceRow(_ device: CinemaStorageDevice) -> some View {
        let palette = self.palette
        let active = selectedDevice?.id == device.id
        return Button {
            pickDevice(device)
        } label: {
            HStack(spacing: 12) {
                Text(device.icon).font(.system(size: 22))
                VStack(alignment: .leading, spacing: 2) {
                    Text(device.displayName)
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                    Text(device.typeLabel)
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                }
                Spacer(minLength: 8)
                if active {
                    TagChip(text: "已选择", tint: palette.leafInk, wash: palette.leafWash)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .strokeBorder(active ? palette.brand : palette.border, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
    }

    // MARK: - 步骤二：目录树

    @ViewBuilder
    private var treeStep: some View {
        let palette = self.palette
        Text("勾选要同步到「\(deviceName)」的目录（含子目录）")
            .font(.system(size: 13))
            .foregroundStyle(palette.textSecondary)
            .padding(.bottom, 12)
        ScrollView {
            VStack(alignment: .leading, spacing: 2) {
                if browse.isLoading(rootPath) {
                    HStack(spacing: 8) {
                        ProgressView().controlSize(.small)
                        Text("加载中…")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    }
                    .padding(.vertical, 20)
                    .frame(maxWidth: .infinity)
                } else if let error = browse.error(rootPath) {
                    ErrorBanner(message: error) { loadChildren(path: rootPath) }
                } else if let nodes = children[rootPath], nodes.isEmpty {
                    Text("空目录")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                        .padding(.vertical, 16)
                        .frame(maxWidth: .infinity)
                } else if children[rootPath] == nil {
                    Text("加载中…")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                        .padding(.vertical, 16)
                        .frame(maxWidth: .infinity)
                } else {
                    ForEach(visibleRows) { row in
                        nodeRow(row)
                        if expanded.contains(row.node.path) {
                            if browse.isLoading(row.node.path) {
                                HStack(spacing: 6) {
                                    ProgressView().controlSize(.mini)
                                    Text("加载中…")
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.textSecondary)
                                }
                                .padding(.leading, CGFloat(row.level + 1) * 18 + 30)
                                .padding(.vertical, 5)
                            } else if let error = browse.error(row.node.path) {
                                ErrorBanner(message: error) { loadChildren(path: row.node.path) }
                                    .padding(.leading, CGFloat(row.level + 1) * 18)
                            } else if children[row.node.path]?.isEmpty == true {
                                Text("空目录")
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.textTertiary)
                                    .padding(.leading, CGFloat(row.level + 1) * 18 + 30)
                                    .padding(.vertical, 5)
                            }
                        }
                    }
                }
            }
            .padding(8)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .frame(minHeight: 220, maxHeight: 380)
        .background(palette.backgroundSecondary.opacity(0.35), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    private func nodeRow(_ row: CinemaSyncVisibleRow) -> some View {
        let palette = self.palette
        let node = row.node
        let isExpanded = expanded.contains(node.path)
        let isChecked = checked.contains(node.path)
        return HStack(spacing: 4) {
            Button {
                toggleExpand(node)
            } label: {
                Image(systemName: isExpanded ? "chevron.down" : "chevron.right")
                    .font(.system(size: 10, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 22, height: 26)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(isExpanded ? "收起目录" : "展开目录")

            Button {
                toggleChecked(node.path)
            } label: {
                ZStack {
                    RoundedRectangle(cornerRadius: 4, style: .continuous)
                        .fill(isChecked ? palette.brand : Color.clear)
                        .frame(width: 16, height: 16)
                    RoundedRectangle(cornerRadius: 4, style: .continuous)
                        .strokeBorder(isChecked ? palette.brand : palette.border, lineWidth: 1)
                        .frame(width: 16, height: 16)
                    if isChecked {
                        Image(systemName: "checkmark")
                            .font(.system(size: 9, weight: .bold))
                            .foregroundStyle(palette.brandText)
                    }
                }
                .frame(width: 26, height: 26)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(isChecked ? "取消勾选 \(node.name)" : "勾选 \(node.name)")

            HStack(spacing: 4) {
                Image(systemName: "folder")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.warning)
                Text(node.name)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
            }
            .padding(.vertical, 5)
            .padding(.leading, CGFloat(row.level) * 18)
            Spacer(minLength: 0)
        }
        .contentShape(Rectangle())
    }

    // MARK: - 数据与操作

    @MainActor
    private func loadDevices() async {
        loadingDevices = true
        defer { loadingDevices = false }
        do {
            let list: [CinemaStorageDevice] = try await env.api.get("/storage/device/list")
            devices = list.filter { $0.id != 0 }
        } catch {
            showToast(apiMessage(error), style: .error)
            devices = []
        }
    }

    private func pickDevice(_ device: CinemaStorageDevice) {
        selectedDevice = device
        children = [:]
        browse = DirectoryBrowseRequests()
        expanded = []
        checked = []
        resultMessage = nil
        step = 2
        loadChildren(path: rootPath)
    }

    private func joinPath(_ parent: String, _ name: String) -> String {
        if parent.isEmpty || parent == "/" { return "/" + name }
        return parent.replacingOccurrences(of: "/$", with: "", options: .regularExpression) + "/" + name
    }

    private func loadChildren(path: String) {
        guard let request = browse.begin(deviceId: deviceId, path: path) else { return }
        Task { @MainActor in
            do {
                let entries: [CinemaStorageEntry] = try await env.api.get("/storage/browse", query: request.query)
                guard browse.finish(request) else { return }
                children[path] = entries.filter { $0.isDir == true }.compactMap { entry in
                    guard let name = entry.name, !name.isEmpty else { return nil }
                    return CinemaStorageNode(name: name, path: joinPath(path, name))
                }
            } catch {
                _ = browse.finish(request, error: apiMessage(error))
            }
        }
    }

    private func toggleExpand(_ node: CinemaStorageNode) {
        if expanded.contains(node.path) {
            expanded.remove(node.path)
        } else {
            expanded.insert(node.path)
            loadChildren(path: node.path)
        }
    }

    private func toggleChecked(_ path: String) {
        if checked.contains(path) {
            checked.remove(path)
        } else {
            checked.insert(path)
        }
    }

    private func start() {
        let paths = checkedPaths
        guard !paths.isEmpty, deviceId != 0 else { return }
        syncing = true
        resultMessage = nil
        progress = nil
        let body = CinemaStorageMapRequest(deviceId: deviceId, paths: paths)
        let endpoint: String
        switch target {
        case .video: endpoint = "/video/map"
        case .music: endpoint = "/music/map"
        }
        let generation = env.session.sessionGeneration
        syncGeneration = generation
        Task { @MainActor in
            do {
                guard generation == env.session.sessionGeneration else { return }
                let response: CinemaStorageMapResponse = try await env.api.post(endpoint, body: body)
                guard generation == env.session.sessionGeneration else { return }
                guard let taskId = response.taskId, !taskId.isEmpty else {
                    syncing = false
                    showToast("同步任务创建失败", style: .error)
                    return
                }
                guard syncing else {
                    CinemaSyncBackground.shared.handOff(taskId: taskId, env: env, target: target)
                    return
                }
                activeTaskId = taskId
                pollTask?.cancel()
                pollTask = Task { @MainActor in
                    await poll(taskId: taskId, generation: generation)
                }
            } catch {
                syncing = false
                showToast(apiMessage(error), style: .error)
            }
        }
    }

    private func poll(taskId: String, generation: Int) async {
        while !Task.isCancelled, generation == env.session.sessionGeneration {
            do {
                let p: CinemaStorageProgress = try await env.api.get("/storage/sync/progress/\(taskId)")
                guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
                progress = p
                if p.status == "DONE" {
                    syncing = false
                    resultMessage = p.message?.isEmpty == false ? p.message : "同步完成"
                    showToast(p.message?.isEmpty == false ? p.message! : "同步完成", style: .success)
                    activeTaskId = nil
                    onSynced()
                    try? await Task.sleep(nanoseconds: 800_000_000)
                    if !Task.isCancelled { dismiss() }
                    return
                }
                if p.status == "FAILED" {
                    syncing = false
                    activeTaskId = nil
                    showToast(p.message?.isEmpty == false ? p.message! : "同步失败", style: .error)
                    return
                }
            } catch {
                if Task.isCancelled { return }
                syncing = false
                activeTaskId = nil
                showToast(apiMessage(error), style: .error)
                return
            }
            try? await Task.sleep(nanoseconds: 1_000_000_000)
        }
    }

    private func showToast(_ text: String, style: MobileToastStyle) {
        toastTask?.cancel()
        toastStyle = style
        withAnimation(.easeOut(duration: 0.18)) { toastText = text }
        toastTask = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 2_400_000_000)
            guard !Task.isCancelled else { return }
            withAnimation(.easeIn(duration: 0.2)) {
                if toastText == text { toastText = nil }
            }
        }
    }
}

/// 音乐和视频映射共用后台进度接口。按会话隔离刷新和回调，避免切换家庭后沿用旧任务。
@MainActor
@Observable
final class CinemaSyncBackground {
    static let shared = CinemaSyncBackground()
    private var refreshing: Set<String> = []
    private var polling: Set<String> = []

    private func key(_ target: CinemaSyncTarget, env: AppEnvironment) -> String {
        "\(env.session.familyScopeKey)|\(env.session.sessionGeneration)|\(target.rawValue)"
    }

    func isRefreshing(_ target: CinemaSyncTarget, env: AppEnvironment) -> Bool {
        refreshing.contains(key(target, env: env))
    }

    func refresh(_ target: CinemaSyncTarget, env: AppEnvironment) async {
        let scope = key(target, env: env)
        guard env.session.isLoggedIn, refreshing.insert(scope).inserted else { return }
        defer { refreshing.remove(scope) }
        do {
            let response: CinemaStorageMapResponse = try await env.api.post(
                "/\(target.rawValue)/refresh", body: EmptyBody()
            )
            guard !Task.isCancelled, scope == key(target, env: env) else { return }
            guard let taskId = response.taskId, !taskId.isEmpty else {
                env.showMobileToast("未获得刷新任务编号，请重试", style: .error)
                return
            }
            env.showMobileToast("刷新任务已开始，完成后自动刷新列表", style: .success)
            await watch(taskId: taskId, env: env, target: target, scope: scope)
        } catch {
            if !Task.isCancelled, scope == key(target, env: env) {
                env.showMobileToast(apiMessage(error), style: .error)
            }
        }
    }

    func handOff(taskId: String, env: AppEnvironment, target: CinemaSyncTarget) {
        let scope = key(target, env: env)
        Task { await watch(taskId: taskId, env: env, target: target, scope: scope) }
    }

    private func watch(taskId: String, env: AppEnvironment, target: CinemaSyncTarget, scope: String) async {
        let id = "\(scope)|\(taskId)"
        guard polling.insert(id).inserted else { return }
        defer { polling.remove(id) }
        while !Task.isCancelled, scope == key(target, env: env) {
            do {
                let progress: CinemaStorageProgress = try await env.api.get("/storage/sync/progress/\(taskId)")
                guard !Task.isCancelled, scope == key(target, env: env) else { return }
                if progress.status == "DONE" {
                    env.showMobileToast(progress.message?.isEmpty == false ? progress.message! : "同步完成", style: .success)
                    NotificationCenter.default.post(name: .cinemaSyncFinished, object: target.rawValue)
                    return
                }
                if progress.status == "FAILED" {
                    env.showMobileToast(progress.message?.isEmpty == false ? progress.message! : "同步失败", style: .error)
                    return
                }
                try await Task.sleep(nanoseconds: 1_000_000_000)
            } catch {
                if !Task.isCancelled, scope == key(target, env: env) {
                    env.showMobileToast(apiMessage(error), style: .error)
                }
                return
            }
        }
    }
}

extension Notification.Name {
    static let cinemaSyncFinished = Notification.Name("ihomy.cinema.syncFinished")
}
