import SwiftUI
import UniformTypeIdentifiers

// MARK: - 文件浏览页(对应 Web views/storage/FileBrowse.vue)

private enum StorageBrowseTab: String {
    case family
    case device
}

private struct StoragePathSegment: Identifiable {
    let id: String
    let name: String
    let path: String
}

struct StorageFilesView: View {
    @Environment(\.chatDockInset) private var chatDockInset
    @Environment(AppEnvironment.self) private var env

    @State private var tab: StorageBrowseTab
    private let initialDeviceId: Int64?
    private let initialPath: String?

    // 家庭文件
    @State private var familyFiles: [StorageFamilyFile] = []
    @State private var familyLoading = false
    @State private var familyUploading = false
    @State private var familyKeyword = ""
    @State private var familyError: String?
    @State private var showFamilyImporter = false
    @State private var familyDeleteTarget: StorageFamilyFile?
    @State private var showFamilyDeleteConfirm = false

    // 设备
    @State private var devices: [StorageDevice] = []
    @State private var devicesLoading = false
    @State private var devicesError: String?
    @State private var defaultDeviceId: Int64 = 0
    @State private var activeDeviceId: Int64 = 0
    @State private var activePath = ""
    @State private var entries: [StorageEntry] = []
    @State private var entriesLoading = false
    @State private var entriesError: String?

    // 多选 / 弹窗
    @State private var selectMode = false
    @State private var selectedPaths: Set<String> = []
    @State private var showDeleteEntriesConfirm = false
    @State private var preview: StoragePreviewSelection?
    @State private var previewSheet: StoragePreviewSelection?
    @State private var sharePayload: StorageSharePayload?
    @State private var temporaryExport: URL?
    @State private var preparingShare = false
    @State private var showSettings = false

    // 新建 / 重命名
    @State private var showMkdirAlert = false
    @State private var mkdirName = ""
    @State private var showRenameAlert = false
    @State private var renameName = ""
    @State private var renameTarget: StorageEntry?

    @State private var didInitialLoad = false

    init(deviceId: Int64? = nil, path: String? = nil) {
        self.initialDeviceId = deviceId
        self.initialPath = path
        _tab = State(initialValue: deviceId != nil ? .device : .family)
    }

    private var isMobile: Bool { env.layout.isMobileLayout }
    private var customDevices: [StorageDevice] { devices.filter { $0.isCustom } }
    private var activeDevice: StorageDevice? { customDevices.first(where: { $0.id == activeDeviceId }) }
    private var canManage: Bool { env.session.isOwner && activeDeviceId > 0 }
    private var previewWide: Bool { tab == .device && env.layout.isWide && !selectMode && !customDevices.isEmpty }
    private var columns: [GridItem] {
        isMobile
            ? [GridItem(.flexible(), spacing: 12)]
            : [GridItem(.adaptive(minimum: 360), spacing: 12)]
    }

    private var pathParts: [StoragePathSegment] {
        guard !activePath.isEmpty else { return [] }
        var result: [StoragePathSegment] = []
        var acc = ""
        for seg in activePath.split(separator: "/") {
            let name = String(seg)
            acc = acc.isEmpty ? name : "\(acc)/\(name)"
            result.append(StoragePathSegment(id: acc, name: name, path: acc))
        }
        return result
    }

    private var canDeleteFamily: (StorageFamilyFile) -> Bool {
        { row in
            env.session.isOwner || (env.session.user?.id != nil && row.uploaderId == env.session.user?.id)
        }
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                tabSwitcher(palette: palette)
                if tab == .family {
                    familySection(palette: palette)
                } else {
                    deviceSection(palette: palette)
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 12)
            .padding(.bottom, max(32, chatDockInset))
            .frame(maxWidth: 1120)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("存储管理")
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { await refreshCurrent() }
        .onChange(of: tab) { _, _ in clearPreview() }
        .onChange(of: previewWide) { _, wide in
            guard tab == .device, !selectMode else { return }
            if wide, let selection = previewSheet {
                previewSheet = nil
                preview = selection
            } else if !wide, let selection = preview {
                preview = nil
                previewSheet = selection
            }
        }
        .task {
            guard !didInitialLoad else { return }
            didInitialLoad = true
            await initialLoad()
        }
        .fileImporter(isPresented: $showFamilyImporter, allowedContentTypes: [.item], allowsMultipleSelection: false) { result in
            handleFamilyFilePicked(result)
        }
        .alert("新建目录", isPresented: $showMkdirAlert) {
            TextField("输入目录名称", text: $mkdirName)
            Button("取消", role: .cancel) {}
            Button("确定") { Task { await createDir() } }
        } message: {
            Text("将在当前目录下创建文件夹")
        }
        .sheet(item: $previewSheet) { selection in
            previewSheetView(selection, palette: palette)
        }
        .sheet(item: $sharePayload, onDismiss: cleanupShare) { payload in
            if payload.download {
                StorageSaveSheet(file: payload.url)
            } else {
                StorageShareSheet(items: [payload.url])
            }
        }
        .sheet(isPresented: $showSettings) {
            StorageSettingsSheet(
                defaultDeviceId: $defaultDeviceId,
                onBrowse: { device in
                    showSettings = false
                    tab = .device
                    selectDevice(device.id)
                },
                onDevicesChanged: {
                    Task { await loadDevices(initial: false) }
                }
            )
        }
        .toolbar {
            if env.session.isLoggedIn {
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        showSettings = true
                    } label: {
                        Image(systemName: "gearshape")
                            .foregroundStyle(palette.text)
                    }
                    .accessibilityLabel("存储设置")
                }
            }
        }
    }

    // MARK: - 顶部标签

    private func tabSwitcher(palette: ThemePalette) -> some View {
        HStack(spacing: 0) {
            tabButton(.family, title: "家庭文件", palette: palette)
            tabButton(.device, title: "存储设备", palette: palette)
        }
        .padding(3)
        .background(palette.cardSecondary.opacity(palette.isWarm ? 0.75 : 0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    private func tabButton(_ target: StorageBrowseTab, title: String, palette: ThemePalette) -> some View {
        Button {
            tab = target
        } label: {
            Text(title)
                .font(.system(size: 13, weight: tab == target ? .semibold : .regular))
                .foregroundStyle(tab == target ? palette.brand : palette.textSecondary)
                .padding(.horizontal, 14)
                .padding(.vertical, 7)
                .background(tab == target ? palette.card : Color.clear, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    // MARK: - 家庭文件

    @ViewBuilder
    private func familySection(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            CardBox(padding: 12) {
                Group {
                    if isMobile {
                        VStack(alignment: .leading, spacing: 8) {
                            familySearchControls(palette: palette)
                            HStack {
                                Spacer()
                                uploadFamilyButton(palette: palette)
                            }
                        }
                    } else {
                        HStack(spacing: 8) {
                            familySearchControls(palette: palette)
                            Spacer(minLength: 8)
                            uploadFamilyButton(palette: palette)
                        }
                    }
                }
            }
            if let familyError, !familyError.isEmpty {
                ErrorBanner(message: familyError) { Task { await loadFamilyFiles() } }
            }
            CardBox(padding: 0) {
                if familyLoading && familyFiles.isEmpty {
                    LoadingBlock()
                } else if familyFiles.isEmpty {
                    VStack(spacing: 12) {
                        EmptyStateView(icon: "folder", title: "还没有家庭文件，上传一个试试")
                        uploadFamilyButton(palette: palette)
                            .padding(.bottom, 24)
                    }
                    .frame(maxWidth: .infinity)
                } else {
                    VStack(spacing: 0) {
                        familyHeader(palette: palette)
                        Divider().overlay(palette.border.opacity(0.7))
                        ForEach(Array(familyFiles.enumerated()), id: \.element.id) { index, row in
                            familyRow(row, striped: index % 2 == 1, palette: palette)
                            if index != familyFiles.count - 1 {
                                Divider().overlay(palette.border.opacity(0.5))
                            }
                        }
                    }
                    .clipShape(RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous))
                }
            }
        }
        .confirmationDialog(
            "提示",
            isPresented: $showFamilyDeleteConfirm,
            titleVisibility: .visible,
            presenting: familyDeleteTarget
        ) { row in
            Button("删除", role: .destructive) { Task { await deleteFamily(row) } }
            Button("取消", role: .cancel) {}
        } message: { row in
            Text("确定删除「\(row.fileName)」？删除后全家都看不到它了。")
        }
    }

    @ViewBuilder
    private func familySearchControls(palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            TextField("按文件名搜索", text: $familyKeyword)
                .font(.system(size: 13))
                .ihomyField(palette: palette)
                .frame(maxWidth: isMobile ? .infinity : 240)
                .onSubmit { Task { await loadFamilyFiles() } }
            Button("搜索") { Task { await loadFamilyFiles() } }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            if !familyKeyword.isEmpty {
                Button {
                    familyKeyword = ""
                    Task { await loadFamilyFiles() }
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .foregroundStyle(palette.textTertiary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("清空搜索")
            }
        }
    }

    private func uploadFamilyButton(palette: ThemePalette) -> some View {
        Button {
            showFamilyImporter = true
        } label: {
            HStack(spacing: 5) {
                if familyUploading {
                    ProgressView().controlSize(.small).tint(palette.brandText)
                } else {
                    Image(systemName: "arrow.up.doc")
                }
                Text("上传文件")
            }
        }
        .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
        .disabled(familyUploading)
    }

    private func familyHeader(palette: ThemePalette) -> some View {
        HStack(spacing: 10) {
            Text("名称")
                .frame(maxWidth: .infinity, alignment: .leading)
            if !isMobile {
                Text("大小")
                    .frame(width: 90, alignment: .leading)
                Text("上传时间")
                    .frame(width: 140, alignment: .leading)
            }
            Text("操作")
                .frame(width: 44, alignment: .trailing)
        }
        .font(.system(size: 12, weight: .semibold))
        .foregroundStyle(palette.textSecondary)
        .padding(.horizontal, 14)
        .padding(.vertical, 7)
        .background(palette.backgroundSecondary.opacity(palette.isWarm ? 0.55 : 0.35))
    }

    private func familyRow(_ row: StorageFamilyFile, striped: Bool, palette: ThemePalette) -> some View {
        HStack(spacing: 10) {
            HStack(spacing: 8) {
                Text(StorageFormat.fileIcon(row.fileName))
                    .font(.system(size: 16))
                VStack(alignment: .leading, spacing: 1) {
                    Text(row.fileName)
                        .font(.subheadline.weight(palette.isWarm ? .medium : .regular))
                        .foregroundStyle(palette.text)
                        .lineLimit(2)
                        .truncationMode(.middle)
                    if isMobile {
                        Text([StorageFormat.formatSize(row.fileSize), StorageFormat.formatIsoTime(row.createdAt)].joined(separator: " · "))
                            .font(.system(size: 11))
                            .foregroundStyle(palette.textTertiary)
                            .lineLimit(1)
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if !isMobile {
                Text(StorageFormat.formatSize(row.fileSize))
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 90, alignment: .leading)
                Text(StorageFormat.formatIsoTime(row.createdAt))
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 140, alignment: .leading)
            }
            fileMenu(palette: palette) {
                if StorageFormat.isFamilyPreviewable(row.mimeType) {
                    IhomyMenuButton("预览", systemImage: "eye") { previewFamily(row) }
                }
                IhomyMenuButton("分享", systemImage: "square.and.arrow.up") {
                    Task { await prepareShare(urlString: row.fileUrl, fileName: row.fileName) }
                }
                IhomyMenuButton("下载", systemImage: "arrow.down.circle") {
                    Task { await prepareShare(urlString: row.fileUrl, fileName: row.fileName, download: true) }
                }
                if canDeleteFamily(row) {
                    IhomyMenuButton("删除", systemImage: "trash", role: .destructive) {
                        familyDeleteTarget = row
                        showFamilyDeleteConfirm = true
                    }
                }
            }
            .frame(width: 44, alignment: .trailing)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 9)
        .background(striped ? palette.backgroundSecondary.opacity(palette.isWarm ? 0.22 : 0.14) : Color.clear)
        .contentShape(Rectangle())
        .onTapGesture {
            if StorageFormat.isFamilyPreviewable(row.mimeType) {
                previewFamily(row)
            }
        }
    }

    // MARK: - 存储设备

    @ViewBuilder
    private func deviceSection(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            if let devicesError, !devicesError.isEmpty, customDevices.isEmpty {
                ErrorBanner(message: devicesError) { Task { await loadDevices(initial: false) } }
            }
            if devicesLoading && devices.isEmpty {
                CardBox(padding: 24) { LoadingBlock() }
            } else if customDevices.isEmpty {
                CardBox(padding: 24) {
                    VStack(spacing: 10) {
                        EmptyStateView(
                            icon: "externaldrive.badge.plus",
                            title: env.session.isOwner ? "还没有自定义设备，请先在「设置 → 存储管理」中添加" : "还没有可浏览的存储设备"
                        )
                        if env.session.isOwner {
                            Button("去添加设备") { showSettings = true }
                                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                        }
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.bottom, 12)
                }
            } else {
                deviceToolbar(palette: palette)
                if previewWide {
                    HStack(alignment: .top, spacing: 16) {
                        deviceEntriesCard(palette: palette)
                        widePreviewColumn(palette: palette)
                            .frame(width: min(380, max(260, env.layout.size.width * 0.30)))
                    }
                } else {
                    deviceEntriesCard(palette: palette)
                }
            }
        }
        .confirmationDialog(
            "提示",
            isPresented: $showDeleteEntriesConfirm,
            titleVisibility: .visible
        ) {
            Button("删除", role: .destructive) { Task { await deleteSelectedEntries() } }
            Button("取消", role: .cancel) {}
        } message: {
            Text("确定删除选中的 \(selectedPaths.count) 项？本地/WebDAV 设备将永久删除（目录含内容一并删除），百度网盘移入其回收站可恢复。")
        }
    }

    @ViewBuilder
    private func deviceToolbar(palette: ThemePalette) -> some View {
        CardBox(padding: 12) {
            VStack(alignment: .leading, spacing: 8) {
                Group {
                    if isMobile {
                        VStack(alignment: .leading, spacing: 8) {
                            devicePickerAndBack(palette: palette)
                            breadcrumbRow(palette: palette)
                            if canManage {
                                HStack { Spacer(); manageActions(palette: palette) }
                            }
                        }
                    } else {
                        HStack(spacing: 8) {
                            devicePickerAndBack(palette: palette)
                            breadcrumbRow(palette: palette)
                            Spacer(minLength: 8)
                            if canManage {
                                manageActions(palette: palette)
                            }
                        }
                    }
                }
            }
        }
    }

    private func devicePickerAndBack(palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            IhomyMenu("选择设备") {
                ForEach(customDevices) { device in
                    IhomyMenuButton {
                        selectDevice(device.id)
                    } label: {
                        if device.id == activeDeviceId {
                            Label("\(device.icon) \(device.name)", systemImage: "checkmark")
                        } else {
                            Text("\(device.icon) \(device.name)")
                        }
                    }
                }
            } label: {
                HStack(spacing: 6) {
                    Text(activeDevice.map { "\($0.icon) \($0.name)" } ?? "请选择设备后浏览")
                        .font(.system(size: 12.5, weight: .medium))
                        .foregroundStyle(activeDevice == nil ? palette.textSecondary : palette.text)
                        .lineLimit(1)
                    Image(systemName: "chevron.down")
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(palette.textTertiary)
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 7)
                .frame(maxWidth: isMobile ? .infinity : 190, alignment: .leading)
                .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
            }
            .buttonStyle(.plain)

            Button("返回上一级") { goParent() }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                .disabled(activePath.isEmpty)
                .opacity(activePath.isEmpty ? 0.55 : 1)
        }
    }

    @ViewBuilder
    private func breadcrumbRow(palette: ThemePalette) -> some View {
        if !pathParts.isEmpty {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 4) {
                    ForEach(Array(pathParts.enumerated()), id: \.element.id) { index, seg in
                        if index > 0 {
                            Text("/")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textTertiary)
                        }
                        Button {
                            navigateToPath(seg.path)
                        } label: {
                            Text(seg.name)
                                .font(.system(size: 12, weight: .medium))
                                .foregroundStyle(index == pathParts.count - 1 ? palette.text : palette.brand)
                                .lineLimit(1)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .frame(maxWidth: isMobile ? .infinity : 320, alignment: .leading)
        }
    }

    @ViewBuilder
    private func manageActions(palette: ThemePalette) -> some View {
        if !selectMode {
            HStack(spacing: 6) {
                Button("新建目录") { mkdirName = ""; showMkdirAlert = true }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                Button("多选") { enterSelect() }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            }
        } else {
            HStack(spacing: 6) {
                Text("已选 \(selectedPaths.count) 项")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
                Button("全选") { selectAllFiles() }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                Button("删除") {
                    guard !selectedPaths.isEmpty else { return }
                    showDeleteEntriesConfirm = true
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                .foregroundStyle(palette.danger)
                .disabled(selectedPaths.isEmpty)
                .opacity(selectedPaths.isEmpty ? 0.5 : 1)
                Button("取消") { exitSelect() }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            }
        }
    }

    private func deviceEntriesCard(palette: ThemePalette) -> some View {
        let entryList = entries
        return CardBox(padding: 0) {
            VStack(alignment: .leading, spacing: 0) {
                if let entriesError, !entriesError.isEmpty {
                    ErrorBanner(message: entriesError) { Task { await loadEntries() } }
                        .padding(.horizontal, 12)
                        .padding(.top, 12)
                }
                if activeDeviceId == 0 {
                    EmptyStateView(icon: "externaldrive", title: "请选择设备后浏览")
                } else if entriesLoading && entryList.isEmpty {
                    LoadingBlock()
                } else if entryList.isEmpty {
                    if entriesError == nil || entriesError?.isEmpty == true {
                        EmptyStateView(icon: "folder", title: "暂无数据")
                    }
                } else {
                    VStack(spacing: 0) {
                        if !isMobile && !previewWide {
                            deviceHeader(palette: palette)
                            Divider().overlay(palette.border.opacity(0.7))
                        }
                        ForEach(Array(entryList.enumerated()), id: \.offset) { index, row in
                            deviceRow(row, striped: index % 2 == 1, palette: palette)
                            if index != entryList.count - 1 {
                                Divider().overlay(palette.border.opacity(0.5))
                            }
                        }
                    }
                    .clipShape(RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous))
                }
            }
        }
        .alert("重命名", isPresented: $showRenameAlert) {
            TextField("输入新名称", text: $renameName)
            Button("取消", role: .cancel) { renameTarget = nil }
            Button("确定") { Task { await performRename() } }
        } message: {
            Text("输入新名称")
        }
    }

    private func deviceHeader(palette: ThemePalette) -> some View {
        HStack(spacing: 10) {
            Text("名称")
                .frame(maxWidth: .infinity, alignment: .leading)
            Text("大小")
                .frame(width: 90, alignment: .leading)
            Text("修改时间")
                .frame(width: 130, alignment: .leading)
            Text("操作")
                .frame(width: 44, alignment: .trailing)
        }
        .font(.system(size: 12, weight: .semibold))
        .foregroundStyle(palette.textSecondary)
        .padding(.horizontal, 14)
        .padding(.vertical, 7)
        .background(palette.backgroundSecondary.opacity(palette.isWarm ? 0.55 : 0.35))
    }

    private func deviceRow(_ row: StorageEntry, striped: Bool, palette: ThemePalette) -> some View {
        let path = StorageURLs.entryPath(row: row, directory: activePath)
        let isSelected = selectedPaths.contains(path)
        return HStack(spacing: 8) {
            HStack(spacing: 8) {
                if selectMode {
                    Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
                        .font(.system(size: 18))
                        .foregroundStyle(isSelected ? palette.brand : palette.textTertiary)
                }
                Text(row.isDir ? "📁" : StorageFormat.fileIcon(row.name))
                    .font(.system(size: 16))
                Text(row.name)
                    .font(.subheadline.weight(palette.isWarm ? .medium : .regular))
                    .foregroundStyle(palette.text)
                    .lineLimit(2)
                    .truncationMode(.middle)
                Spacer(minLength: 0)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if !isMobile && !previewWide {
                Text(row.isDir ? "-" : StorageFormat.formatSize(row.size))
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 90, alignment: .leading)
                Text(StorageFormat.formatTime(row.modified))
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 130, alignment: .leading)
            }
            if !selectMode {
                fileMenu(palette: palette) {
                    if StorageFormat.isPreviewable(row.name) {
                        IhomyMenuButton("预览", systemImage: "eye") { previewDevice(row) }
                    }
                    if env.session.isLoggedIn && !row.isDir {
                        IhomyMenuButton("分享", systemImage: "square.and.arrow.up") {
                            let url = (row.signedUrl?.isEmpty == false)
                                ? row.signedUrl!
                                : (StorageURLs.fileURL(deviceId: activeDeviceId, path: path, download: false)?.absoluteString ?? "")
                            Task { await prepareShare(urlString: url, fileName: row.name) }
                        }
                    }
                    IhomyMenuButton("下载", systemImage: "arrow.down.circle") {
                        let url = StorageURLs.downloadURL(row: row, deviceId: activeDeviceId, directory: activePath)
                        Task { await prepareShare(urlString: url, fileName: row.name, download: true) }
                    }
                    if canManage {
                        IhomyMenuButton("重命名", systemImage: "pencil") {
                            renameTarget = row
                            renameName = row.name
                            showRenameAlert = true
                        }
                    }
                }
                .frame(width: 44, alignment: .trailing)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 9)
        .background(
            selectMode && isSelected
                ? palette.brand.opacity(0.1)
                : (striped ? palette.backgroundSecondary.opacity(palette.isWarm ? 0.22 : 0.14) : Color.clear)
        )
        .contentShape(Rectangle())
        .onTapGesture { handleRowTap(row) }
        .onLongPressGesture(minimumDuration: 0.45) { handleLongPress(row) }
    }

    @ViewBuilder
    private func widePreviewColumn(palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            if let preview {
                StoragePreviewPane(selection: preview, onClose: { self.preview = nil })
            } else {
                Text("选中一个文件看预览")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .frame(maxWidth: .infinity)
                    .frame(minHeight: 200)
            }
        }
    }

    // MARK: - 预览 sheet / 分享 sheet

    private func previewSheetView(_ selection: StoragePreviewSelection, palette: ThemePalette) -> some View {
        ScrollView {
            CardBox(padding: 16) {
                StoragePreviewPane(selection: selection, onClose: { previewSheet = nil })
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
        .presentationDetents([.large])
    }

    private func cleanupShare() {
        if let temporaryExport { StorageNetwork.removeTemp(temporaryExport) }
        temporaryExport = nil
        sharePayload = nil
    }

    // MARK: - 数据加载

    private func initialLoad() async {
        await loadFamilyFiles()
        await loadDevices(initial: true)
    }

    private func refreshCurrent() async {
        if tab == .family {
            await loadFamilyFiles()
        } else {
            await loadDevices(initial: false)
            if activeDeviceId > 0 { await loadEntries() }
        }
    }

    private func loadFamilyFiles() async {
        familyLoading = true
        familyError = nil
        defer { familyLoading = false }
        do {
            let keyword = familyKeyword.trimmingCharacters(in: .whitespacesAndNewlines)
            let query = keyword.isEmpty ? [] : [URLQueryItem(name: "keyword", value: keyword)]
            let result: [StorageFamilyFile] = try await env.api.get("/file/family/list", query: query)
            familyFiles = result
        } catch is CancellationError {
        } catch {
            familyFiles = []
            familyError = apiMessage(error)
        }
    }

    private func loadDevices(initial: Bool) async {
        devicesLoading = true
        devicesError = nil
        defer { devicesLoading = false }
        do {
            let result: [StorageDevice] = try await env.api.get("/storage/device/list")
            devices = result
            let custom = result.filter { $0.isCustom }
            if initial {
                defaultDeviceId = Int64(UserDefaults.standard.integer(forKey: "ihomy:default-storage"))
                var chosen: Int64 = 0
                if let initialDeviceId, custom.contains(where: { $0.id == initialDeviceId }) {
                    chosen = initialDeviceId
                } else if defaultDeviceId != 0, custom.contains(where: { $0.id == defaultDeviceId }) {
                    chosen = defaultDeviceId
                } else if let first = custom.first {
                    chosen = first.id
                }
                activeDeviceId = chosen
                if chosen != 0 {
                    if let initialPath, !initialPath.isEmpty, initialDeviceId == chosen {
                        activePath = initialPath
                    }
                    await loadEntries()
                } else {
                    activePath = ""
                    entries = []
                }
            } else if activeDeviceId != 0, !custom.contains(where: { $0.id == activeDeviceId }) {
                activeDeviceId = 0
                activePath = ""
                entries = []
                exitSelect()
                preview = nil
            }
        } catch is CancellationError {
        } catch {
            devicesError = apiMessage(error)
        }
    }

    private func loadEntries() async {
        guard activeDeviceId > 0 else {
            entries = []
            return
        }
        entriesLoading = true
        entriesError = nil
        defer { entriesLoading = false }
        let deviceId = activeDeviceId
        let path = activePath
        do {
            let result: [StorageEntry] = try await env.api.get(
                "/storage/browse",
                query: [
                    URLQueryItem(name: "deviceId", value: String(deviceId)),
                    URLQueryItem(name: "path", value: path),
                ]
            )
            guard deviceId == activeDeviceId, path == activePath else { return }
            entries = result
        } catch is CancellationError {
        } catch {
            guard deviceId == activeDeviceId, path == activePath else { return }
            entries = []
            entriesError = apiMessage(error)
        }
    }

    // MARK: - 导航与选择

    private func selectDevice(_ id: Int64) {
        activeDeviceId = id
        activePath = ""
        exitSelect()
        clearPreview()
        Task { await loadEntries() }
    }

    private func navigateToPath(_ path: String) {
        activePath = path
        exitSelect()
        clearPreview()
        Task { await loadEntries() }
    }

    private func goParent() {
        guard !activePath.isEmpty else { return }
        if let idx = activePath.lastIndex(of: "/") {
            activePath = String(activePath[..<idx])
        } else {
            activePath = ""
        }
        exitSelect()
        clearPreview()
        Task { await loadEntries() }
    }

    private func clearPreview() {
        preview = nil
        previewSheet = nil
    }

    private func enterSelect() {
        clearPreview()
        selectMode = true
        selectedPaths = []
    }

    private func exitSelect() {
        selectMode = false
        selectedPaths = []
    }

    private func selectAllFiles() {
        selectedPaths = Set(entries.map { StorageURLs.entryPath(row: $0, directory: activePath) })
    }

    private func handleRowTap(_ row: StorageEntry) {
        if selectMode {
            toggleSelection(row)
            return
        }
        if row.isDir {
            let next = StorageURLs.entryPath(row: row, directory: activePath)
            navigateToPath(next)
            return
        }
        if StorageFormat.isPreviewable(row.name) {
            previewDevice(row)
        }
    }

    private func handleLongPress(_ row: StorageEntry) {
        guard canManage else { return }
        if !selectMode {
            enterSelect()
            toggleSelection(row)
        } else {
            toggleSelection(row)
        }
    }

    private func toggleSelection(_ row: StorageEntry) {
        let path = StorageURLs.entryPath(row: row, directory: activePath)
        if selectedPaths.contains(path) {
            selectedPaths.remove(path)
        } else {
            selectedPaths.insert(path)
        }
    }

    // MARK: - 预览 / 分享 / 下载

    private func previewDevice(_ row: StorageEntry) {
        let path = StorageURLs.entryPath(row: row, directory: activePath)
        let url: String
        if let signed = row.signedUrl, !signed.isEmpty {
            url = signed
        } else {
            url = StorageURLs.fileURL(deviceId: activeDeviceId, path: path, download: false)?.absoluteString ?? ""
        }
        let meta = row.isDir ? "" : [StorageFormat.formatSize(row.size), StorageFormat.formatTime(row.modified)]
            .filter { !$0.isEmpty && $0 != "-" }
            .joined(separator: " · ")
        let selection = StoragePreviewSelection(
            urlString: url,
            name: row.name,
            meta: meta,
            isImage: StorageFormat.isImage(row.name),
            isVideo: StorageFormat.isVideo(row.name)
        )
        if previewWide {
            preview = selection
        } else {
            previewSheet = selection
        }
    }

    private func previewFamily(_ row: StorageFamilyFile) {
        let meta = [StorageFormat.formatSize(row.fileSize), StorageFormat.formatIsoTime(row.createdAt)]
            .filter { !$0.isEmpty && $0 != "-" }
            .joined(separator: " · ")
        previewSheet = StoragePreviewSelection(
            urlString: row.fileUrl,
            name: row.fileName,
            meta: meta,
            isImage: StorageFormat.isFamilyImage(row.mimeType),
            isVideo: StorageFormat.isFamilyVideo(row.mimeType)
        )
    }

    @MainActor
    private func prepareShare(urlString: String, fileName: String, download: Bool = false) async {
        guard !preparingShare, temporaryExport == nil else { return }
        guard !urlString.isEmpty else {
            env.showMobileToast("文件地址无效", style: .error)
            return
        }
        preparingShare = true
        env.showMobileToast("正在准备文件…")
        defer { preparingShare = false }
        do {
            let local = try await StorageNetwork.downloadToTemp(env: env, urlString: urlString, fileName: fileName)
            temporaryExport = local
            sharePayload = StorageSharePayload(url: local, download: download)
        } catch is CancellationError {
        } catch {
            env.showMobileToast("文件下载失败，请稍后重试", style: .error)
        }
    }

    // MARK: - 家庭文件操作

    private func handleFamilyFilePicked(_ result: Result<[URL], Error>) {
        switch result {
        case .failure(let error):
            env.showMobileToast("上传没有成功，请稍后再试", style: .error)
            familyError = apiMessage(error)
        case .success(let urls):
            guard let url = urls.first else { return }
            Task { await uploadFamilyFile(url) }
        }
    }

    @MainActor
    private func uploadFamilyFile(_ url: URL) async {
        guard !familyUploading else { return }
        familyUploading = true
        familyError = nil
        let accessed = url.startAccessingSecurityScopedResource()
        defer {
            if accessed { url.stopAccessingSecurityScopedResource() }
            familyUploading = false
        }
        let fileName = url.lastPathComponent
        let mime = StorageFormat.mimeType(forExtension: url.pathExtension)
        do {
            let data = try await Task.detached(priority: .userInitiated) {
                try Data(contentsOf: url)
            }.value
            guard !data.isEmpty else {
                env.showMobileToast("上传没有成功，请稍后再试", style: .error)
                return
            }
            let _: EmptyData = try await env.api.upload(
                "/file/family/upload",
                fields: [:],
                files: [MultipartFile(field: "file", filename: fileName, mimeType: mime, data: data)]
            )
            env.showMobileToast("已存进家庭文件", style: .success)
            await loadFamilyFiles()
        } catch is CancellationError {
        } catch {
            familyError = apiMessage(error)
            env.showMobileToast("上传没有成功，请稍后再试", style: .error)
        }
    }

    @MainActor
    private func deleteFamily(_ row: StorageFamilyFile) async {
        do {
            try await env.api.deleteVoid("/file/family/\(row.id)")
            env.showMobileToast("已删除", style: .success)
            familyDeleteTarget = nil
            await loadFamilyFiles()
        } catch {
            env.showMobileToast("删除没有成功，请稍后再试", style: .error)
        }
    }

    // MARK: - 设备文件管理操作

    @MainActor
    private func createDir() async {
        let name = mkdirName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty else {
            env.showMobileToast("名称不能为空", style: .warning)
            return
        }
        do {
            let _: EmptyData = try await env.api.post(
                "/storage/entry/mkdir",
                body: StoragePathPayload(deviceId: activeDeviceId, path: StorageURLs.entryPath(row: StorageEntry(name: name, isDir: true), directory: activePath))
            )
            env.showMobileToast("操作成功", style: .success)
            mkdirName = ""
            await loadEntries()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    @MainActor
    private func performRename() async {
        guard let target = renameTarget else { return }
        let trimmed = renameName.trimmingCharacters(in: .whitespacesAndNewlines)
        renameTarget = nil
        guard !trimmed.isEmpty else {
            env.showMobileToast("名称不能为空", style: .warning)
            return
        }
        guard trimmed != target.name else { return }
        let path = StorageURLs.entryPath(row: target, directory: activePath)
        do {
            let _: EmptyData = try await env.api.put(
                "/storage/entry/rename",
                body: StorageRenamePayload(deviceId: activeDeviceId, path: path, newName: trimmed)
            )
            env.showMobileToast("操作成功", style: .success)
            renameName = ""
            await loadEntries()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    @MainActor
    private func deleteSelectedEntries() async {
        let paths = Array(selectedPaths)
        guard !paths.isEmpty else { return }
        do {
            try await StorageNetwork.deleteBatch(env: env, deviceId: activeDeviceId, paths: paths)
            env.showMobileToast("已删除", style: .success)
            exitSelect()
            preview = nil
            await loadEntries()
        } catch {
            env.showMobileToast(apiMessage(error), style: .error)
        }
    }

    // MARK: - 小组件

    private func fileMenu<Actions: View>(palette: ThemePalette, @ViewBuilder actions: () -> Actions) -> some View {
        IhomyMenu("文件操作") {
            actions()
        } label: {
            Image(systemName: "ellipsis.circle")
                .font(.body)
                .foregroundStyle(palette.textSecondary)
                .frame(width: 30, height: 30)
                .background(palette.cardSecondary.opacity(palette.isWarm ? 0.45 : 0.3), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .accessibilityLabel("更多操作")
    }
}
