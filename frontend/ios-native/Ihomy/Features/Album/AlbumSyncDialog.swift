import SwiftUI

/// 从设备同步向导:对应 Web `SyncDialog.vue`(album 目标)。
/// 选设备 → 懒加载目录树勾选(仅列目录) → 提交目录映射 → 每秒轮询进度。
struct AlbumSyncDialog: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let toastState: AlbumToastState
    let onSynced: () -> Void

    @State private var step = 1
    @State private var devices: [AlbumStorageDevice] = []
    @State private var loadingDevices = false
    @State private var selectedDevice: AlbumStorageDevice?

    @State private var children: [String: [AlbumSyncNode]] = [:]
    @State private var loadedPaths: Set<String> = []
    @State private var loadingPaths: Set<String> = []
    @State private var expanded: Set<String> = []
    @State private var checked: Set<String> = []

    @State private var syncing = false
    @State private var progress: AlbumStorageProgress?
    @State private var resultMessage: String?
    @State private var pollTask: Task<Void, Never>?

    private var palette: ThemePalette { env.theme.palette }

    private var deviceId: Int64 { selectedDevice?.id ?? 0 }

    private var deviceName: String { selectedDevice?.name ?? "" }

    private var rootPath: String {
        guard let selectedDevice else { return "" }
        let type = (selectedDevice.deviceType ?? "").uppercased()
        return ["BAIDU", "NEXTCLOUD", "WEBDAV"].contains(type) ? "/" : ""
    }

    private var visibleRows: [AlbumSyncVisibleRow] {
        var rows: [AlbumSyncVisibleRow] = []
        func append(parent: String, level: Int) {
            guard let nodes = children[parent] else { return }
            for node in nodes {
                rows.append(AlbumSyncVisibleRow(node: node, level: level))
                if expanded.contains(node.path) {
                    append(parent: node.path, level: level + 1)
                }
            }
        }
        append(parent: rootPath, level: 0)
        return rows
    }

    /// 勾选的目录:剔除以勾选祖先为前缀的子目录(后端递归整个子树)。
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

    private var progressStatusDone: Bool {
        progress?.status == "DONE"
    }

    private var progressMessage: String {
        if let last = progress?.lastAlbum, !last.isEmpty {
            return "同步中 · \(last)"
        }
        return "同步中"
    }

    var body: some View {
        VStack(spacing: 0) {
            header
            Rectangle()
                .fill(palette.border)
                .frame(height: 1)
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    if step == 1 {
                        deviceStep
                    } else {
                        treeStep
                    }
                    if syncing {
                        syncProgress
                    } else if let resultMessage, !resultMessage.isEmpty {
                        Text(resultMessage)
                            .font(.system(size: 13))
                            .foregroundStyle(palette.text)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(
                                palette.backgroundSecondary,
                                in: RoundedRectangle(cornerRadius: 6, style: .continuous)
                            )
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
            AlbumToastView(state: toastState, palette: palette)
                .padding(.top, 6)
                .zIndex(30)
        }
        .task {
            await loadDevices()
        }
        .onDisappear {
            pollTask?.cancel()
            pollTask = nil
            syncing = false
        }
    }

    // MARK: - 头部 / 底部

    private var header: some View {
        HStack(alignment: .center, spacing: 8) {
            Text("从设备同步")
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
        VStack(spacing: 0) {
            Rectangle()
                .fill(palette.border)
                .frame(height: 1)
            HStack(spacing: 8) {
                Spacer(minLength: 0)
                if step == 2 && !syncing {
                    Button("返回") {
                        step = 1
                    }
                    .buttonStyle(AlbumButtonStyle(palette: palette, kind: .ghost))
                }
                Button(syncing ? "后台运行" : "取消") {
                    dismiss()
                }
                .buttonStyle(AlbumButtonStyle(palette: palette, kind: .ghost))
                if step == 2 && !syncing {
                    Button("同步 \(checkedPaths.count) 个目录") {
                        start()
                    }
                    .buttonStyle(AlbumButtonStyle(palette: palette, kind: .primary))
                    .opacity(checkedPaths.isEmpty || syncing ? 0.5 : 1)
                    .disabled(checkedPaths.isEmpty || syncing)
                }
            }
            .padding(.horizontal, 20)
            .padding(.top, 12)
            .padding(.bottom, 14)
        }
    }

    // MARK: - 步骤一:选择设备

    @ViewBuilder
    private var deviceStep: some View {
        Text("选择要同步的存储设备，勾选的目录将映射为层级相册")
            .font(.system(size: 13))
            .foregroundStyle(palette.textSecondary)
            .padding(.bottom, 12)
        if loadingDevices {
            LoadingBlock()
        } else if devices.isEmpty {
            EmptyStateView(icon: "externaldrive", title: "还没有自定义设备，请先添加")
        } else {
            VStack(spacing: 10) {
                ForEach(devices) { device in
                    deviceRow(device)
                }
            }
        }
    }

    private func deviceRow(_ device: AlbumStorageDevice) -> some View {
        let active = selectedDevice?.id == device.id
        return Button {
            pickDevice(device)
        } label: {
            HStack(spacing: 12) {
                Text(device.icon)
                    .font(.system(size: 22))
                VStack(alignment: .leading, spacing: 2) {
                    Text(device.name)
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
            .background(
                palette.backgroundSecondary.opacity(0.55),
                in: RoundedRectangle(cornerRadius: 14, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .strokeBorder(active ? palette.brand : palette.border, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(active ? [.isSelected] : [])
    }

    // MARK: - 步骤二:目录树

    @ViewBuilder
    private var treeStep: some View {
        Text("勾选要同步到「\(deviceName)」的目录（含子目录）")
            .font(.system(size: 13))
            .foregroundStyle(palette.textSecondary)
            .padding(.bottom, 12)
        ScrollView {
            VStack(alignment: .leading, spacing: 2) {
                if loadingPaths.contains(rootPath) {
                    HStack(spacing: 8) {
                        ProgressView()
                            .controlSize(.small)
                        Text("加载中…")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                    }
                    .padding(.vertical, 20)
                    .frame(maxWidth: .infinity)
                } else if let nodes = children[rootPath], nodes.isEmpty {
                    Text("空目录")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                        .padding(.vertical, 16)
                        .frame(maxWidth: .infinity)
                } else {
                    ForEach(visibleRows) { row in
                        nodeRow(row)
                        if expanded.contains(row.node.path) {
                            if loadingPaths.contains(row.node.path) {
                                HStack(spacing: 6) {
                                    ProgressView()
                                        .controlSize(.mini)
                                    Text("加载中…")
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.textSecondary)
                                }
                                .padding(.leading, CGFloat(row.level + 1) * 18 + 30)
                                .padding(.vertical, 5)
                            } else if loadedPaths.contains(row.node.path),
                                      (children[row.node.path] ?? []).isEmpty {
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
        .background(
            palette.backgroundSecondary.opacity(0.35),
            in: RoundedRectangle(cornerRadius: 10, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    private func nodeRow(_ row: AlbumSyncVisibleRow) -> some View {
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
                    RoundedRectangle(cornerRadius: 3, style: .continuous)
                        .fill(isChecked ? palette.brand : Color.clear)
                        .frame(width: 15, height: 15)
                    RoundedRectangle(cornerRadius: 3, style: .continuous)
                        .strokeBorder(
                            isChecked ? palette.brand : palette.textSecondary.opacity(0.5),
                            lineWidth: 1.5
                        )
                        .frame(width: 15, height: 15)
                    if isChecked {
                        Image(systemName: "checkmark")
                            .font(.system(size: 9, weight: .bold))
                            .foregroundStyle(palette.brandText)
                    }
                }
                .frame(width: 26, height: 28)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(isChecked ? "取消勾选 \(node.name)" : "勾选 \(node.name)")

            Button {
                toggleExpand(node)
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: "folder.fill")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.brand.opacity(0.8))
                    Text(node.name)
                        .font(.system(size: 13))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                        .truncationMode(.middle)
                    Spacer(minLength: 0)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(node.name)
        }
        .padding(.leading, CGFloat(row.level) * 18 + 4)
        .padding(.trailing, 4)
        .padding(.vertical, 3)
    }

    // MARK: - 进度

    private var syncProgress: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 10) {
                ProgressView(value: Double(progressPct), total: 100)
                    .tint(progressStatusDone ? palette.leaf : palette.brand)
                Text("\(progressPct)%")
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(palette.textSecondary)
                    .monospacedDigit()
                    .frame(width: 36, alignment: .trailing)
            }
            Text(progressMessage)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .lineLimit(2)
        }
        .padding(.top, 12)
    }

    // MARK: - 动作

    @MainActor
    private func loadDevices() async {
        step = 1
        selectedDevice = nil
        resultMessage = nil
        loadingDevices = true
        defer { loadingDevices = false }
        do {
            let list: [AlbumStorageDevice] = try await env.api.get("/storage/device/list")
            devices = list.filter { $0.id != 0 }
        } catch {
            devices = []
            toastState.show(apiMessage(error), style: .error)
        }
    }

    private func pickDevice(_ device: AlbumStorageDevice) {
        pollTask?.cancel()
        pollTask = nil
        syncing = false
        selectedDevice = device
        children = [:]
        loadedPaths = []
        loadingPaths = []
        expanded = []
        checked = []
        progress = nil
        resultMessage = nil
        step = 2
        let root = rootPath
        Task { await loadChildren(parent: root) }
    }

    @MainActor
    private func loadChildren(parent: String) async {
        guard !loadingPaths.contains(parent), !loadedPaths.contains(parent) else { return }
        loadingPaths.insert(parent)
        defer { loadingPaths.remove(parent) }
        do {
            let items: [AlbumStorageBrowseItem] = try await env.api.get(
                "/storage/browse",
                query: [
                    URLQueryItem(name: "deviceId", value: String(deviceId)),
                    URLQueryItem(name: "path", value: parent)
                ]
            )
            guard !Task.isCancelled else { return }
            let dirs = items
                .filter { $0.isDir == true }
                .map { AlbumSyncNode(path: joinPath(parent, $0.name), name: $0.name) }
            children[parent] = dirs
            loadedPaths.insert(parent)
        } catch {
            guard !Task.isCancelled else { return }
            children[parent] = []
            loadedPaths.insert(parent)
            let message = apiMessage(error)
            toastState.show(message.isEmpty ? "浏览目录失败" : message, style: .error)
        }
    }

    private func joinPath(_ parent: String, _ name: String) -> String {
        if parent.isEmpty || parent == "/" {
            return "/" + name
        }
        let trimmed = parent.hasSuffix("/") ? String(parent.dropLast()) : parent
        return trimmed + "/" + name
    }

    private func toggleExpand(_ node: AlbumSyncNode) {
        if expanded.contains(node.path) {
            expanded.remove(node.path)
            return
        }
        expanded.insert(node.path)
        if !loadedPaths.contains(node.path) && !loadingPaths.contains(node.path) {
            Task { await loadChildren(parent: node.path) }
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
        guard !syncing, !paths.isEmpty else { return }
        syncing = true
        resultMessage = nil
        progress = nil
        pollTask?.cancel()
        let currentDeviceId = deviceId
        pollTask = Task { @MainActor in
            do {
                let response: AlbumStorageMapResponse = try await env.api.post(
                    "/storage/map",
                    body: AlbumStorageMapRequest(deviceId: currentDeviceId, paths: paths)
                )
                guard !Task.isCancelled else { return }
                guard let taskId = response.taskId else {
                    syncing = false
                    toastState.show("同步失败", style: .error)
                    return
                }
                while !Task.isCancelled {
                    do {
                        try await Task.sleep(nanoseconds: 1_000_000_000)
                    } catch {
                        return
                    }
                    guard !Task.isCancelled else { return }
                    do {
                        let p: AlbumStorageProgress = try await env.api.get("/storage/sync/progress/\(taskId)")
                        guard !Task.isCancelled else { return }
                        progress = p
                        if p.status == "DONE" || p.status == "FAILED" {
                            syncing = false
                            if p.status == "DONE" {
                                let message = (p.message?.isEmpty == false) ? (p.message ?? "同步完成") : "同步完成"
                                resultMessage = message
                                toastState.show(message, style: .success)
                                onSynced()
                                try? await Task.sleep(nanoseconds: 800_000_000)
                                if !Task.isCancelled { dismiss() }
                            } else {
                                let message = (p.message?.isEmpty == false) ? (p.message ?? "同步失败") : "同步失败"
                                toastState.show(message, style: .error)
                            }
                            return
                        }
                    } catch {
                        guard !Task.isCancelled else { return }
                        syncing = false
                        return
                    }
                }
            } catch {
                guard !Task.isCancelled else { return }
                syncing = false
                let message = apiMessage(error)
                toastState.show(message.isEmpty ? "同步失败" : message, style: .error)
            }
        }
    }
}

private struct AlbumSyncNode: Identifiable, Hashable {
    let path: String
    let name: String

    var id: String { path }
}

private struct AlbumSyncVisibleRow: Identifiable {
    let node: AlbumSyncNode
    let level: Int

    var id: String { node.path }
}
