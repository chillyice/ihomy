import SwiftUI
import Observation

// MARK: - 同步任务后台轮询中心(关窗后继续轮询,完成时全局 toast)

@MainActor
@Observable
final class StorageSyncCenter {
    static let shared = StorageSyncCenter()

    var syncing = false
    var progress: StorageSyncProgress?
    var result: StorageSyncProgress?
    var failureText: String?

    private var pollTask: Task<Void, Never>?
    private var completion: (() -> Void)?
    private var generation: Int?

    private init() {}

    func resetIfIdle(env: AppEnvironment) {
        if generation != env.session.sessionGeneration {
            pollTask?.cancel()
            finish()
            generation = env.session.sessionGeneration
        }
        guard !syncing else { return }
        progress = nil
        result = nil
        failureText = nil
        completion = nil
    }

    /// 同步表单关闭时调用:保留轮询任务,只断开页面回调。
    func detach(env: AppEnvironment) {
        guard generation == env.session.sessionGeneration else {
            resetIfIdle(env: env)
            return
        }
        completion = nil
        if syncing {
            env.showMobileToast("同步已启动，后台执行中")
        }
    }

    func start(
        env: AppEnvironment,
        deviceId: Int64,
        paths: [String],
        onDone: @escaping () -> Void
    ) async {
        resetIfIdle(env: env)
        guard !syncing else { return }
        let current = env.session.sessionGeneration
        syncing = true
        progress = nil
        result = nil
        failureText = nil
        completion = onDone
        do {
            let created: StorageTaskCreated = try await env.api.post(
                "/storage/map",
                body: StorageMapRequest(deviceId: deviceId, paths: paths)
            )
            guard current == generation, current == env.session.sessionGeneration else {
                resetIfIdle(env: env)
                return
            }
            let taskId = created.taskId
            pollTask = Task { [weak self] in
                await self?.poll(taskId: taskId, env: env, current: current)
            }
        } catch is CancellationError {
            guard current == generation else { return }
            syncing = false
            completion = nil
        } catch {
            guard current == generation, current == env.session.sessionGeneration else {
                resetIfIdle(env: env)
                return
            }
            syncing = false
            completion = nil
            let message = apiMessage(error)
            failureText = message
            env.showMobileToast(message, style: .error)
        }
    }

    private func poll(taskId: Int64, env: AppEnvironment, current: Int) async {
        while !Task.isCancelled, current == generation, current == env.session.sessionGeneration {
            do {
                let p: StorageSyncProgress = try await env.api.get("/storage/sync/progress/\(taskId)")
                if Task.isCancelled || current != generation || current != env.session.sessionGeneration { break }
                progress = p
                if p.isDone || p.isFailed {
                    syncing = false
                    if p.isDone {
                        result = p
                        let message = (p.message?.isEmpty == false) ? p.message! : "同步完成"
                        env.showMobileToast(message, style: .success)
                        let callback = completion
                        finish()
                        callback?()
                    } else {
                        let message = (p.message?.isEmpty == false) ? p.message! : "同步失败"
                        failureText = message
                        env.showMobileToast(message, style: .error)
                        finish()
                    }
                    return
                }
            } catch is CancellationError {
                break
            } catch {
                if current != generation || current != env.session.sessionGeneration { break }
                syncing = false
                let message = apiMessage(error)
                failureText = message
                env.showMobileToast(message, style: .error)
                finish()
                return
            }
            do {
                try await Task.sleep(nanoseconds: 1_000_000_000)
            } catch {
                break
            }
        }
        if current == generation {
            finish()
            resetIfIdle(env: env)
        }
    }

    private func finish() {
        syncing = false
        pollTask = nil
        completion = nil
    }
}

// MARK: - 目录树模型

struct StorageDirNode: Identifiable, Equatable {
    var id: String { path }
    let name: String
    let path: String
    var children: [StorageDirNode]?
}

@MainActor
@Observable
final class StorageDirTreeModel {
    var roots: [StorageDirNode] = []
    var expanded: Set<String> = []
    var loading: Set<String> = []
    var checked: Set<String> = []
    var rootLoading = false
    var errorText: String?

    private var deviceId: Int64 = 0
    private var rootPath = ""

    var checkedPaths: [String] {
        let all = Array(checked)
        return all.filter { path in
            !all.contains { other in
                other != path && other.count > path.count && other.hasPrefix(path + "/")
            }
        }
    }

    static func joinPath(_ parent: String, _ name: String) -> String {
        if parent.isEmpty || parent == "/" { return "/" + name }
        var base = parent
        while base.hasSuffix("/") && base.count > 1 { base.removeLast() }
        return base + "/" + name
    }

    func reset() {
        roots = []
        expanded = []
        loading = []
        checked = []
        rootLoading = false
        errorText = nil
        deviceId = 0
        rootPath = ""
    }

    func loadRoot(env: AppEnvironment, deviceId: Int64, rootPath: String) async {
        reset()
        self.deviceId = deviceId
        self.rootPath = rootPath
        rootLoading = true
        defer { rootLoading = false }
        do {
            let items: [StorageEntry] = try await env.api.get(
                "/storage/browse",
                query: [
                    URLQueryItem(name: "deviceId", value: String(deviceId)),
                    URLQueryItem(name: "path", value: rootPath),
                ]
            )
            guard deviceId == self.deviceId else { return }
            roots = items.filter { $0.isDir }.map {
                StorageDirNode(name: $0.name, path: Self.joinPath(rootPath, $0.name))
            }
        } catch is CancellationError {
        } catch {
            guard deviceId == self.deviceId else { return }
            let message = apiMessage(error)
            let text = message.isEmpty ? "读取目录失败" : message
            errorText = text
            env.showMobileToast(text, style: .error)
        }
    }

    func isExpanded(_ path: String) -> Bool { expanded.contains(path) }
    func isChecked(_ path: String) -> Bool { checked.contains(path) }
    func isLoading(_ path: String) -> Bool { loading.contains(path) }

    func node(at path: String) -> StorageDirNode? {
        Self.find(path, in: roots)
    }

    func toggleCheck(_ path: String) {
        if checked.contains(path) {
            checked.remove(path)
        } else {
            checked.insert(path)
        }
    }

    func toggleExpand(env: AppEnvironment, path: String) async {
        if expanded.contains(path) {
            expanded.remove(path)
            return
        }
        expanded.insert(path)
        guard let existing = node(at: path), existing.children == nil, !loading.contains(path) else { return }
        loading.insert(path)
        defer { loading.remove(path) }
        let device = deviceId
        do {
            let items: [StorageEntry] = try await env.api.get(
                "/storage/browse",
                query: [
                    URLQueryItem(name: "deviceId", value: String(device)),
                    URLQueryItem(name: "path", value: path),
                ]
            )
            guard device == deviceId else { return }
            let children = items.filter { $0.isDir }.map {
                StorageDirNode(name: $0.name, path: Self.joinPath(path, $0.name))
            }
            mutate(path) { $0.children = children }
        } catch is CancellationError {
        } catch {
            guard device == deviceId else { return }
            let message = apiMessage(error)
            let text = message.isEmpty ? "读取目录失败" : message
            errorText = text
            env.showMobileToast(text, style: .error)
            mutate(path) { $0.children = [] }
        }
    }

    private func mutate(_ path: String, _ body: (inout StorageDirNode) -> Void) {
        roots = Self.mutate(roots, path: path, body)
    }

    private static func mutate(_ nodes: [StorageDirNode], path: String, _ body: (inout StorageDirNode) -> Void) -> [StorageDirNode] {
        nodes.map { node in
            var copy = node
            if copy.path == path {
                body(&copy)
                return copy
            }
            if let children = copy.children {
                copy.children = mutate(children, path: path, body)
            }
            return copy
        }
    }

    private static func find(_ path: String, in nodes: [StorageDirNode]) -> StorageDirNode? {
        for node in nodes {
            if node.path == path { return node }
            if let children = node.children, let hit = find(path, in: children) { return hit }
        }
        return nil
    }
}

// MARK: - 从设备同步向导(对应 Web components/SyncDialog.vue)

struct StorageSyncSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    private let center = StorageSyncCenter.shared

    @State private var step = 1
    @State private var devices: [StorageDevice] = []
    @State private var loadingDevices = false
    @State private var devicesError: String?
    @State private var deviceId: Int64 = 0
    @State private var deviceName = ""
    @State private var tree = StorageDirTreeModel()

    private var customDevices: [StorageDevice] { devices.filter { $0.isCustom } }
    private var selectedDevice: StorageDevice? { devices.first(where: { $0.id == deviceId }) }

    private var progressPct: Int { center.progress?.percent ?? 0 }
    private var progressMessage: String {
        if let album = center.progress?.lastAlbum, !album.isEmpty {
            return "同步中… · \(album)"
        }
        return "同步中…"
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            VStack(spacing: 0) {
                ScrollView {
                    VStack(alignment: .leading, spacing: 12) {
                        if let devicesError, !devicesError.isEmpty, step == 1 {
                            ErrorBanner(message: devicesError) { Task { await loadDevices() } }
                        }
                        if step == 1 {
                            stepOne(palette: palette)
                        } else {
                            stepTwo(palette: palette)
                        }
                        progressArea(palette: palette)
                    }
                    .padding(16)
                }
                Divider().overlay(palette.border)
                footer(palette: palette)
            }
            .background(
                palette.isWarm
                    ? AnyView(WarmStudioPaperBackground(palette: palette).ignoresSafeArea())
                    : AnyView(palette.background.ignoresSafeArea())
            )
            .navigationTitle("从设备同步")
            .navigationBarTitleDisplayMode(.inline)
        }
        .presentationDetents([.large])
        .onAppear {
            center.resetIfIdle(env: env)
            Task { await loadDevices() }
        }
        .onDisappear {
            if center.syncing {
                center.detach(env: env)
            }
        }
        .onChange(of: center.result) { _, newValue in
            guard let newValue, newValue.isDone else { return }
            Task {
                try? await Task.sleep(nanoseconds: 800_000_000)
                dismiss()
            }
        }
    }

    // MARK: 步骤一:选设备

    @ViewBuilder
    private func stepOne(palette: ThemePalette) -> some View {
        Text("选择要同步的存储设备，勾选的目录将映射为层级相册")
            .font(.system(size: 13))
            .foregroundStyle(palette.textSecondary)
        if loadingDevices && customDevices.isEmpty {
            LoadingBlock()
        } else if customDevices.isEmpty {
            EmptyStateView(icon: "externaldrive", title: "还没有自定义设备，请先添加")
        } else {
            VStack(spacing: 10) {
                ForEach(customDevices) { device in
                    Button {
                        pickDevice(device)
                    } label: {
                        HStack(spacing: 12) {
                            Text(device.icon).font(.system(size: 22))
                            VStack(alignment: .leading, spacing: 2) {
                                Text(device.name)
                                    .font(.system(size: 14, weight: .semibold))
                                    .foregroundStyle(palette.text)
                                Text(device.deviceType)
                                    .font(.system(size: 11))
                                    .foregroundStyle(palette.textSecondary)
                            }
                            Spacer()
                            if deviceId == device.id {
                                Text("已选择")
                                    .font(.system(size: 11, weight: .semibold))
                                    .foregroundStyle(palette.green)
                                    .padding(.horizontal, 7)
                                    .padding(.vertical, 2)
                                    .background(palette.green.opacity(0.14), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                            }
                        }
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .strokeBorder(deviceId == device.id ? palette.brand : palette.border, lineWidth: deviceId == device.id ? 1.5 : 1)
                        )
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    // MARK: 步骤二:目录树

    @ViewBuilder
    private func stepTwo(palette: ThemePalette) -> some View {
        Text("勾选要同步到「\(deviceName)」的目录（含子目录）")
            .font(.system(size: 13))
            .foregroundStyle(palette.textSecondary)
        if let error = tree.errorText, !error.isEmpty {
            ErrorBanner(message: error) {
                Task { await tree.loadRoot(env: env, deviceId: deviceId, rootPath: rootPathFor(deviceId)) }
            }
        }
        CardBox(padding: 8) {
            if tree.rootLoading && tree.roots.isEmpty {
                LoadingBlock()
            } else if tree.roots.isEmpty {
                Text("暂无可同步的目录")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 30)
            } else {
                VStack(alignment: .leading, spacing: 0) {
                    ForEach(tree.roots) { node in
                        StorageTreeRowView(
                            node: node,
                            depth: 0,
                            model: tree,
                            onToggleCheck: { tree.toggleCheck($0.path) },
                            onToggleExpand: { target in
                                Task { await tree.toggleExpand(env: env, path: target.path) }
                            }
                        )
                    }
                }
            }
        }
    }

    // MARK: 进度 / 底部按钮

    @ViewBuilder
    private func progressArea(palette: ThemePalette) -> some View {
        if center.syncing {
            VStack(alignment: .leading, spacing: 6) {
                ProgressView(value: Double(progressPct), total: 100)
                    .tint(center.progress?.isDone == true ? palette.green : palette.brand)
                Text(progressMessage)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
            .padding(.top, 4)
        } else if let result = center.result, result.isDone {
            Text(result.message?.isEmpty == false ? result.message! : "同步完成")
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(palette.green)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.top, 4)
        } else if let failure = center.failureText, !failure.isEmpty {
            Text(failure)
                .font(.system(size: 13))
                .foregroundStyle(palette.danger)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.top, 4)
        }
    }

    private func footer(palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            if step == 2 && !center.syncing {
                Button("返回") {
                    step = 1
                    deviceId = 0
                    tree.reset()
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            }
            Spacer()
            Button(center.syncing ? "后台运行" : "取消") { dismiss() }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            if step == 2 && !center.syncing {
                Button("同步 \(tree.checkedPaths.count) 个目录") {
                    let paths = tree.checkedPaths
                    guard !paths.isEmpty, deviceId != 0 else { return }
                    Task {
                        await center.start(env: env, deviceId: deviceId, paths: paths, onDone: {})
                    }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                .disabled(tree.checkedPaths.isEmpty)
                .opacity(tree.checkedPaths.isEmpty ? 0.55 : 1)
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .background(palette.card.opacity(palette.isWarm ? 0.85 : 1))
    }

    // MARK: 数据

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

    private func rootPathFor(_ id: Int64) -> String {
        let type = devices.first(where: { $0.id == id })?.deviceType.uppercased() ?? ""
        return ["BAIDU", "NEXTCLOUD", "WEBDAV"].contains(type) ? "/" : ""
    }

    private func pickDevice(_ device: StorageDevice) {
        deviceId = device.id
        deviceName = device.name
        step = 2
        tree.reset()
        let rootPath = rootPathFor(device.id)
        Task { await tree.loadRoot(env: env, deviceId: device.id, rootPath: rootPath) }
    }
}

private struct StorageTreeRowView: View {
    @Environment(AppEnvironment.self) private var env
    let node: StorageDirNode
    let depth: Int
    let model: StorageDirTreeModel
    let onToggleCheck: (StorageDirNode) -> Void
    let onToggleExpand: (StorageDirNode) -> Void

    var body: some View {
        let palette = env.theme.palette
        let expanded = model.isExpanded(node.path)
        let checked = model.isChecked(node.path)
        let loading = model.isLoading(node.path)
        VStack(spacing: 0) {
            HStack(spacing: 4) {
                Button {
                    onToggleExpand(node)
                } label: {
                    HStack(spacing: 2) {
                        Image(systemName: expanded ? "chevron.down" : "chevron.right")
                            .font(.system(size: 10, weight: .semibold))
                            .foregroundStyle(palette.textTertiary)
                        if loading {
                            ProgressView().controlSize(.mini).tint(palette.brand)
                        }
                    }
                    .frame(width: 28, height: 28)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(expanded ? "收起目录" : "展开目录")

                Button {
                    onToggleCheck(node)
                } label: {
                    Image(systemName: checked ? "checkmark.square.fill" : "square")
                        .font(.system(size: 15))
                        .foregroundStyle(checked ? palette.brand : palette.textTertiary)
                        .frame(width: 26, height: 28)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(checked ? "取消勾选" : "勾选目录")

                Image(systemName: "folder.fill")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.brand.opacity(0.8))
                Text(node.name)
                    .font(.system(size: 13, weight: checked ? .semibold : .regular))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                Spacer(minLength: 0)
            }
            .padding(.leading, CGFloat(depth) * 18 + 4)
            .padding(.trailing, 10)
            .padding(.vertical, 4)
            .background(checked ? palette.brand.opacity(0.07) : Color.clear)

            if expanded, let children = node.children {
                if children.isEmpty {
                    Text("空目录")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textTertiary)
                        .padding(.leading, CGFloat(depth + 1) * 18 + 40)
                        .padding(.vertical, 6)
                        .frame(maxWidth: .infinity, alignment: .leading)
                } else {
                    ForEach(children) { child in
                        StorageTreeRowView(
                            node: child,
                            depth: depth + 1,
                            model: model,
                            onToggleCheck: onToggleCheck,
                            onToggleExpand: onToggleExpand
                        )
                    }
                }
            }
        }
    }
}
